package txteditor.core.text;

/**
 * Markdown 源码高亮：围栏、标题、引用、列表、行内标记。
 * 围栏内部只上"代码"色，不嵌套别的语言；预览里的代码块由解析器按语言另跑词法。
 */
final class MarkdownLexer implements Lexer {
    private static final byte TEXT = 0;

    @Override public byte initialState() { return TEXT; }

    @Override public byte lexLine(CharSequence text, int start, int end, byte state, TokenSink out) {
        int first = start;
        while (first < end && (text.charAt(first) == ' ' || text.charAt(first) == '\t')) first++;
        if (state != TEXT) {
            char fence = state > 0 ? '`' : '~';
            int run = repeat(text, first, end, fence);
            out.add(start, end, TokenType.CODE);
            return run >= Math.abs(state) && blank(text, first + run, end) ? TEXT : state;
        }
        int fenceEnd = fenceRun(text, first, end);
        if (fenceEnd > 0) {
            out.add(start, end, TokenType.CODE);
            // shortcut: 行首状态只有一字节，长度超过 127 的围栏以 127 高亮，预览仍使用完整长度。
            int width = Math.min(127, fenceEnd - first);
            return (byte) (text.charAt(first) == '`' ? width : -width);
        }
        int i = first;
        if (i < end && text.charAt(i) == '#') {
            int close = i;
            while (close < end && text.charAt(close) == '#') close++;
            if (close - i <= 6 && (close >= end || text.charAt(close) == ' ' || text.charAt(close) == '\t')) {
                out.add(i, close, TokenType.HEADING);
                inline(text, close, end, out);
                return TEXT;
            }
        }
        if (i < end && text.charAt(i) == '>') {
            int close = i;
            while (close < end && text.charAt(close) == '>') close++;
            out.add(i, close, TokenType.QUOTE);
            inline(text, close, end, out);
            return TEXT;
        }
        int marker = listMarker(text, i, end);
        if (marker > 0) {
            out.add(i, marker, TokenType.LIST_MARKER);
            inline(text, marker, end, out);
            return TEXT;
        }
        char mark = i < end ? text.charAt(i) : ' ';
        if (mark == '-' || mark == '*' || mark == '_') {
            int run = repeat(text, i, end, mark);
            // 分割线是 3 个以上同类字符，`----` 与 `***` 同样成立，长度不能写死 3。
            if (run >= 3 && blank(text, i + run, end)) {
                out.add(i, end, TokenType.OPERATOR);
                return TEXT;
            }
        }
        inline(text, start, end, out);
        return TEXT;
    }

    private static void inline(CharSequence text, int from, int end, TokenSink out) {
        int i = from, bracket = from - 1, paren = from - 1;
        while (i < end) {
            char c = text.charAt(i);
            if (c == '\\') { i++; if (i < end) i += CStyleLexer.step(text, i, end); continue; }
            if (c == '`') {
                int close = i + 1;
                while (close < end && text.charAt(close) != '`') close++;
                if (close < end) { out.add(i, close + 1, TokenType.CODE); i = close + 1; continue; }
            }
            if (c == '*' || c == '_' || c == '~') {
                int run = repeat(text, i, end, c);
                out.add(i, i + run, run >= 2 ? TokenType.STRONG : TokenType.EMPHASIS);
                i += run;
                continue;
            }
            if (c == '[' || (c == '!' && i + 1 < end && text.charAt(i + 1) == '[')) {
                int open = c == '!' ? i + 1 : i;
                if (bracket <= open) bracket = find(text, open + 1, end, ']');
                if (bracket > 0 && bracket + 1 < end && text.charAt(bracket + 1) == '(') {
                    if (paren < bracket + 2) paren = find(text, bracket + 2, end, ')');
                    if (paren < end) { out.add(i, paren + 1, TokenType.LINK); i = paren + 1; continue; }
                }
            }
            i++;
        }
    }

    private static int listMarker(CharSequence text, int from, int end) {
        if (from >= end) return 0;
        char c = text.charAt(from);
        if ((c == '-' || c == '*' || c == '+') && from + 1 < end && blankAt(text, from + 1)) return from + 2;
        int i = from;
        while (i < end && Character.isDigit(text.charAt(i))) i++;
        if (i > from && i + 1 < end && (text.charAt(i) == '.' || text.charAt(i) == ')')
                && blankAt(text, i + 1)) return i + 2;
        return 0;
    }

    /** 行首连续 3 个以上围栏字符时返回其结束位置，否则 0；反引号围栏的 info string 不能再含反引号。 */
    private static int fenceRun(CharSequence text, int from, int end) {
        if (from >= end) return 0;
        char c = text.charAt(from);
        if (c != '`' && c != '~') return 0;
        int run = repeat(text, from, end, c);
        if (run < 3) return 0;
        if (c == '`' && find(text, from + run, end, '`') < end) return 0;
        return from + run;
    }

    private static int repeat(CharSequence text, int from, int end, char c) {
        int i = from;
        while (i < end && text.charAt(i) == c) i++;
        return i - from;
    }

    private static boolean blank(CharSequence text, int from, int end) {
        for (int i = from; i < end; i++) {
            char c = text.charAt(i);
            if (c != ' ' && c != '\t' && c != '\r') return false;
        }
        return true;
    }

    private static boolean blankAt(CharSequence text, int at) {
        char c = text.charAt(at);
        return c == ' ' || c == '\t';
    }

    private static int find(CharSequence text, int from, int end, char c) {
        for (int i = from; i < end; i++) if (text.charAt(i) == c) return i;
        return end;
    }
}
