package txteditor.core;

import java.util.Random;
import txteditor.core.text.LanguageId;
import txteditor.core.text.SyntaxHighlighter;
import txteditor.core.text.TokenSink;
import txteditor.core.text.TokenType;
import txteditor.core.text.LineIndex;
import txteditor.core.text.md.MdDocument;
import txteditor.core.text.md.MdParser;
import txteditor.core.text.md.MdSpan;

/** 高亮与 Markdown 的 JVM 测试；重点是"增量结果 == 全量结果"。 */
public final class TextTest {
    private static int checks;

    public static void main(String[] args) {
        languages();
        lineIndex();
        javaTokens();
        multiLineStates();
        surrogateTokens();
        lexerEdges();
        markdownEdges();
        tokenSinkGrowth();
        longLineState();
        incremental();
        markdown();
        markdownLimits();
        navigation();
        System.out.println("TextTest " + checks + " checks passed");
    }

    private static void navigation() {
        SyntaxHighlighter syntax = new SyntaxHighlighter();
        syntax.setLanguage(LanguageId.JAVA);
        String code = "{\n  String value = \"}\"; // }\n  /* ( */ call(array[0]);\n}";
        syntax.load(code);
        int[] pair = syntax.brackets().near(1);
        eq(0, pair[0]);
        eq(code.length() - 1, pair[1]);
        eq("[0, 3]", java.util.Arrays.toString(syntax.brackets().fold(code.indexOf("call"))));
        eq(0, syntax.brackets().near(code.indexOf('}', 1)).length);
        eq(0, syntax.brackets().near(code.indexOf('(')).length);
        syntax.load("([)]");
        eq(0, syntax.brackets().near(1).length);
        // 字符串 token 里的括号整段跳过，其后的真括号仍要配对
        syntax.load("{\"}\"}");
        eq("[0, 4]", java.util.Arrays.toString(syntax.brackets().near(1)));
        MdDocument md = MdParser.parse("# A\n\nBody\n\n### B");
        eq(java.util.Arrays.asList(0, 2), md.headings());
        eq(1, md.blockAt(9));
        eq(2, md.blockAt(md.text().length()));
        eq("　　B", md.headingLabel(2));
        String longFence = "````\n```\ncode\n````\n# heading";
        MdDocument fenced = MdParser.parse(longFence);
        eq("```\ncode", fenced.source(0));
        eq(java.util.Arrays.asList(1), fenced.headings());
        syntax.setLanguage(LanguageId.MARKDOWN);
        syntax.load(longFence);
        eq(4, (int) syntax.stateAt(2));
        eq(0, (int) syntax.stateAt(4));
    }

    private static void languages() {
        eq(LanguageId.MARKDOWN, LanguageId.forFileName("笔记.md"));
        eq(LanguageId.JAVA, LanguageId.forFileName("A.JAVA"));
        eq(LanguageId.C, LanguageId.forFileName("main.c"));
        eq(LanguageId.CPP, LanguageId.forFileName("a.hpp"));
        eq(LanguageId.PLAIN, LanguageId.forFileName("readme"));
        eq(LanguageId.PLAIN, LanguageId.forFileName("a."));
        eq(LanguageId.JSON, LanguageId.detect("unknown", null, "  {\"a\":1}"));
        eq(LanguageId.JSON, LanguageId.detect("unknown", null, "[null, 1]"));
        eq(LanguageId.PLAIN, LanguageId.detect("unknown", null, "[便签]"));
        eq(LanguageId.PLAIN, LanguageId.detect("unknown", null, "{普通文本}"));
        eq(LanguageId.XML, LanguageId.detect("unknown", null, "<!doctype html>"));
        eq(LanguageId.XML, LanguageId.detect("unknown", null, "<?xml version=\"1.0\"?>"));
        eq(LanguageId.MARKDOWN, LanguageId.detect("unknown", "text/markdown", null));
        eq("未命名.md", LanguageId.MARKDOWN.defaultFileName());
        eq(LanguageId.PLAIN, LanguageId.parse("不存在的语言"));
        eq(LanguageId.JAVA, LanguageId.parse("JAVA"));
    }

    private static void lineIndex() {
        LineIndex index = new LineIndex();
        index.load("a\nbb\nccc");
        eq(3, index.count());
        eq(0, index.start(0));
        eq(1, index.end(0));
        eq(2, index.start(1));
        eq(4, index.end(1));
        eq(8, index.end(2));
        eq(0, index.lineOf(0));
        eq(1, index.lineOf(3));
        eq(2, index.lineOf(7));

        int[] change = index.update("a\nbbX\nccc", 4, 4, 5);
        eq(1, change[0]);
        eq(2, change[1]);
        eq(0, change[2]);
        eq(0, change[3]);
        eq(3, index.count());
        eq(6, index.start(2));

        change = index.update("a\n\nbbX\nccc", 1, 1, 2);
        eq(0, change[0]);
        eq(1, change[2]);
        eq(4, index.count());
        eq(2, index.start(1));
        eq(3, index.start(2));
        eq(7, index.start(3));

        change = index.update("a\nccc", 1, 6, 1);
        eq(2, index.count());
        eq(2, index.start(1));
        eq(5, index.end(1));
    }

    private static void javaTokens() {
        SyntaxHighlighter highlighter = new SyntaxHighlighter();
        highlighter.setLanguage(LanguageId.JAVA);
        highlighter.load("public class A {\n    int x = 42; // 注释\n    String s = \"hi\";\n}\n");
        TokenSink out = new TokenSink();
        highlighter.paint(0, 3, out);
        check(has(out, TokenType.KEYWORD, "public", highlighter.text()));
        check(has(out, TokenType.KEYWORD, "class", highlighter.text()));
        check(has(out, TokenType.TYPE, "int", highlighter.text()));
        check(has(out, TokenType.NUMBER, "42", highlighter.text()));
        check(has(out, TokenType.COMMENT, "// 注释", highlighter.text()));
        check(has(out, TokenType.STRING, "\"hi\"", highlighter.text()));
        check(has(out, TokenType.OPERATOR, "{", highlighter.text()));

        highlighter.setLanguage(LanguageId.C);
        highlighter.load("#include <stdio.h>\nint main(void) { return 0; }\n");
        highlighter.paint(0, 1, out);
        check(has(out, TokenType.PREPROCESSOR, "#include <stdio.h>", highlighter.text()));
        check(has(out, TokenType.TYPE, "int", highlighter.text()));

        highlighter.setLanguage(LanguageId.JSON);
        highlighter.load("{\"a\": [1, true, null]}");
        highlighter.paint(0, 0, out);
        check(has(out, TokenType.STRING, "\"a\"", highlighter.text()));
        check(has(out, TokenType.LITERAL, "true", highlighter.text()));

        highlighter.setLanguage(LanguageId.XML);
        highlighter.load("<a href=\"x\"><!-- c --></a>");
        highlighter.paint(0, 0, out);
        check(has(out, TokenType.TAG, "a", highlighter.text()));
        check(has(out, TokenType.ATTRIBUTE, "href", highlighter.text()));
        check(has(out, TokenType.STRING, "\"x\"", highlighter.text()));
        check(has(out, TokenType.COMMENT, "<!-- c -->", highlighter.text()));
    }

    private static void multiLineStates() {
        SyntaxHighlighter highlighter = new SyntaxHighlighter();
        highlighter.setLanguage(LanguageId.JAVA);
        highlighter.load("/*\n中间\n*/\nint a;\n");
        TokenSink out = new TokenSink();
        highlighter.paint(0, 0, out);
        check(out.size() == 1 && out.type(0) == TokenType.COMMENT);
        highlighter.paint(1, 1, out);
        check(out.size() == 1 && out.type(0) == TokenType.COMMENT);
        highlighter.paint(2, 2, out);
        check(out.size() == 1 && out.type(0) == TokenType.COMMENT);
        highlighter.paint(3, 3, out);
        check(has(out, TokenType.TYPE, "int", highlighter.text()));

        // 未闭合的注释一直延续到文件尾，不能报错也不能吞掉边界。
        highlighter.load("/* 没有结束\n仍注释");
        highlighter.paint(0, 1, out);
        check(out.size() == 2);
        eq(TokenType.COMMENT, out.type(1));
    }

    /** 代理项对不能被拆成两个 token：任何 token 边界都不能落在低代理项上。 */
    private static void surrogateTokens() {
        String text = "a😀b\n1😀2\n😀;\n";
        for (LanguageId language : LanguageId.values()) {
            SyntaxHighlighter highlighter = new SyntaxHighlighter();
            highlighter.setLanguage(language);
            highlighter.load(text);
            TokenSink out = new TokenSink();
            highlighter.paint(0, highlighter.lineCount() - 1, out);
            for (int i = 0; i < out.size(); i++) {
                check(!bisects(text, out.start(i)));
                check(!bisects(text, out.end(i)));
            }
        }
        // Markdown 的 \ 转义同样要跳过整个码点
        MdDocument escaped = MdParser.parse("\\😀**粗**");
        eq(1, count(escaped.inline(0), MdSpan.BOLD));
        for (MdSpan span : escaped.inline(0)) {
            check(!bisects(escaped.text(), span.start));
            check(!bisects(escaped.text(), span.end));
        }
    }

    private static boolean bisects(String text, int offset) {
        return offset > 0 && offset < text.length() && Character.isLowSurrogate(text.charAt(offset));
    }

    /** 语言能力位与行尾状态：C/C++ 无文本块、Java 文本块认转义、未闭合 ' 不吞正文。 */
    private static void lexerEdges() {
        SyntaxHighlighter highlighter = new SyntaxHighlighter();
        TokenSink out = new TokenSink();
        for (LanguageId language : new LanguageId[] {LanguageId.C, LanguageId.CPP}) {
            highlighter.setLanguage(language);
            highlighter.load("\"\"\"x\"\"\"\nint a;\n");
            highlighter.paint(0, 0, out);
            eq(3, out.size()); // C/C++ 的 """ 是空串 + "x" + 空串
            highlighter.paint(1, 1, out);
            check(has(out, TokenType.TYPE, "int", highlighter.text()));
        }

        highlighter.setLanguage(LanguageId.JAVA);
        highlighter.load("\"\"\"\n\\\"\"\"\n\"\"\"\nint a;\n");
        highlighter.paint(1, 1, out);
        check(out.size() == 1 && out.type(0) == TokenType.STRING);
        highlighter.paint(3, 3, out);
        check(has(out, TokenType.TYPE, "int", highlighter.text()));

        highlighter.setLanguage(LanguageId.C);
        highlighter.load("'a b c\nint d;\n");
        highlighter.paint(0, 0, out);
        check(has(out, TokenType.IDENTIFIER, "b", highlighter.text()));

        highlighter.setLanguage(LanguageId.JAVA);
        highlighter.load("# x\nint a;\n");
        highlighter.paint(0, 0, out);
        check(!has(out, TokenType.PREPROCESSOR, "# x", highlighter.text()));

        highlighter.setLanguage(LanguageId.XML);
        highlighter.load("<a href=\"x\ny\">t</a>");
        highlighter.paint(1, 1, out);
        check(has(out, TokenType.STRING, "y\"", highlighter.text()));
        highlighter.paint(0, 1, out);
        check(has(out, TokenType.ATTRIBUTE, "href", highlighter.text()));
        check(!has(out, TokenType.ATTRIBUTE, "y", highlighter.text()));
    }

    /** 分割线长度、单行围栏、待办与链接、表格分隔行、嵌套引用、制表符。 */
    private static void markdownEdges() {
        SyntaxHighlighter highlighter = new SyntaxHighlighter();
        highlighter.setLanguage(LanguageId.MARKDOWN);
        TokenSink out = new TokenSink();
        highlighter.load("----\n***\n```inline```\n");
        highlighter.paint(0, 0, out);
        check(out.size() == 1 && out.type(0) == TokenType.OPERATOR);
        highlighter.paint(1, 1, out);
        check(out.size() == 1 && out.type(0) == TokenType.OPERATOR);
        eq(0, (int) highlighter.stateAt(2));

        MdDocument inlineFence = MdParser.parse("```inline```");
        eq(MdDocument.PARAGRAPH, inlineFence.type(0));
        check(count(inlineFence.inline(0), MdSpan.CODE) > 0);

        MdDocument link = MdParser.parse("- [x](https://a.b)");
        eq(MdDocument.LIST_ITEM, link.type(0));
        check(!link.checked(0));
        eq("• ", link.listPrefix(0));
        eq("https://a.b", link.inline(0)[1].linkTarget);
        check(MdDocument.isSafeLink("HTTP://example.org"));
        check(MdDocument.isSafeLink("mailto:editor@example.org"));
        check(!MdDocument.isSafeLink(null));
        for (String target : new String[] {"file:/doc", "javascript:alert(1)", "data:text/plain,x", "httpsx://x", "httpſ://x", " https://x"}) {
            check(!MdDocument.isSafeLink(target));
            eq(0, MdParser.parse("[文字](" + target + ")").inline(0).length);
        }
        MdDocument image = MdParser.parse("![图片😀](https://example.org/x) ![](https://example.org/y) []() ``");
        eq(0, MdParser.parse("空内容 **** ~~~~").inline(0).length);
        MdSpan[] imageSpans = image.inline(0);
        eq(4, imageSpans.length);
        eq("![", image.text().substring(imageSpans[0].start, imageSpans[0].end));
        eq("图片😀", image.text().substring(imageSpans[0].end, imageSpans[1].start));
        for (MdSpan span : imageSpans) check(span.marker && span.end > span.start && span.linkTarget == null);
        java.util.Locale previous = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(new java.util.Locale("ar"));
            eq("共 12 处匹配", TextKeys.of(TextKeys.MATCH_COUNT, 12));
        } finally { java.util.Locale.setDefault(previous); }

        MdDocument notTable = MdParser.parse("a | b\n---\n");
        eq(MdDocument.PARAGRAPH, notTable.type(0));
        eq(MdDocument.RULE, notTable.type(1));

        MdDocument nested = MdParser.parse("> > nested");
        eq((byte) 2, nested.quote(0));
        eq("nested", nested.source(0));

        eq(MdDocument.HEADING, MdParser.parse("#\tTitle").type(0));
        eq(MdDocument.LIST_ITEM, MdParser.parse("\t- item").type(0));

        // 两行代码块没有可折叠的正文，fold 必须返回空，避免误藏闭括号行
        highlighter.setLanguage(LanguageId.JAVA);
        highlighter.load("{\n}");
        eq(0, highlighter.brackets().fold(1).length);
    }

    /** 平铺数组扩容后下标不能错位（每 token 2 个 int）。 */
    private static void tokenSinkGrowth() {
        TokenSink sink = new TokenSink();
        for (int i = 0; i < 200; i++) sink.add(i, i + 1, TokenType.NUMBER);
        eq(200, sink.size());
        for (int i = 0; i < 200; i++) {
            eq(i, sink.start(i));
            eq(i + 1, sink.end(i));
            eq(TokenType.NUMBER, sink.type(i));
        }
        sink.clear();
        sink.add(0, 100, TokenType.STRING);
        eq(1, sink.size());
        eq(0, sink.start(0));
        eq(100, sink.end(0));
    }

    /** 超长行仍从行首扫到可视区末尾，可视区内的 token 必须与全量结果一致。 */
    private static void longLineState() {
        String longLine = "/*" + new String(new char[120_000]).replace('\0', 'x') + "*/\nint b;\n";
        SyntaxHighlighter highlighter = new SyntaxHighlighter();
        highlighter.setLanguage(LanguageId.JAVA);
        highlighter.load(longLine);
        int from = 60_000, to = 60_010;
        TokenSink window = new TokenSink();
        highlighter.paintVisible(0, 1, from, to, window);
        eq(1, window.size());
        eq(TokenType.COMMENT, window.type(0));
        eq(from, window.start(0));
        eq(to, window.end(0));
        TokenSink whole = new TokenSink();
        highlighter.paint(0, 1, whole);
        StringBuilder expected = new StringBuilder();
        for (int i = 0; i < whole.size(); i++) {
            if (whole.end(i) <= from || whole.start(i) >= to) continue;
            expected.append(whole.type(i)).append(':').append(Math.max(from, whole.start(i)))
                    .append('-').append(Math.min(to, whole.end(i))).append(';');
        }
        eq(expected.toString(), dump(window));
    }

    private static void incremental() {
        Random random = new Random(20261028L);
        for (LanguageId language : new LanguageId[] {LanguageId.JAVA, LanguageId.MARKDOWN, LanguageId.C, LanguageId.CPP,
                LanguageId.JSON, LanguageId.XML}) {
            StringBuilder buffer = new StringBuilder(seed(language));
            SyntaxHighlighter highlighter = new SyntaxHighlighter();
            highlighter.setLanguage(language);
            highlighter.load(buffer.toString());
            for (int step = 0; step < 1200; step++) {
                int start, oldEnd, newEnd;
                int operation = random.nextInt(4);
                if (operation == 0 || buffer.length() == 0) {
                    int at = random.nextInt(buffer.length() + 1);
                    String insert = fragment(random, language);
                    start = at;
                    oldEnd = at;
                    buffer.insert(at, insert);
                    newEnd = at + insert.length();
                } else if (operation == 1) {
                    int at = random.nextInt(buffer.length());
                    int length = Math.min(buffer.length() - at, 1 + random.nextInt(6));
                    start = at;
                    oldEnd = at + length;
                    buffer.delete(at, oldEnd);
                    newEnd = at;
                } else {
                    int at = random.nextInt(buffer.length());
                    int length = Math.min(buffer.length() - at, 1 + random.nextInt(4));
                    String insert = fragment(random, language);
                    start = at;
                    oldEnd = at + length;
                    buffer.replace(at, oldEnd, insert);
                    newEnd = at + insert.length();
                }
                highlighter.update(buffer.toString(), start, oldEnd, newEnd);
                eq(dump(highlighter), full(buffer.toString(), language));
            }
        }
    }

    private static void markdownLimits() {
        MdDocument lists = MdParser.parse("7. first\n  8) second\n- [ ] pending\n- [x] done");
        eq("7. ", lists.listPrefix(0));
        eq("8) ", lists.listPrefix(1));
        eq("☐ ", lists.listPrefix(2));
        eq("☑ ", lists.listPrefix(3));
        String quoted = new String(new char[128]).replace('\0', '>') + " *text*";
        MdDocument quote = MdParser.parse(quoted);
        eq(MdDocument.LITERAL, quote.type(0));
        eq(0, quote.inline(0).length);
        eq(quoted, quote.source(0));

        StringBuilder many = new StringBuilder();
        for (int i = 0; i < MdParser.BLOCK_LIMIT; i++) many.append("# x\n");
        check(!MdParser.parse(many.toString()).isPlain());
        MdDocument fallback = MdParser.parse(many.append("# final\n").toString());
        check(fallback.isPlain());
        check(fallback.text().endsWith("# final\n"));

        String longLine = "//" + new String(new char[120_000]).replace('\0', '[') + "😀x";
        MdDocument paragraph = MdParser.parse(longLine);
        eq(0, paragraph.inline(0).length);
        SyntaxHighlighter highlighter = new SyntaxHighlighter();
        highlighter.setLanguage(LanguageId.MARKDOWN);
        highlighter.load(longLine);
        highlighter.setLanguage(LanguageId.JAVA);
        TokenSink clipped = new TokenSink();
        highlighter.paintVisible(0, 0, longLine.length() - 2, longLine.length() - 1, clipped);
        eq(1, clipped.size());
        eq(longLine.length() - 3, clipped.start(0));
        eq(longLine.length() - 1, clipped.end(0));
    }

    private static void markdown() {
        String source = "# 标题\n\n正文 **粗体** 与 `code` 和 [链接](http://a.b)\n\n"
                + "```java\nint x;\n```\n\n- 项目\n> 引用\n";
        MdDocument document = MdParser.parse(source);
        eq(5, document.count());
        eq(MdDocument.HEADING, document.type(0));
        eq((byte) 1, document.level(0));
        eq("标题", document.source(0));
        eq(MdDocument.PARAGRAPH, document.type(1));
        eq(MdDocument.CODE, document.type(2));
        eq("java", document.language(2));
        eq("int x;", document.source(2));
        eq(MdDocument.LIST_ITEM, document.type(3));
        eq("项目", document.source(3));
        eq(MdDocument.QUOTE, document.type(4));
        eq((byte) 1, document.quote(4));

        MdSpan[] spans = document.inline(1);
        eq(1, count(spans, MdSpan.BOLD));
        eq(1, count(spans, MdSpan.CODE));
        eq(1, count(spans, MdSpan.LINK));
        boolean hidesMarkers = false;
        for (MdSpan span : spans) if (span.marker) hidesMarkers = true;
        check(hidesMarkers);

        MdDocument tasks = MdParser.parse("- [x] 已完成\n- [ ] 未完成\n\n| a | b |\n|---|---|\n| 1 | 2 |\n");
        eq(3, tasks.count());
        check(tasks.checked(0));
        check(!tasks.checked(1));
        eq(MdDocument.TABLE, tasks.type(2));

        eq(0, MdParser.parse("").count());
        eq(1, MdParser.parse("没有块标记的一段文字").count());
        // 围栏 info string 只取首个词；没有 info 时语言为空
        eq("java", MdParser.parse("```java  extra\nint x;\n```\n").language(0));
        eq(null, MdParser.parse("```\nx\n```\n").language(0));
    }

    private static String seed(LanguageId language) {
        if (language == LanguageId.MARKDOWN) {
            return "# 标题\n\n正文 **粗体** 与 `code`。\n\n```java\nint x = 1;\n```\n\n- 甲\n- 乙\n";
        }
        if (language == LanguageId.CPP) return "namespace qa {\n  auto text = R\"(a\nb)\";\n}\n";
        if (language == LanguageId.JSON) return "{\n  \"x\": [true, null, -1.5e2],\n  \"y\": \"value\"\n}\n";
        if (language == LanguageId.XML) return "<a href=\"x\ny\">\n<!-- hi\n -->\n</a>\n";
        return "public class A {\n    int x = 42; // 注释\n    String s = \"hi\";\n"
                + "    /* 块\n       注释 */\n}\n";
    }

    private static String fragment(Random random, LanguageId language) {
        String[] pieces = language == LanguageId.MARKDOWN
                ? new String[] {"a", "\n", "*", "`", "#", ">", "- ", "|", "[x](y)", "```", "中文", " "}
                : new String[] {"x", "\n", "/*", "*/", "\"", "'", "\\", "#", "@", "1", "_", " ", "中"};
        if (language == LanguageId.JSON) pieces = new String[] {"\"", "\\", "true", "null", "1e-2", ":", ",", "{", "]", "\n"};
        if (language == LanguageId.XML) pieces = new String[] {"<", ">", "</", "<!--", "-->", "&amp;", "=", "\"", "'", "\n"};
        return pieces[random.nextInt(pieces.length)];
    }

    private static String full(String text, LanguageId language) {
        SyntaxHighlighter fresh = new SyntaxHighlighter();
        fresh.setLanguage(language);
        fresh.load(text);
        return dump(fresh);
    }

    private static String dump(SyntaxHighlighter highlighter) {
        TokenSink out = new TokenSink();
        highlighter.paint(0, highlighter.lineCount() - 1, out);
        return dump(out);
    }

    private static String dump(TokenSink out) {
        StringBuilder builder = new StringBuilder(out.size() * 8);
        for (int i = 0; i < out.size(); i++) {
            builder.append(out.type(i)).append(':').append(out.start(i)).append('-').append(out.end(i)).append(';');
        }
        return builder.toString();
    }

    private static boolean has(TokenSink out, byte type, String text, String source) {
        for (int i = 0; i < out.size(); i++) {
            if (out.type(i) != type) continue;
            if (out.end(i) <= source.length() && source.substring(out.start(i), out.end(i)).equals(text)) return true;
        }
        return false;
    }

    private static int count(MdSpan[] spans, byte type) {
        int total = 0;
        for (MdSpan span : spans) if (span.type == type && !span.marker) total++;
        return total;
    }

    private static void eq(Object expected, Object actual) {
        checks++;
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected " + expected + " but was " + actual);
        }
    }

    private static void check(boolean condition) {
        checks++;
        if (!condition) throw new AssertionError("check failed");
    }

    private TextTest() { }
}
