package txteditor.core.text.md;

import java.util.ArrayList;
import java.util.List;

/** 解析结果：按源文本顺序排列的块，加上按需计算的行内样式。 */
public final class MdDocument {
    public static final byte PARAGRAPH = 1, HEADING = 2, CODE = 3, QUOTE = 4, LIST_ITEM = 5, RULE = 6, TABLE = 7, LITERAL = 8;

    private final String text;
    private final byte[] type, level, quote;
    private final int[] start, end, content, contentStop;
    private final String[] language, listPrefix;
    private final boolean plain;
    private final boolean[] checked;
    private final int count;
    private MdSpan[][] inline;

    MdDocument(String text, byte[] type, int[] start, int[] end, int[] content, int[] contentStop, byte[] level,
               byte[] quote, String[] language, String[] listPrefix, boolean[] checked, boolean plain) {
        this.text = text;
        this.type = type;
        this.start = start;
        this.end = end;
        this.content = content;
        this.contentStop = contentStop;
        this.level = level;
        this.quote = quote;
        this.language = language;
        this.listPrefix = listPrefix;
        this.plain = plain;
        this.checked = checked;
        this.count = type.length;
    }

    public int count() { return count; }
    public String text() { return text; }
    public byte type(int block) { return type[block]; }
    public int start(int block) { return start[block]; }
    public int end(int block) { return end[block]; }
    public int content(int block) { return content[block]; }
    /** 标题级别 / 列表缩进层级。 */
    public byte level(int block) { return level[block]; }
    public byte quote(int block) { return quote[block]; }
    public String language(int block) { return language[block]; }
    public boolean isPlain() { return plain; }
    public String listPrefix(int block) { return listPrefix[block]; }
    public boolean checked(int block) { return checked[block]; }

    /** 空白间隔归到前一块，开头空白归到第一块。 */
    public int blockAt(int offset) {
        if (count == 0) return -1;
        int index = java.util.Arrays.binarySearch(start, 0, count, offset);
        return index >= 0 ? index : Math.max(0, -index - 2);
    }

    public List<Integer> headings() {
        List<Integer> headings = new ArrayList<Integer>();
        if (!plain) for (int i = 0; i < count; i++) if (type[i] == HEADING) headings.add(i);
        return headings;
    }

    public String headingLabel(int block) {
        StringBuilder label = new StringBuilder();
        for (int level = 1; level < level(block); level++) label.append("　");
        return label.append(source(block)).toString();
    }

    public int contentEnd(int block) {
        int stop = contentStop[block] >= 0 ? contentStop[block] : end[block];
        return stop > content[block] && stop <= text.length() && text.charAt(stop - 1) == '\n' ? stop - 1 : stop;
    }

    /** 块正文（已跳过标题/列表/引用标记）。 */
    public String source(int block) {
        return text.substring(content[block], Math.min(contentEnd(block), text.length()));
    }

    /** 从行首到块尾的源码行，代码块与表格渲染用。 */
    public String raw(int block) {
        return text.substring(start[block], Math.min(contentEnd(block), text.length()));
    }

    public MdSpan[] inline(int block) {
        if (inline == null) inline = new MdSpan[count][];
        MdSpan[] cached = inline[block];
        if (cached != null) return cached;
        List<MdSpan> spans = new ArrayList<MdSpan>();
        if (!plain && type[block] != CODE && type[block] != LITERAL) {
            scan(content[block], Math.min(contentEnd(block), text.length()), spans);
        }
        cached = spans.toArray(new MdSpan[0]);
        inline[block] = cached;
        return cached;
    }

    /** 预览只允许将这三种协议交给系统处理。 */
    public static boolean isSafeLink(String target) {
        if (target == null) return false;
        int colon = target.indexOf(':');
        if (colon < 4 || colon > 6 || colon == target.length() - 1) return false;
        String scheme = target.substring(0, colon).toLowerCase(java.util.Locale.ROOT);
        return "http".equals(scheme) || "https".equals(scheme) || "mailto".equals(scheme);
    }

    /** 只认首版支持的行内标记；嵌套强调按最外层处理。 */
    private void scan(int from, int to, List<MdSpan> out) {
        int i = from, bracket = from - 1, paren = from - 1;
        while (i < to) {
            char c = text.charAt(i);
            if (c == '\\') { i = escaped(i + 1, to); continue; }
            if (c == '`') {
                int close = find(i + 1, to, '`');
                if (close > i + 1) {
                    out.add(new MdSpan(MdSpan.CODE, i, i + 1, true));
                    out.add(new MdSpan(MdSpan.CODE, i + 1, close, false));
                    out.add(new MdSpan(MdSpan.CODE, close, close + 1, true));
                    i = close + 1;
                    continue;
                }
            }
            if (c == '*' || c == '_' || c == '~') {
                int run = repeat(i, to, c);
                int width = run >= 2 ? 2 : 1;
                if (c != '~' || width == 2) {
                    int close = findRun(i + width, to, c, width);
                    if (close > i + width) {
                        byte kind = c == '~' ? MdSpan.STRIKE : width == 2 ? MdSpan.BOLD : MdSpan.ITALIC;
                        out.add(new MdSpan(kind, i, i + width, true));
                        out.add(new MdSpan(kind, i + width, close, false));
                        out.add(new MdSpan(kind, close, close + width, true));
                        i = close + width;
                        continue;
                    }
                }
                i += Math.max(1, run);
                continue;
            }
            boolean image = c == '!' && i + 1 < to && text.charAt(i + 1) == '[';
            if (c == '[' || image) {
                int label = i + (image ? 2 : 1);
                // 相邻的未闭合标记共用同一个向前游标，扫描失败后也不回头。
                if (bracket <= i) {
                    bracket = find(label, to, ']');
                    if (bracket < 0) bracket = to;
                }
                if (bracket > 0 && bracket + 1 < to && text.charAt(bracket + 1) == '(') {
                    if (paren < bracket + 2) {
                        paren = find(bracket + 2, to, ')');
                        if (paren < 0) paren = to;
                    }
                    if (paren < to) {
                        int close = paren;
                        if (image) {
                            out.add(new MdSpan(MdSpan.LINK, i, label, true));
                            out.add(new MdSpan(MdSpan.LINK, bracket, close + 1, true));
                        } else if (label < bracket && bracket + 2 < close) {
                            String target = text.substring(bracket + 2, close);
                            if (isSafeLink(target)) {
                                out.add(new MdSpan(MdSpan.LINK, i, label, true));
                                out.add(new MdSpan(MdSpan.LINK, label, bracket, false, target));
                                out.add(new MdSpan(MdSpan.LINK, bracket, close + 1, true));
                            }
                        }
                        i = close + 1;
                        continue;
                    }
                }
            }
            i++;
        }
    }

    /** 跳过 \ 之后的一个字符；遇到代理项对整体跳过。 */
    private int escaped(int from, int to) {
        if (from >= to) return from;
        return from + (Character.isHighSurrogate(text.charAt(from)) && from + 1 < to
                && Character.isLowSurrogate(text.charAt(from + 1)) ? 2 : 1);
    }

    private int repeat(int from, int to, char c) {
        int i = from;
        while (i < to && text.charAt(i) == c) i++;
        return i - from;
    }

    private int find(int from, int to, char c) {
        for (int i = from; i < to; i++) if (text.charAt(i) == c) return i;
        return -1;
    }

    private int findRun(int from, int to, char c, int width) {
        for (int i = from; i + width <= to; i++) {
            if (text.charAt(i) != c) continue;
            int run = repeat(i, to, c);
            if (run >= width) return i;
        }
        return -1;
    }
}
