package txteditor.core.text.md;

import txteditor.core.text.LineIndex;

/**
 * Markdown 块级解析：单遍扫描 + 隐式容器（引用/列表用缩进和标记表示）。
 * 不做 CommonMark 全集，只覆盖首版声明支持的子集，未知结构按段落处理。
 */
public final class MdParser {
    public static final int BLOCK_LIMIT = 200_000;
    private static final int CONTAINER_LIMIT = 32;

    /** 直接写进可扩容平行数组：20 万块不再产生 20 万个临时对象。 */
    private static final class Sink {
        int count;
        byte[] type = new byte[64], level = new byte[64], quote = new byte[64];
        boolean[] checked = new boolean[64];
        int[] start = new int[64], end = new int[64], content = new int[64], contentStop = new int[64];
        String[] language = new String[64], listPrefix = new String[64];

        int add(byte kind, int from, int stop, int body) {
            if (count == type.length) grow();
            type[count] = kind;
            start[count] = from;
            end[count] = stop;
            content[count] = body;
            contentStop[count] = -1;
            return count++;
        }

        private void grow() {
            int size = type.length * 2;
            type = java.util.Arrays.copyOf(type, size);
            level = java.util.Arrays.copyOf(level, size);
            quote = java.util.Arrays.copyOf(quote, size);
            checked = java.util.Arrays.copyOf(checked, size);
            start = java.util.Arrays.copyOf(start, size);
            end = java.util.Arrays.copyOf(end, size);
            content = java.util.Arrays.copyOf(content, size);
            contentStop = java.util.Arrays.copyOf(contentStop, size);
            language = java.util.Arrays.copyOf(language, size);
            listPrefix = java.util.Arrays.copyOf(listPrefix, size);
        }

        MdDocument freeze(String text, boolean plain) {
            return new MdDocument(text, java.util.Arrays.copyOf(type, count), java.util.Arrays.copyOf(start, count),
                    java.util.Arrays.copyOf(end, count), java.util.Arrays.copyOf(content, count),
                    java.util.Arrays.copyOf(contentStop, count), java.util.Arrays.copyOf(level, count),
                    java.util.Arrays.copyOf(quote, count), java.util.Arrays.copyOf(language, count),
                    java.util.Arrays.copyOf(listPrefix, count), java.util.Arrays.copyOf(checked, count), plain);
        }
    }

    public static MdDocument parse(String source) {
        String text = source == null ? "" : source;
        LineIndex lines = new LineIndex();
        lines.load(text);
        Sink blocks = new Sink();
        int n = lines.count();
        int i = 0;
        while (i < n) {
            int s = lines.start(i), e = lines.end(i);
            int p = skip(text, s, e);
            if (p >= e) { i++; continue; }
            if (blocks.count == BLOCK_LIMIT) return plain(text, lines);
            if (fence(text, p, e) >= 3) { i = code(text, lines, i, n, p, e, blocks); continue; }
            char c = text.charAt(p);
            if (c == '#') {
                int level = run(text, p, e, '#');
                if (level <= 6 && headingEnd(text, p, e, level)) {
                    int block = blocks.add(MdDocument.HEADING, s, stop(text, e), skip(text, p + level, e));
                    blocks.level[block] = (byte) level;
                    i++;
                    continue;
                }
            }
            if (c == '>') {
                int depth = 0, q = p;
                while (q < e && text.charAt(q) == '>') {
                    depth++;
                    q = skip(text, q + 1, e); // `> > 两层` 每层后面都可以带空白
                }
                if (depth <= CONTAINER_LIMIT) {
                    int block = blocks.add(MdDocument.QUOTE, s, stop(text, e), skip(text, q, e));
                    blocks.quote[block] = (byte) depth;
                    i++;
                    continue;
                }
                blocks.add(MdDocument.LITERAL, s, stop(text, e), s);
                i++;
                continue;
            }
            int marker = listEnd(text, p, e);
            int level = (p - s) / 2;
            if (marker > 0) {
                if (level > CONTAINER_LIMIT) {
                    blocks.add(MdDocument.LITERAL, s, stop(text, e), s);
                    i++;
                    continue;
                }
                int block = blocks.add(MdDocument.LIST_ITEM, s, stop(text, e), marker);
                blocks.level[block] = (byte) level;
                int separator = p;
                while (separator < marker && Character.isDigit(text.charAt(separator))) separator++;
                blocks.listPrefix[block] = separator == p ? "• " : text.substring(p, separator + 1) + " ";
                if (taskMarker(text, marker, e)) {
                    blocks.checked[block] = text.charAt(marker + 1) != ' ';
                    blocks.listPrefix[block] = blocks.checked[block] ? "☑ " : "☐ ";
                    blocks.content[block] = skip(text, marker + 3, e);
                }
                i++;
                continue;
            }
            if (rule(text, p, e)) {
                blocks.add(MdDocument.RULE, s, stop(text, e), s);
                i++;
                continue;
            }
            if (i + 1 < n && tableRow(text, s, e)
                    && tableDelimiter(text, lines.start(i + 1), lines.end(i + 1))) {
                i = table(text, lines, i, n, blocks);
                continue;
            }
            int j = i + 1;
            while (j < n) {
                int js = lines.start(j), je = lines.end(j);
                if (skip(text, js, je) >= je || blockStart(text, lines, j, n)) break;
                j++;
            }
            blocks.add(MdDocument.PARAGRAPH, s, stop(text, lines.end(j - 1)), s);
            i = j;
        }
        return blocks.freeze(text, false);
    }

    /** 降级后保留原文，每一组行独立呈现，避免移动端一次排版全文。 */
    private static MdDocument plain(String text, LineIndex lines) {
        Sink blocks = new Sink();
        for (int i = 0; i < lines.count(); i += 32) {
            int start = lines.start(i);
            int end = lines.end(Math.min(i + 31, lines.count() - 1));
            blocks.add(MdDocument.PARAGRAPH, start, end, start);
        }
        return blocks.freeze(text, true);
    }

    private static int code(String text, LineIndex lines, int i, int n, int p, int e, Sink blocks) {
        char mark = text.charAt(p);
        int width = fence(text, p, e);
        int block = blocks.add(MdDocument.CODE, lines.start(i), text.length(), Math.min(text.length(), stop(text, e)));
        // info string 只取首个词；用字符循环，不为一块代码起一次正则。
        int languageStart = skip(text, p + width, e), languageEnd = languageStart;
        while (languageEnd < e && !blankAt(text, languageEnd)) languageEnd++;
        if (languageEnd > languageStart) blocks.language[block] = text.substring(languageStart, languageEnd);
        int j = i + 1;
        while (j < n) {
            int js = lines.start(j), je = lines.end(j);
            int jp = skip(text, js, je);
            if (jp < je && text.charAt(jp) == mark) {
                int close = fence(text, jp, je);
                if (close >= width && skip(text, jp + close, je) == je) break;
            }
            j++;
        }
        blocks.end[block] = j < n ? Math.min(text.length(), stop(text, lines.end(j))) : text.length();
        blocks.contentStop[block] = j < n ? lines.start(j) : text.length();
        return j < n ? j + 1 : n;
    }

    private static int table(String text, LineIndex lines, int i, int n, Sink blocks) {
        int j = i;
        while (j < n) {
            int s = lines.start(j), e = lines.end(j);
            if (skip(text, s, e) >= e || !tableRow(text, s, e)) break;
            j++;
        }
        blocks.add(MdDocument.TABLE, lines.start(i), stop(text, lines.end(j - 1)), lines.start(i));
        return j;
    }

    private static boolean blockStart(String text, LineIndex lines, int line, int n) {
        int s = lines.start(line), e = lines.end(line);
        int p = skip(text, s, e);
        if (p >= e) return true;
        if (fence(text, p, e) >= 3 || listEnd(text, p, e) > 0 || rule(text, p, e)) return true;
        char c = text.charAt(p);
        if (c == '>') return true;
        if (c == '#') {
            int level = run(text, p, e, '#');
            return level <= 6 && headingEnd(text, p, e, level);
        }
        return line + 1 < n && tableRow(text, s, e)
                && tableDelimiter(text, lines.start(line + 1), lines.end(line + 1));
    }

    private static boolean tableRow(String text, int start, int end) {
        for (int i = start; i < end; i++) if (text.charAt(i) == '|') return true;
        return false;
    }

    public static boolean tableDelimiter(String text, int start, int end) {
        boolean dash = false, bar = false;
        for (int i = start; i < end; i++) {
            char c = text.charAt(i);
            if (c == '-') dash = true;
            else if (c == '|') bar = true;
            else if (c != ':' && c != ' ' && c != '\t') return false;
        }
        // 分隔行必须自己带 |，否则 `a | b` 后面跟一条 `---` 会把普通段落拆成表格。
        return dash && bar;
    }

    /** `- [x] ` 才是待办；`- [x](url)` 是链接，方括号后必须紧跟空白或行尾。 */
    private static boolean taskMarker(String text, int marker, int end) {
        if (marker + 3 > end || text.charAt(marker) != '[' || text.charAt(marker + 2) != ']') return false;
        char state = text.charAt(marker + 1);
        if (state != ' ' && state != 'x' && state != 'X') return false;
        return marker + 3 >= end || text.charAt(marker + 3) == ' ' || text.charAt(marker + 3) == '\t';
    }

    /** 标题标记后必须是空白或行尾：`#tag` 不是标题。 */
    private static boolean headingEnd(String text, int start, int end, int level) {
        if (start + level >= end) return true;
        char c = text.charAt(start + level);
        return c == ' ' || c == '\t';
    }

    private static boolean rule(String text, int start, int end) {
        char c = text.charAt(start);
        if (c != '-' && c != '*' && c != '_') return false;
        int count = run(text, start, end, c);
        if (count < 3) return false;
        for (int i = start + count; i < end; i++) {
            if (text.charAt(i) != ' ' && text.charAt(i) != '\t') return false;
        }
        return true;
    }

    private static int listEnd(String text, int start, int end) {
        if (start >= end) return 0;
        char c = text.charAt(start);
        if ((c == '-' || c == '*' || c == '+') && start + 1 < end && blankAt(text, start + 1)) {
            return skip(text, start + 2, end);
        }
        int i = start;
        while (i < end && Character.isDigit(text.charAt(i))) i++;
        if (i > start && i + 1 < end && (text.charAt(i) == '.' || text.charAt(i) == ')')
                && blankAt(text, i + 1)) {
            return skip(text, i + 2, end);
        }
        return 0;
    }

    private static boolean blankAt(String text, int at) {
        char c = text.charAt(at);
        return c == ' ' || c == '\t';
    }

    private static int fence(String text, int start, int end) {
        if (start >= end) return 0;
        char c = text.charAt(start);
        if (c != '`' && c != '~') return 0;
        int count = run(text, start, end, c);
        if (count < 3) return 0;
        // CommonMark：反引号围栏的 info string 不能含反引号，` ```inline``` ` 是行内代码不是围栏。
        if (c == '`') for (int i = start + count; i < end; i++) if (text.charAt(i) == '`') return 0;
        return count;
    }

    private static int run(String text, int start, int end, char c) {
        int i = start;
        while (i < end && text.charAt(i) == c) i++;
        return i - start;
    }

    private static int skip(String text, int start, int end) {
        int i = start;
        while (i < end && (text.charAt(i) == ' ' || text.charAt(i) == '\t')) i++;
        return i;
    }

    /** 末尾含换行，便于块之间连续切分；最后一行没有换行时不越界。 */
    private static int stop(String text, int lineEnd) {
        return lineEnd < text.length() ? lineEnd + 1 : lineEnd;
    }

    private MdParser() { }
}
