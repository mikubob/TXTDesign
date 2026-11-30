package txteditor.windows;

import txteditor.core.TextCodec;
import txteditor.core.text.LanguageId;
import txteditor.core.text.SyntaxHighlighter;
import txteditor.core.text.TokenSink;
import txteditor.core.text.TokenType;
import javax.swing.JTextPane;
import javax.swing.SwingUtilities;
import javax.swing.text.Element;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import java.awt.Color;
import java.awt.Point;
import java.awt.Rectangle;

/**
 * 源码上色：只给可视行（滚动时向上下各预取 200 行）贴字符属性。
 * 行状态缓存与增量重扫都在核心 SyntaxHighlighter，这里只做 TokenType → AttributeSet 的映射。
 *
 * shortcut: 可视区之外的旧颜色要等滚动到那里才刷新（编辑改变了远处行的 token 时）。
 */
final class SyntaxPainter {
    private static final int PREFETCH = 200;
    static final String LIMITED = "txtdesign.stylingLimited";
    /** 清样式用的空集：clear 时共用一份，不必每次重建。 */
    private static final SimpleAttributeSet PLAIN = new SimpleAttributeSet();

    private final JTextPane pane;
    private final SyntaxHighlighter highlighter = new SyntaxHighlighter();
    private final TokenSink sink = new TokenSink();
    private final SimpleAttributeSet[] styles = new SimpleAttributeSet[TokenType.COUNT];
    private boolean dark;
    private Object firstBracket, secondBracket;
    private javax.swing.text.Highlighter.HighlightPainter bracketPainter;
    private int bracketFirst = -1, bracketSecond = -1;
    private LanguageId requested = LanguageId.PLAIN;
    private boolean enabled = true;
    private boolean dirty = true;
    private boolean queued;
    private int paintedFrom = -1, paintedTo = -1, priorTop = -1, priorBottom = -1;
    void dispose() { editTimer.stop(); }

    private final javax.swing.Timer editTimer = new javax.swing.Timer(80, event -> paint());
    private int editStart, editOldEnd, editNewEnd;
    private boolean pendingEdit, pendingReload;
    private int reloads;

    SyntaxPainter(JTextPane pane, boolean dark) {
        this.pane = pane;
        this.dark = dark;
        palette();
        editTimer.setRepeats(false);
    }

    /** 语言只先记下来，真正的换词法器与重扫交给下一次 load/update，免得在即将被替换的旧文本上白扫。 */
    void setLanguage(LanguageId id) {
        if (id == language()) return;
        requested = id;
        dirty = true;
        paintedFrom = paintedTo = -1;
        reportLimit();
        schedule();
    }

    private LanguageId language() { return requested; }

    /** 有待落的编辑、整篇重载，或语言换了还没换词法器。 */
    private boolean stale() { return pendingEdit || pendingReload || requested != highlighter.language(); }

    /** 整篇换文本（打开文件、撤销重做、会话恢复）。 */
    void load(String text) {
        editTimer.stop();
        if (requested != highlighter.language()) {
            highlighter.load("");
            highlighter.setLanguage(requested);
        }
        enabled = !TextCodec.exceedsUtf8Limit(text, TextCodec.STYLING_LIMIT_BYTES);
        highlighter.load(enabled ? text : "");
        pendingEdit = pendingReload = false;
        dirty = true;
        paintedFrom = paintedTo = -1;
        if (!enabled) clearStyles();
        reportLimit();
        schedule();
    }

    /**
     * 文档改了 [start, oldEnd) → [start, newEnd)。真正取文本与重扫放到 EDT 尾部，
     * 避免在 DocumentFilter 写锁里复制整篇文本、也避免在编辑事件中再发通知。
     */
    void edited(int start, int oldEnd, int newEnd) {
        if (!enabled || pendingReload) pendingReload = true;
        else if (!pendingEdit) {
            pendingEdit = true;
            editStart = start;
            editOldEnd = oldEnd;
            editNewEnd = newEnd;
        } else if (!merge(start, oldEnd, newEnd)) pendingReload = true;
        dirty = true;
        editTimer.restart();
    }

    /**
     * 80 ms 内的相邻编辑合并成一次增量：后一次落在已合并区间右侧时，只需把旧区间的终点
     * 顺延到第二次的删除终点、新终点取第二次的插入终点，快照仍是那份旧文本。
     */
    private boolean merge(int start, int oldEnd, int newEnd) {
        if (start < editNewEnd) return false;
        editOldEnd += oldEnd - editNewEnd;
        editNewEnd = newEnd;
        return true;
    }

    void applyTheme(boolean nextDark) {
        if (dark == nextDark) return;
        dark = nextDark;
        palette();
        bracketPainter = null; // 选中色属于主题，配对高亮跟着重建
        dirty = true;
        paintedFrom = paintedTo = -1;
        schedule();
    }

    /** 只重画可视行，用于滚动、缩放与窗口变化。 */
    void schedule() {
        if (queued || editTimer.isRunning()) return;
        queued = true;
        SwingUtilities.invokeLater(() -> {
            queued = false;
            paint();
        });
    }

    private void paint() {
        if (!pane.isDisplayable() || editTimer.isRunning()) return;
        if (composing()) { paintBrackets(new int[0]); return; } // 组合结束后 flushComposition → refresh 会重新排一次
        if (stale()) applyPending();
        boolean pairs = enabled && language() != LanguageId.PLAIN;
        paintBrackets(pairs ? highlighter.brackets().near(pane.getCaretPosition()) : new int[0]);
        if (!enabled) return;
        int count = highlighter.lineCount();
        if (count <= 0) { paintedFrom = paintedTo = -1; return; }
        int[] visible = visibleOffsets();
        int first = highlighter.lineOf(visible[0]), last = highlighter.lineOf(visible[1]);
        boolean longEdge = longLine(first) || longLine(last);
        int[] range;
        if (paintedFrom < 0) {
            range = paintRange(count, first, last, true);
        } else if (dirty) {
            range = paintRange(count, first, last, false);
        } else {
            if (first >= paintedFrom && last <= paintedTo
                    && (!longEdge || visible[0] == priorTop && visible[1] == priorBottom)) return;
            range = paintRange(count, first, last, true);
        }
        apply(range[0], range[1], visible[0], visible[1]);
        priorTop = visible[0]; priorBottom = visible[1];
        paintedFrom = range[0];
        paintedTo = range[1];
        dirty = false;
    }

    int[] fold(int caret) {
        switch (language()) {
            case JAVA: case C: case CPP: case JSON: break;
            default: return new int[0];
        }
        if (stale()) applyPending();
        return enabled ? highlighter.brackets().fold(caret) : new int[0];
    }

    private void paintBrackets(int[] pair) {
        if (pair.length == 2 && pair[0] == bracketFirst && pair[1] == bracketSecond) return; // 配对没变就别重贴
        javax.swing.text.Highlighter display = pane.getHighlighter();
        if (firstBracket != null) display.removeHighlight(firstBracket);
        if (secondBracket != null) display.removeHighlight(secondBracket);
        firstBracket = secondBracket = null;
        bracketFirst = bracketSecond = -1;
        if (pair.length == 0) return;
        if (bracketPainter == null) bracketPainter = new javax.swing.text.DefaultHighlighter.DefaultHighlightPainter(pane.getSelectionColor());
        try {
            firstBracket = display.addHighlight(pair[0], pair[0] + 1, bracketPainter);
            secondBracket = display.addHighlight(pair[1], pair[1] + 1, bracketPainter);
            bracketFirst = pair[0];
            bracketSecond = pair[1];
        } catch (javax.swing.text.BadLocationException stale) {
            if (firstBracket != null) display.removeHighlight(firstBracket);
            firstBracket = secondBracket = null;
        }
    }

    /** JTextPane.getText() 会把 \n 换成平台换行符；同步、高亮与断言都必须用文档原文。 */
    static String text(JTextPane pane) {
        javax.swing.text.Document document = pane.getDocument();
        try {
            return document.getText(0, document.getLength());
        } catch (javax.swing.text.BadLocationException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** 测试用：先把待处理的编辑落到词法快照上，再返回快照文本。包内可见供 DesktopTest 断言。 */
    String source() {
        if (stale()) applyPending();
        return highlighter.text();
    }

    private void applyPending() {
        boolean reload = pendingReload;
        if (requested != highlighter.language()) {
            highlighter.load(""); // 旧文本马上要被替换，先清空，省掉一次按新语言的重扫
            highlighter.setLanguage(requested);
            reload = true;
        }
        pendingEdit = pendingReload = false;
        String text = text(pane);
        boolean withinLimit = !TextCodec.exceedsUtf8Limit(text, TextCodec.STYLING_LIMIT_BYTES);
        if (withinLimit != enabled) {
            enabled = withinLimit;
            if (!enabled) { clearStyles(); highlighter.load(""); }
            reportLimit();
        }
        if (!enabled) return;
        if (reload) { // 多次编辑合并失败时偏移不再连续，只能整篇重扫
            reloads++;
            highlighter.load(text);
            paintedFrom = paintedTo = -1;
        } else {
            highlighter.update(text, editStart, editOldEnd, editNewEnd);
        }
    }

    /** 可视行窗口：脏行只刷可视区，滚动/首帧向上下各扩 PREFETCH 行。 */
    static int[] paintRange(int count, int first, int last, boolean prefetch) {
        int from = prefetch ? Math.max(0, first - PREFETCH) : first;
        int to = prefetch ? Math.min(count - 1, last + PREFETCH) : last;
        from = Math.max(0, Math.min(from, count - 1));
        to = Math.max(from, Math.min(to, count - 1));
        return new int[] {from, to};
    }

    private void clearStyles() {
        StyledDocument doc = pane.getStyledDocument();
        doc.setCharacterAttributes(0, doc.getLength(), new SimpleAttributeSet(), true);
    }

    private void reportLimit() {
        pane.putClientProperty(LIMITED, !enabled && language() != LanguageId.PLAIN);
    }

    private boolean longLine(int line) { return highlighter.lineEnd(line) - highlighter.lineStart(line) > SyntaxHighlighter.LONG_LINE; }

    /** 测试用：整篇重扫次数，用来确认 80 ms 内的相邻编辑确实走了增量。 */
    int reloads() { return reloads; }

    /** 一次清一整段连续行区间；超长行只清可视那一段，别为看不见的 10 万字做属性更新。 */
    private void apply(int from, int to, int top, int bottom) {
        StyledDocument document = pane.getStyledDocument();
        int length = document.getLength();
        highlighter.paintVisible(from, to, top, bottom, sink);
        int clearStart = Math.max(0, Math.min(highlighter.lineStart(from), length));
        int clearEnd = Math.min(highlighter.lineEnd(to), length);
        if (longLine(from)) clearStart = Math.max(clearStart, Math.min(top, clearEnd));
        if (longLine(to)) clearEnd = Math.max(clearStart, Math.min(bottom, clearEnd));
        if (clearStart < clearEnd) document.setCharacterAttributes(clearStart, clearEnd - clearStart, PLAIN, true);
        for (int i = 0; i < sink.size(); i++) {
            int start = sink.start(i), end = Math.min(sink.end(i), length);
            SimpleAttributeSet style = styles[sink.type(i)];
            if (style != null && start < end && start < length) document.setCharacterAttributes(start, end - start, style, true);
        }
    }

    private int[] visibleOffsets() {
        Rectangle rect = pane.getVisibleRect();
        int length = highlighter.text().length();
        if (rect.height <= 0 || rect.width <= 0) return new int[] {0, Math.min(length, 2048)};
        int top = clamp(pane.viewToModel(new Point(rect.x + 1, rect.y + 1)), length);
        int bottom = clamp(pane.viewToModel(new Point(rect.x + rect.width - 1, rect.y + rect.height - 1)), length);
        return new int[] {top, Math.max(top, bottom)};
    }

    private static int clamp(int offset, int length) {
        return offset < 0 ? 0 : Math.min(offset, length);
    }

    /** 组合输入期间不贴色，否则会覆盖 StyleConstants.ComposedTextAttribute 的下划线。 */
    private boolean composing() {
        try {
            int caret = Math.min(pane.getCaretPosition(), pane.getDocument().getLength());
            Element run = pane.getStyledDocument().getCharacterElement(caret);
            return run.getAttributes().isDefined(StyleConstants.ComposedTextAttribute);
        } catch (RuntimeException gone) {
            return false;
        }
    }

    private void palette() {
        java.util.Arrays.fill(styles, null);
        style(TokenType.KEYWORD, color(TokenType.KEYWORD, dark), 0);
        style(TokenType.TYPE, color(TokenType.TYPE, dark), 0);
        style(TokenType.LITERAL, color(TokenType.LITERAL, dark), 0);
        style(TokenType.NUMBER, color(TokenType.NUMBER, dark), 0);
        style(TokenType.STRING, color(TokenType.STRING, dark), 0);
        style(TokenType.CHAR, color(TokenType.CHAR, dark), 0);
        style(TokenType.COMMENT, color(TokenType.COMMENT, dark), ITALIC);
        style(TokenType.ANNOTATION, color(TokenType.ANNOTATION, dark), 0);
        style(TokenType.PREPROCESSOR, color(TokenType.PREPROCESSOR, dark), 0);
        style(TokenType.OPERATOR, color(TokenType.OPERATOR, dark), 0);
        style(TokenType.TAG, color(TokenType.TAG, dark), 0);
        style(TokenType.ATTRIBUTE, color(TokenType.ATTRIBUTE, dark), 0);
        style(TokenType.HEADING, color(TokenType.HEADING, dark), BOLD);
        style(TokenType.LINK, color(TokenType.LINK, dark), 0);
        style(TokenType.CODE, color(TokenType.CODE, dark), 0);
        style(TokenType.EMPHASIS, color(TokenType.EMPHASIS, dark), ITALIC);
        style(TokenType.LIST_MARKER, color(TokenType.LIST_MARKER, dark), 0);
        style(TokenType.QUOTE, color(TokenType.QUOTE, dark), 0);
        style(TokenType.TABLE, color(TokenType.TABLE, dark), 0);
        style(TokenType.STRONG, color(TokenType.STRONG, dark), BOLD);
        style(TokenType.STRIKE, color(TokenType.STRIKE, dark), STRIKE);
        style(TokenType.MARKER, color(TokenType.MARKER, dark), 0);
    }

    private void style(byte type, Color color, int flags) {
        if (color == null && flags == 0) return;
        SimpleAttributeSet set = new SimpleAttributeSet();
        if (color != null) StyleConstants.setForeground(set, color);
        if ((flags & ITALIC) != 0) StyleConstants.setItalic(set, true);
        if ((flags & BOLD) != 0) StyleConstants.setBold(set, true);
        if ((flags & STRIKE) != 0) StyleConstants.setStrikeThrough(set, true);
        styles[type] = set;
    }

    private static final int ITALIC = 1, BOLD = 2, STRIKE = 4;

    /** 明暗两套 token 配色（设计附录 A），预览页复用同一份色值。 */
    static Color color(byte type, boolean dark) {
        switch (type) {
            case TokenType.KEYWORD: return dark ? new Color(0xC586C0) : new Color(0xAF00DB);
            case TokenType.TYPE: return dark ? new Color(0x4EC9B0) : new Color(0x267F99);
            case TokenType.LITERAL: return dark ? new Color(0x569CD6) : new Color(0x0033B3);
            case TokenType.NUMBER: return dark ? new Color(0xB5CEA8) : new Color(0x098658);
            case TokenType.STRING: return dark ? new Color(0xCE9178) : new Color(0xA31515);
            case TokenType.CHAR: return dark ? new Color(0xCE9178) : new Color(0xA31515);
            case TokenType.COMMENT: return dark ? new Color(0x6A9955) : new Color(0x008000);
            case TokenType.ANNOTATION: return dark ? new Color(0xDCDCAA) : new Color(0x6B6B00);
            case TokenType.PREPROCESSOR: return dark ? new Color(0x9CDCFE) : new Color(0x6B6B6B);
            case TokenType.OPERATOR: return dark ? new Color(0xD4D4D4) : new Color(0x383838);
            case TokenType.TAG: return dark ? new Color(0x569CD6) : new Color(0x800000);
            case TokenType.ATTRIBUTE: return dark ? new Color(0x9CDCFE) : new Color(0xB35C00);
            case TokenType.HEADING: return dark ? new Color(0x60A5FA) : new Color(0x1D4ED8);
            case TokenType.LINK: return dark ? new Color(0x60A5FA) : new Color(0x1D4ED8);
            case TokenType.CODE: return dark ? new Color(0xCE9178) : new Color(0xA31515);
            case TokenType.LIST_MARKER: return dark ? new Color(0x60A5FA) : new Color(0x2563EB);
            case TokenType.QUOTE: return dark ? new Color(0x94A3B8) : new Color(0x64748B);
            case TokenType.TABLE: return dark ? new Color(0x94A3B8) : new Color(0x64748B);
            case TokenType.MARKER: return dark ? new Color(0x94A3B8) : new Color(0x94A3B8);
            default: return null;
        }
    }
}
