package txteditor.core.text;

/** XML / HTML：标签名、属性名、属性值、注释；不做配对校验。 */
final class XmlLexer implements Lexer {
    private static final byte TEXT = 0, COMMENT = 1, TAG = 2, TAG_DQUOTE = 3, TAG_SQUOTE = 4;
    /** tag() 在行尾仍未闭合时返回的负值，用它记住停在标签里还是某种引号里。 */
    private static final int UNCLOSED_DQUOTE = -2, UNCLOSED_SQUOTE = -3;

    @Override public byte initialState() { return TEXT; }

    @Override public byte lexLine(CharSequence text, int start, int end, byte state, TokenSink out) {
        int i = start;
        if (state == COMMENT) {
            int close = CStyleLexer.indexOf(text, start, end, "-->");
            if (close < 0) { out.add(start, end, TokenType.COMMENT); return COMMENT; }
            out.add(start, close + 3, TokenType.COMMENT);
            i = close + 3;
        } else if (state == TAG_DQUOTE || state == TAG_SQUOTE) {
            // 属性值换行后仍在引号里，先收掉剩余的值再回到标签扫描。
            int close = quoteEnd(text, start, end, state == TAG_DQUOTE ? '"' : '\'');
            if (close < 0) { out.add(start, end, TokenType.STRING); return state; }
            out.add(start, close + 1, TokenType.STRING);
            i = tag(text, close + 1, end, out);
            if (i < 0) return unclosed(i);
        } else if (state == TAG) {
            i = tag(text, i, end, out);
            if (i < 0) return unclosed(i);
        }
        while (i < end) {
            char c = text.charAt(i);
            if (c != '<') { i++; continue; }
            if (i + 3 < end && text.charAt(i + 1) == '!' && text.charAt(i + 2) == '-'
                    && text.charAt(i + 3) == '-') {
                int close = CStyleLexer.indexOf(text, i + 4, end, "-->");
                if (close < 0) { out.add(i, end, TokenType.COMMENT); return COMMENT; }
                out.add(i, close + 3, TokenType.COMMENT);
                i = close + 3;
                continue;
            }
            int nameStart = i + 1;
            if (nameStart < end && text.charAt(nameStart) == '/') nameStart++;
            if (nameStart >= end || !nameStart(text.charAt(nameStart))) { i++; continue; }
            int nameEnd = nameStart;
            while (nameEnd < end && nameChar(text.charAt(nameEnd))) nameEnd++;
            out.add(i, nameStart, TokenType.OPERATOR);
            out.add(nameStart, nameEnd, TokenType.TAG);
            i = tag(text, nameEnd, end, out);
            if (i < 0) return unclosed(i);
        }
        return TEXT;
    }

    private static byte unclosed(int code) {
        return code == UNCLOSED_DQUOTE ? TAG_DQUOTE : code == UNCLOSED_SQUOTE ? TAG_SQUOTE : TAG;
    }

    /** 从上一次位置扫到 '>'；行尾仍未闭合返回负值，交给下一行接着扫。 */
    private static int tag(CharSequence text, int from, int end, TokenSink out) {
        int i = from;
        while (i < end) {
            char c = text.charAt(i);
            if (c == '>') { out.add(i, i + 1, TokenType.OPERATOR); return i + 1; }
            if (c == '"' || c == '\'') {
                int close = quoteEnd(text, i + 1, end, c);
                if (close < 0) {
                    out.add(i, end, TokenType.STRING);
                    return c == '"' ? UNCLOSED_DQUOTE : UNCLOSED_SQUOTE;
                }
                out.add(i, close + 1, TokenType.STRING);
                i = close + 1;
                continue;
            }
            if (nameStart(c)) {
                int close = i + 1;
                while (close < end && (nameChar(text.charAt(close)) || text.charAt(close) == ':')) close++;
                out.add(i, close, TokenType.ATTRIBUTE);
                i = close;
                continue;
            }
            i++;
        }
        return -1;
    }

    /** XML 属性值不认反斜杠转义，引号本身才是结束。 */
    private static int quoteEnd(CharSequence text, int from, int end, char quote) {
        for (int i = from; i < end; i++) if (text.charAt(i) == quote) return i;
        return -1;
    }

    private static boolean nameStart(char c) { return Character.isLetter(c) || c == '_' || c == ':'; }
    private static boolean nameChar(char c) { return Character.isLetterOrDigit(c) || c == '-' || c == '_' || c == '.'; }
}
