package txteditor.windows;

import txteditor.core.TextCodec;
import txteditor.core.TextKeys;
import txteditor.core.text.LanguageId;
import txteditor.core.text.SyntaxHighlighter;
import txteditor.core.text.TokenSink;
import txteditor.core.text.TokenType;
import txteditor.core.text.md.MdDocument;
import txteditor.core.text.md.MdParser;
import txteditor.core.text.md.MdSpan;
import javax.swing.JTextPane;
import javax.swing.SwingUtilities;
import javax.swing.text.AttributeSet;
import javax.swing.text.DefaultStyledDocument;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.Style;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyleContext;
import java.awt.Color;
import java.awt.Font;
import com.formdev.flatlaf.util.UIScale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Markdown 只读预览：块级结构连续写进一个 DefaultStyledDocument，代码块只上色不嵌组件。
 * 文档先离线建好再挂到 JTextPane，避免每次插入触发一次重排。
 */
final class MarkdownPreview {
    private static final String FAMILY = "Microsoft YaHei UI";
    /** shortcut: 预览字号固定，不跟随编辑区缩放；等预览成为主视图再接 zoom 参数。 */
    private static final int BODY = 15, CODE = 14;
    /** 超过这个字符数的文档，块排版放到后台线程，别把 EDT 按在那里。 */
    private static final int ASYNC_CHARS = 256 * 1024;
    private static final Runnable NOTHING = () -> { };
    private final JTextPane pane = new JTextPane();
    /** 后台建稿；单线程保证同一时刻只有一份在排。 */
    private final ExecutorService builder = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "txteditor-preview");
        thread.setDaemon(true);
        return thread;
    });
    private boolean dark;
    private MdDocument document;
    private int[] renderedStarts = new int[0];
    /** 越来越大：只有最新一次请求的结果才允许挂上去。 */
    private int generation;
    /** 主题相关的颜色与属性集只建一次，逐块新建纯属浪费。 */
    private Color text, codeBackground, tableHead, mutedColor, headingColor, accentColor, surfaceColor;
    private final Color[] tokenColors = new Color[TokenType.COUNT];
    private SimpleAttributeSet bold, italic, strike, code, link, paragraph, box, cell, head, muted;

    MarkdownPreview() {
        palette();
        pane.setEditable(false);
        pane.setBorder(javax.swing.BorderFactory.createEmptyBorder(UIScale.scale(22), UIScale.scale(26), UIScale.scale(22), UIScale.scale(26)));
        pane.getAccessibleContext().setAccessibleName("Markdown 预览区");
    }

    JTextPane pane() { return pane; }

    void dispose() { generation++; builder.shutdownNow(); }

    MdDocument document() { return document; }
    int renderedStart(int block) { return renderedStarts[block]; }
    int blockAt(int offset) {
        if (renderedStarts.length == 0) return -1;
        int index = java.util.Arrays.binarySearch(renderedStarts, offset);
        return index >= 0 ? index : Math.max(0, -index - 2);
    }

    private boolean serif;

    void setSerif(boolean serif) { this.serif = serif; }

    void setStylePalette(Color accent, Color surface) {
        this.accentColor = accent;
        this.surfaceColor = surface;
        palette();
    }

    void render(String source, boolean dark) { render(source, dark, NOTHING); }

    /** after 在新文档挂上之后执行（同步路径立刻执行），用来复位滚动条。 */
    void render(String source, boolean dark, Runnable after) {
        if (this.dark != dark) {
            this.dark = dark;
            palette();
        }
        final int ticket = ++generation;
        final String text = source;
        final String family = serif ? Font.SERIF : FAMILY;
        if (text.length() > ASYNC_CHARS) {
            builder.execute(() -> {
                Built built = build(text, family);
                SwingUtilities.invokeLater(() -> {
                    if (ticket != generation) return; // 已有更新的请求，这份丢掉
                    install(built);
                    after.run();
                });
            });
            return;
        }
        install(build(text, family));
        after.run();
    }

    /** 排版只是纯数据变换，不碰组件，所以可以离开 EDT 跑。 */
    private Built build(String source, String family) {
        boolean tooLarge = TextCodec.exceedsUtf8Limit(source, TextCodec.STYLING_LIMIT_BYTES);
        MdDocument parsed = MdParser.parse(tooLarge ? "" : source);
        int[] starts = new int[parsed.isPlain() ? 0 : parsed.count()];
        // 一份引擎 + 一份 sink 服务整篇代码块：原来每块都要新建一套。
        SyntaxHighlighter engine = new SyntaxHighlighter();
        TokenSink tokens = new TokenSink();
        DefaultStyledDocument target = new DefaultStyledDocument();
        Style base = target.getStyle(StyleContext.DEFAULT_STYLE);
        StyleConstants.setFontFamily(base, family);
        StyleConstants.setFontSize(base, UIScale.scale(BODY));
        StyleConstants.setForeground(base, text);
        try {
            if (tooLarge) target.insertString(0, TextKeys.STYLING_TOO_LARGE, muted);
            else if (parsed.isPlain()) {
                target.insertString(0, TextKeys.PREVIEW_NODE_LIMIT + "\n\n", muted);
                target.insertString(target.getLength(), source, null);
            } else if (parsed.count() == 0) target.insertString(0, "（空文档）", muted);
            else for (int block = 0; block < parsed.count(); block++) {
                starts[block] = target.getLength();
                renderBlock(target, parsed, block, engine, tokens);
            }
        } catch (javax.swing.text.BadLocationException impossible) {
            throw new IllegalStateException(impossible);
        }
        return new Built(parsed, starts, target);
    }

    private void install(Built built) {
        document = built.document;
        renderedStarts = built.starts;
        int caret = Math.min(pane.getCaretPosition(), built.target.getLength());
        pane.setDocument(built.target);
        // 保留原光标，别让预览先跳回顶部再被异步滚回去
        pane.setCaretPosition(caret);
    }

    private static final class Built {
        final MdDocument document;
        final int[] starts;
        final DefaultStyledDocument target;

        Built(MdDocument document, int[] starts, DefaultStyledDocument target) {
            this.document = document;
            this.starts = starts;
            this.target = target;
        }
    }

    private void renderBlock(DefaultStyledDocument target, MdDocument document, int block,
                             SyntaxHighlighter engine, TokenSink tokens) throws javax.swing.text.BadLocationException {
        switch (document.type(block)) {
            case MdDocument.HEADING: {
                int level = Math.max(1, Math.min(6, document.level(block)));
                SimpleAttributeSet attr = new SimpleAttributeSet();
                StyleConstants.setBold(attr, true);
                StyleConstants.setFontSize(attr, UIScale.scale(headingSize(level)));
                StyleConstants.setForeground(attr, level <= 2 ? headingColor : text);
                StyleConstants.setSpaceAbove(attr, level <= 2 ? 18f : 12f);
                StyleConstants.setSpaceBelow(attr, 6f);
                insert(target, document.source(block), attr, attr);
                break;
            }
            case MdDocument.LIST_ITEM: {
                int level = Math.max(0, Math.min(6, document.level(block)));
                String prefix = repeat("  ", level) + document.listPrefix(block);
                SimpleAttributeSet marker = new SimpleAttributeSet();
                StyleConstants.setForeground(marker, color(TokenType.LIST_MARKER));
                SimpleAttributeSet para = new SimpleAttributeSet();
                StyleConstants.setLeftIndent(para, 18f * (level + 1));
                StyleConstants.setSpaceBelow(para, 2f);
                inline(target, document, block, prefix, marker, para, null);
                break;
            }
            case MdDocument.QUOTE: {
                SimpleAttributeSet marker = new SimpleAttributeSet();
                StyleConstants.setForeground(marker, color(TokenType.QUOTE));
                SimpleAttributeSet para = new SimpleAttributeSet();
                StyleConstants.setLeftIndent(para, 14f);
                StyleConstants.setRightIndent(para, 8f);
                StyleConstants.setSpaceBelow(para, 4f);
                SimpleAttributeSet body = new SimpleAttributeSet();
                StyleConstants.setForeground(body, color(TokenType.QUOTE));
                StyleConstants.setItalic(body, true);
                int depth = Math.max(1, document.quote(block));
                inline(target, document, block, repeat("▎ ", depth), marker, para, body);
                break;
            }
            case MdDocument.RULE: {
                SimpleAttributeSet rule = new SimpleAttributeSet();
                StyleConstants.setForeground(rule, color(TokenType.TABLE));
                StyleConstants.setSpaceAbove(rule, 8f);
                StyleConstants.setSpaceBelow(rule, 8f);
                insert(target, "────────────", rule, rule);
                break;
            }
            case MdDocument.CODE: code(target, document, block, engine, tokens); break;
            case MdDocument.TABLE: table(target, document, block); break;
            default: inline(target, document, block, null, null, paragraph, null);
        }
    }

    /** 标记符（**、``、[]() 等）不复制进预览，只保留正文与行内样式。 */
    private void inline(DefaultStyledDocument target, MdDocument document, int block, String prefix,
                        AttributeSet prefixAttr, AttributeSet paragraphStyle, AttributeSet body)
            throws javax.swing.text.BadLocationException {
        int start = target.getLength();
        if (prefix != null) target.insertString(start, prefix, prefixAttr);
        int bodyStart = target.getLength();
        MdSpan[] spans = document.inline(block);
        int[] from = new int[spans.length], to = new int[spans.length];
        java.util.Arrays.fill(from, -1);
        StringBuilder out = new StringBuilder();
        String source = document.text();
        int pos = document.content(block), stop = document.contentEnd(block), span = 0;
        while (pos < stop) {
            if (span < spans.length && pos >= spans[span].end) { span++; continue; }
            if (span < spans.length && pos >= spans[span].start) {
                if (spans[span].marker) { pos = spans[span].end; span++; continue; }
                if (from[span] < 0) from[span] = out.length();
                out.append(source.charAt(pos++));
                if (pos >= spans[span].end) to[span] = out.length();
                continue;
            }
            out.append(source.charAt(pos++));
        }
        target.insertString(bodyStart, out.toString() + "\n", body);
        for (int i = 0; i < spans.length; i++) {
            if (from[i] < 0 || to[i] <= from[i]) continue;
            AttributeSet attr = spanStyle(spans[i].type);
            if (attr != null) target.setCharacterAttributes(bodyStart + from[i], to[i] - from[i], attr, false);
        }
        target.setParagraphAttributes(start, target.getLength() - start, paragraphStyle, false);
    }

    private AttributeSet spanStyle(byte type) {
        switch (type) {
            case MdSpan.BOLD: return bold;
            case MdSpan.ITALIC: return italic;
            case MdSpan.STRIKE: return strike;
            case MdSpan.CODE: return code;
            case MdSpan.LINK: return link;
            default: return null;
        }
    }

    private void code(DefaultStyledDocument target, MdDocument document, int block,
                      SyntaxHighlighter engine, TokenSink tokens) throws javax.swing.text.BadLocationException {
        String source = document.source(block);
        if (source.endsWith("\n")) source = source.substring(0, source.length() - 1);
        int start = target.getLength();
        insert(target, source, box, box);
        LanguageId language = language(document.language(block));
        if (language == LanguageId.PLAIN) return;
        if (engine.language() != language) {
            engine.load("");
            engine.setLanguage(language);
        }
        engine.load(source);
        engine.paint(0, engine.lineCount() - 1, tokens);
        for (int i = 0; i < tokens.size(); i++) {
            Color foreground = color(tokens.type(i));
            if (foreground == null) continue;
            SimpleAttributeSet attr = new SimpleAttributeSet();
            StyleConstants.setForeground(attr, foreground);
            target.setCharacterAttributes(start + tokens.start(i), tokens.end(i) - tokens.start(i), attr, false);
        }
    }

    private void table(DefaultStyledDocument target, MdDocument document, int block) throws javax.swing.text.BadLocationException {
        String raw = document.raw(block);
        String[] lines = raw.split("\n", -1);
        for (int row = 0; row < lines.length; row++) {
            String line = lines[row];
            if (line.isEmpty() || (row == 1 && MdParser.tableDelimiter(line, 0, line.length()))) continue;
            AttributeSet style = row == 0 ? head : cell;
            insert(target, line, style, style);
        }
    }

    /** 一段正文；attrs 同时用于字符与段落，保证底色、行距一致。 */
    private void insert(DefaultStyledDocument target, String text, AttributeSet attrs, AttributeSet paragraphStyle)
            throws javax.swing.text.BadLocationException {
        int start = target.getLength();
        target.insertString(start, text + "\n", attrs);
        target.setParagraphAttributes(start, target.getLength() - start, paragraphStyle, false);
    }

    private int headingSize(int level) {
        switch (level) {
            case 1: return BODY + 10;
            case 2: return BODY + 6;
            case 3: return BODY + 3;
            case 4: return BODY + 1;
            default: return BODY;
        }
    }

    /** 明暗两套颜色与属性集；切主题时整份重建，之后每块直接复用。 */
    private void palette() {
        java.util.Arrays.fill(tokenColors, null);
        text = dark ? new Color(0xE5ECF6) : new Color(0x172033);
        Color accent = accentColor != null ? accentColor : color(TokenType.HEADING);
        headingColor = dark ? StyleChrome.mix(accent, Color.WHITE, 0.12f)
                : StyleChrome.mix(accent, new Color(0x172033), 0.22f);
        if (surfaceColor != null) {
            codeBackground = StyleChrome.mix(surfaceColor, dark ? Color.WHITE : accent, dark ? 0.08f : 0.07f);
            tableHead = StyleChrome.mix(surfaceColor, accent, dark ? 0.16f : 0.11f);
        } else {
            codeBackground = dark ? new Color(0x223046) : new Color(0xF1F5F9);
            tableHead = dark ? new Color(0x223046) : new Color(0xEFF3F8);
        }
        mutedColor = SyntaxPainter.color(TokenType.QUOTE, dark);

        bold = new SimpleAttributeSet();
        StyleConstants.setBold(bold, true);
        if (dark) StyleConstants.setForeground(bold, text);

        italic = new SimpleAttributeSet();
        StyleConstants.setItalic(italic, true);

        strike = new SimpleAttributeSet();
        StyleConstants.setStrikeThrough(strike, true);
        StyleConstants.setForeground(strike, mutedColor);

        code = new SimpleAttributeSet();
        StyleConstants.setFontFamily(code, Font.MONOSPACED);
        StyleConstants.setFontSize(code, UIScale.scale(BODY - 1));
        StyleConstants.setForeground(code, SyntaxPainter.color(TokenType.CODE, dark));
        StyleConstants.setBackground(code, codeBackground);

        link = new SimpleAttributeSet();
        StyleConstants.setForeground(link, SyntaxPainter.color(TokenType.LINK, dark));
        StyleConstants.setUnderline(link, true);

        paragraph = new SimpleAttributeSet();
        StyleConstants.setLineSpacing(paragraph, 0.24f);
        StyleConstants.setSpaceBelow(paragraph, UIScale.scale(7f));

        box = new SimpleAttributeSet();
        StyleConstants.setFontFamily(box, Font.MONOSPACED);
        StyleConstants.setFontSize(box, UIScale.scale(CODE));
        StyleConstants.setForeground(box, text);
        StyleConstants.setBackground(box, codeBackground);
        StyleConstants.setLeftIndent(box, UIScale.scale(12f));
        StyleConstants.setRightIndent(box, UIScale.scale(12f));
        StyleConstants.setSpaceAbove(box, UIScale.scale(4f));
        StyleConstants.setSpaceBelow(box, UIScale.scale(8f));

        cell = new SimpleAttributeSet();
        StyleConstants.setFontFamily(cell, Font.MONOSPACED);
        StyleConstants.setFontSize(cell, UIScale.scale(CODE));
        StyleConstants.setForeground(cell, text);
        StyleConstants.setSpaceBelow(cell, 0f);

        head = new SimpleAttributeSet(cell);
        StyleConstants.setBold(head, true);
        StyleConstants.setBackground(head, tableHead);

        muted = new SimpleAttributeSet();
        StyleConstants.setForeground(muted, mutedColor);
    }

    /** token 色按类型只建一次：整篇同类 token 共用一个 Color 实例。 */
    private Color color(byte type) {
        if (type < 0 || type >= tokenColors.length) return null;
        Color cached = tokenColors[type];
        if (cached == null) {
            cached = SyntaxPainter.color(type, dark);
            tokenColors[type] = cached;
        }
        return cached;
    }

    private static String repeat(String value, int times) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < times; i++) out.append(value);
        return out.toString();
    }

    /** 围栏标记里的语言名（java / c / json …）映射回语言，未知按纯文本。 */
    static LanguageId language(String name) {
        if (name == null || name.isEmpty()) return LanguageId.PLAIN;
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        if (lower.equals("js") || lower.equals("javascript") || lower.equals("ts") || lower.equals("python")
                || lower.equals("py") || lower.equals("sql") || lower.equals("sh") || lower.equals("bash")) {
            return LanguageId.PLAIN;
        }
        if (lower.equals("html") || lower.equals("htm") || lower.equals("svg")) return LanguageId.XML;
        if (lower.equals("c++") || lower.equals("cxx") || lower.equals("cc") || lower.equals("hpp")) return LanguageId.CPP;
        return LanguageId.forFileName("x." + lower);
    }
}
