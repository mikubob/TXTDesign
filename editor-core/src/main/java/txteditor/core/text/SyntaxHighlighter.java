package txteditor.core.text;

/**
 * 高亮状态：行索引 + 每行行首状态（1 字节/行）。
 * token 不常驻，绘制时对可见行现算——省掉长文档每按键的整体平移与几万个小对象。
 */
public final class SyntaxHighlighter {
    public static final int LONG_LINE = 100_000;
    private final LineIndex lines = new LineIndex();
    private final TokenSink scratch = new TokenSink();
    private LanguageId language = LanguageId.PLAIN;
    private Lexer lexer = Lexers.of(LanguageId.PLAIN);
    private byte[] states = new byte[16];
    private int count;
    private BracketPairs brackets;
    private String text = "";

    public SyntaxHighlighter() { scratch.clip(0, 0); }

    public LanguageId language() { return language; }

    public void setLanguage(LanguageId id) {
        if (id == null) id = LanguageId.PLAIN;
        brackets = null;
        language = id;
        lexer = Lexers.of(id);
        if (count > 0) relex(0, count - 1);
    }

    public void load(String value) {
        brackets = null;
        text = value == null ? "" : value;
        lines.load(text);
        count = lines.count();
        ensure(count);
        relex(0, count - 1);
    }

    /** 同步到新文本；返回首个脏行，无变化返回 -1。 */
    public int update(String value, int changeStart, int oldEnd, int newEnd) {
        brackets = null;
        text = value == null ? "" : value;
        int[] change = lines.update(text, changeStart, oldEnd, newEnd);
        int first = change[0], keep = change[1], inserted = change[2], removed = change[3];
        int tail = count - (keep + removed);
        ensure(lines.count());
        if (tail > 0) System.arraycopy(states, keep + removed, states, keep + inserted, tail);
        for (int i = keep; i < keep + inserted; i++) states[i] = 0;
        count = lines.count();
        int lastChanged = lines.lineOf(Math.max(changeStart, newEnd));
        int last = relex(first, lastChanged);
        return last < first ? -1 : first;
    }

    /**
     * 现算 [fromLine, toLine] 的 token，偏移为全文绝对偏移。
     * 从该行缓存的行首状态起算，所以不需要重扫前面。
     */
    public void paint(int fromLine, int toLine, TokenSink out) {
        paintVisible(fromLine, toLine, 0, text.length(), out);
    }

    /** 长行只扫到可视区末尾，不为了不可见的尾部把整行扫完。 */
    public void paintVisible(int fromLine, int toLine, int visibleStart, int visibleEnd, TokenSink out) {
        out.clear();
        if (count == 0) return;
        int start = boundary(visibleStart, false), end = boundary(visibleEnd, true);
        int from = Math.max(0, Math.min(fromLine, count - 1));
        int to = Math.max(from, Math.min(toLine, count - 1));
        byte state = states[from];
        for (int line = from; line <= to; line++) {
            int lineStart = lines.start(line), lineEnd = lines.end(line);
            if (lineEnd - lineStart > LONG_LINE) {
                int stop = Math.max(lineStart, Math.min(lineEnd, end));
                out.clip(start, end);
                lexer.lexLine(text, lineStart, stop, state, out);
                if (stop < lineEnd) break; // 可视区在这一行结束，后面的行不会有可见 token
            } else {
                out.clip(0, Integer.MAX_VALUE);
                state = lexer.lexLine(text, lineStart, lineEnd, state, out);
            }
        }
        out.clip(0, Integer.MAX_VALUE);
    }

    private int boundary(int offset, boolean forward) {
        int length = text.length();
        offset = Math.max(0, Math.min(length, offset));
        if (offset > 0 && offset < length && Character.isHighSurrogate(text.charAt(offset - 1))
                && Character.isLowSurrogate(text.charAt(offset))) return offset + (forward ? 1 : -1);
        return offset;
    }

    public BracketPairs brackets() {
        if (brackets == null) brackets = new BracketPairs(this);
        return brackets;
    }

    public int lineCount() { return count; }
    public int lineOf(int offset) { return lines.lineOf(offset); }
    public int lineStart(int line) { return lines.start(line); }
    public int lineEnd(int line) { return lines.end(line); }
    public byte stateAt(int line) { return states[line]; }
    public String text() { return text; }

    private int relex(int from, int lastChanged) {
        byte state = from == 0 ? lexer.initialState() : states[from];
        int last = from - 1;
        for (int line = from; line < count; line++) {
            if (line > lastChanged && states[line] == state) break;
            states[line] = state;
            scratch.clear();
            state = lexer.lexLine(text, lines.start(line), lines.end(line), state, scratch);
            last = line;
        }
        return last;
    }

    private void ensure(int size) {
        if (states.length >= size) return;
        states = java.util.Arrays.copyOf(states, Math.max(size, states.length * 2));
    }
}
