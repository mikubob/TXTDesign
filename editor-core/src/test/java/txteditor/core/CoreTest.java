package txteditor.core;

import java.nio.charset.CharacterCodingException;
import java.util.Random;

public final class CoreTest {
    private static int checks;
    public static void main(String[] args) throws Exception {
        EditorModel m = new EditorModel();
        eq(1, m.getLineCount()); eq(0, m.getCodePointCount()); check(!m.undo() && !m.redo());
        rejects(() -> m.replace(-1, 0, "x")); rejects(() -> m.replace(1, 0, "x"));
        m.load("A😀中\r\n尾\r");
        eq("A😀中\n尾\n", m.getText()); eq(7, m.length()); eq(6, m.getCodePointCount()); eq(3, m.getLineCount());
        rejects(() -> m.replace(2, 3, "")); rejects(() -> m.setSelection(2, 2));
        rejects(() -> m.replace(0, 0, "\uD800")); rejects(() -> m.load("\uDC00"));
        eq("A😀中\n尾\n", m.getText());
        m.setSelection(1, 3); m.replace(1, 3, "新😀");
        check(m.isModified()); check(m.undo()); eq(1, m.getSelectionStart()); eq(3, m.getSelectionEnd());
        check(!m.isModified()); check(m.redo()); eq(4, m.getSelectionEnd());
        m.markSaved(); check(!m.isModified()); m.undo(); check(m.isModified()); m.redo(); check(!m.isModified());
        m.undo(); m.replace(0, 1, "B"); check(!m.canRedo());
        m.load("A"); m.replace(0, 1, "B"); String snapshot = m.getText();
        m.replace(0, 1, "C"); m.markSaved(snapshot); check(m.isModified()); m.undo(); check(!m.isModified());
        m.load("");
        for (int i = 0; i < 105; i++) m.replace(m.length(), m.length(), "x");
        int count = 0; while (m.undo()) count++;
        eq(100, count); eq("xxxxx", m.getText());
        while (m.redo()) { }
        eq(105, m.length());
        m.undo(); m.replace(0, 1, "x"); check(m.canRedo()); // no-op preserves redo
        m.load("aaaaab😀aaaaab"); eq(1, m.findNext("aaaab", 0)); eq(8, m.findNext("aaaaab", 6));
        eq(0, m.findNext("aaaaab", m.length())); eq(6, m.findNext("😀", 0));
        eq(-1, m.findNext("不存在", 0)); rejects(() -> m.findNext("", 0));
        eq("中文😀\nX\n", TextCodec.decodeUtf8(new byte[] {(byte)0xef,(byte)0xbb,(byte)0xbf,
                (byte)0xe4,(byte)0xb8,(byte)0xad,(byte)0xe6,(byte)0x96,(byte)0x87,
                (byte)0xf0,(byte)0x9f,(byte)0x98,(byte)0x80,13,10,88,13}));
        eq("中文😀\n", TextCodec.decodeUtf8(TextCodec.encodeUtf8("中文😀\r\n")));
        try { TextCodec.decodeUtf8(new byte[] {(byte)0xc3, 0x28}); throw new AssertionError("bad UTF-8 accepted"); }
        catch (CharacterCodingException expected) { checks++; }
        textKeys();
        codec();
        gapBuffer();
        counts();
        randomEdits(); randomKmp(); transactions(); navigation();
        System.out.println("CoreTest PASS: " + checks + " checks");
    }

    private static void textKeys() {
        check(TextKeys.of(TextKeys.SAVE_FAILED).startsWith("保存失败"));
        check(TextKeys.of(TextKeys.NOT_UTF8).contains("UTF-8"));
        eq("未找到：中文", TextKeys.of(TextKeys.NOT_FOUND, "中文"));
        check(TextKeys.of(TextKeys.EXTERNALLY_MODIFIED, "a.txt").contains("a.txt"));
        eq("文件超过 16 MiB 上限，仅显示开头部分，已按只读方式打开。", TextKeys.of(TextKeys.TOO_LARGE_PARTIAL, "16 MiB"));
        eq("文件超过 16 MiB 上限，未打开；当前内容保留。", TextKeys.of(TextKeys.TOO_LARGE_REFUSED, "16 MiB"));
        eq("未知键", TextKeys.of("未知键"));
        SessionSnapshot snapshot = new SessionSnapshot("正文", "正文", "a.txt", 1, 2, 30, "查", "换", true);
        eq("正文", snapshot.text); eq("正文", snapshot.savedText); eq("a.txt", snapshot.fileName);
        eq(2, snapshot.selectionEnd); eq(30, snapshot.scroll); eq("换", snapshot.replacement); check(snapshot.searchOpen);
    }

    private static void transactions() throws Exception {
        EditorModel m = new EditorModel();
        m.load("第一行\n第二行");
        m.setSelection(3, 3);
        m.beginTransaction();
        for (int i = 0; i < 5; i++) m.replace(3 + i, 3 + i, "字");
        eq("第一行字字字字字\n第二行", m.getText());
        check(m.canUndo());
        m.endTransaction();
        check(m.undo()); eq("第一行\n第二行", m.getText());
        eq(3, m.getSelectionStart()); eq(3, m.getSelectionEnd());
        check(!m.canUndo());
        check(m.redo()); eq("第一行字字字字字\n第二行", m.getText()); eq(8, m.getSelectionEnd());

        m.load("ab");
        m.beginTransaction();
        m.replace(1, 1, "x"); m.replace(2, 2, "\n"); m.replace(3, 3, "y");
        m.endTransaction();
        int steps = 0; while (m.undo()) steps++;
        eq(3, steps); eq("ab", m.getText());

        m.load("a");
        m.beginTransaction();
        m.replace(1, 1, "b");
        Thread.sleep(EditorModel.MERGE_WINDOW_MILLIS + 40);
        m.replace(2, 2, "c");
        m.endTransaction();
        steps = 0; while (m.undo()) steps++;
        eq(2, steps); eq("a", m.getText());

        m.load("");
        m.beginTransaction();
        m.replace(0, 0, "临时");
        check(m.canUndo());
        m.replace(0, 2, "");
        m.endTransaction();
        check(!m.canUndo()); check(!m.isModified());

        m.load("q");
        m.beginTransaction();
        m.replace(1, 1, "w");
        check(m.canUndo()); check(m.undo()); eq("q", m.getText());
        m.endTransaction();
        m.beginTransaction();
        try { m.beginTransaction(); throw new AssertionError("嵌套事务被接受"); }
        catch (IllegalStateException expected) { checks++; }
        m.endTransaction(); m.endTransaction();
    }

    private static void randomEdits() {
        Random random = new Random(20261028L);
        GapBuffer gap = new GapBuffer();
        StringBuilder reference = new StringBuilder();
        EditorModel model = new EditorModel();
        String[] samples = {"", "a", "中文", "😀", "\n", "跨\n行😀", repeat("扩", 180)};
        for (int i = 0; i < 12000; i++) {
            int a = random.nextInt(reference.length() + 1), b = random.nextInt(reference.length() + 1);
            int start = Math.min(a, b), end = Math.max(a, b);
            while (start > 0 && !model.isBoundary(start)) start--;
            while (end < model.length() && !model.isBoundary(end)) end++;
            String inserted = samples[random.nextInt(samples.length)];
            String before = reference.toString();
            model.setSelection(start, end);
            gap.replace(start, end, inserted); reference.replace(start, end, inserted); model.replace(start, end, inserted);
            gap.checkInvariant();
            eq(reference.toString(), gap.toString()); eq(reference.toString(), model.getText()); eq(reference.length(), gap.length());
            if (!before.equals(reference.toString()) && i % 11 == 0) {
                check(model.undo()); eq(before, model.getText()); eq(start, model.getSelectionStart()); eq(end, model.getSelectionEnd());
                check(model.redo()); eq(reference.toString(), model.getText());
            }
        }
    }

    /** 换行统一与代理项校验合进一遍扫描后，干净文本必须原引用返回。 */
    private static void codec() {
        String clean = new StringBuilder("中文😀\n尾").toString();
        check(TextCodec.normalize(clean) == clean);
        eq("x😀\n", TextCodec.normalize("x😀\r\n"));
        eq("😀\n", TextCodec.normalize("😀\r"));
        eq("a\nb\n", TextCodec.normalize("a\r\nb\r"));
        rejects(() -> TextCodec.normalize("a\r\uD800"));
        rejects(() -> TextCodec.normalize("a\uDC00"));
        rejects(() -> TextCodec.normalize("ab\uD83D"));
        eq(8, TextCodec.utf8Length("中😀a", 0, 4, Integer.MAX_VALUE));
        eq(7, TextCodec.utf8Length("中😀a", 0, 4, 6));
    }

    /** 按间隙分段拷贝的三条路径与扩容后都必须等于逻辑视图。 */
    private static void gapBuffer() {
        GapBuffer gap = new GapBuffer();
        gap.replace(0, 0, "0123456789");
        gap.replace(3, 3, "abc");
        eq("012abc3456789", gap.toString());
        eq("012abc", gap.subSequence(0, 6));
        eq("3456789", gap.subSequence(6, 13));
        eq("abc345", gap.subSequence(3, 9));
        eq("", gap.subSequence(6, 6));
        gap.replace(6, 6, repeat("扩", 100));
        gap.checkInvariant();
        eq(113, gap.length());
        eq("012abc" + repeat("扩", 100) + "3456789", gap.toString());
        eq("3456789", gap.subSequence(106, 113));
        eq("", gap.subSequence(113, 113));
    }

    /** 代理项对增量计数与保存点引用缓存。 */
    private static void counts() {
        EditorModel m = new EditorModel();
        m.load("😀😀😀");
        eq(3, m.getCodePointCount());
        m.replace(2, 4, "");
        eq(2, m.getCodePointCount());
        m.replace(2, 2, "😁");
        eq(3, m.getCodePointCount());
        eq(6, m.length());
        check(m.undo()); check(m.undo());
        eq(3, m.getCodePointCount());
        m.load("aaa");
        m.markSaved(); check(!m.isModified());
        m.replace(0, 1, "b"); check(m.isModified());
        m.undo(); check(!m.isModified());
        // 保存旧快照时保存点不在栈上，只能比文本；撤销回到那份快照即视为干净
        m.replace(0, 1, "c"); String snapshot = m.getText();
        m.replace(0, 1, "d"); m.markSaved(snapshot);
        check(m.isModified()); m.undo(); check(!m.isModified());
    }

    private static void editorCommands() {
        EditorModel model = new EditorModel();
        model.load("a\n  b\nc");
        model.setSelection(0, 6);
        model.apply(EditorModel.Command.INDENT);
        eq("    a\n      b\nc", model.getText());
        model.apply(EditorModel.Command.OUTDENT);
        eq("a\n  b\nc", model.getText());
        check(model.undo()); check(model.undo()); check(!model.canUndo());
        eq(6, model.getSelectionEnd());
        model.setSelection(6, 6);
        model.apply(EditorModel.Command.DUPLICATE);
        eq("a\n  b\nc\nc", model.getText());
        eq(4, model.getLineCount());
        check(model.undo());
        model.apply(EditorModel.Command.TASK);
        eq("a\n  b\n- [ ] c", model.getText());
        model.load("");
        model.apply(EditorModel.Command.FENCE);
        eq(8, model.length());
        eq(4, model.getSelectionEnd());
        check(model.undo()); check(model.redo());
        eq(4, model.getSelectionEnd());
        model.load("a ``` b");
        model.setSelection(2, 5);
        model.apply(EditorModel.Command.FENCE);
        eq("````\na ``` b\n````", model.getText());
        eq(7, model.getSelectionStart()); eq(10, model.getSelectionEnd());
        check(model.undo()); eq("a ``` b", model.getText());

        model.load("\t  a\n    b\n\tc");
        model.setSelection(1, 11);
        model.apply(EditorModel.Command.OUTDENT);
        eq("  a\nb\n\tc", model.getText());
        eq(0, model.getSelectionStart()); eq(6, model.getSelectionEnd());
        check(model.undo()); eq("\t  a\n    b\n\tc", model.getText());
        model.load(new String(Character.toChars(0x1f600)));
        eq(0, model.clampOffset(1));
        eq(2, model.clampOffset(100));
    }

    private static void navigation() {
        editorCommands();
        replaceAllBoundaries();
        EditorModel model = new EditorModel();
        model.load("aaa\n😀\n");
        eq(2, model.countMatches("aa"));
        model.load("aaa 😀 AAA aa");
        model.setSelection(4, 6);
        eq(2, model.replaceAll("aa", ""));
        eq("a 😀 AAA ", model.getText());
        eq(true, model.undo());
        eq("aaa 😀 AAA aa", model.getText());
        eq(4, model.getSelectionStart());
        eq(6, model.getSelectionEnd());
        eq(0, model.replaceAll("missing", ""));
        eq(1, model.replaceAll("😀", "😀"));
        eq(true, model.redo());
        // 只重建首末匹配之间的一段：重叠、替换词含查找词、整篇都要对齐
        model.load("aaaa");
        eq(2, model.replaceAll("aa", "b"));
        eq("bb", model.getText());
        check(model.undo());
        eq("aaaa", model.getText());
        model.load("aaa");
        eq(1, model.replaceAll("aa", "b"));
        eq("ba", model.getText());
        model.load("x a y");
        eq(1, model.replaceAll("a", "aa"));
        eq("x aa y", model.getText());
        eq(6, model.getSelectionStart());
        model.load("abab");
        eq(2, model.replaceAll("ab", "ab"));
        eq("abab", model.getText());
        check(!model.isModified());
        model.load("aaa\n" + Character.toString((char) 0xd83d) + Character.toString((char) 0xde00) + "\n");
        eq(1, model.findPrevious("aa", 0));
        eq(0, model.findPrevious("aa", 2));
        eq(-1, model.findPrevious("不存在", 3));
        eq(0, model.getSelectionStart());
        eq(4, model.lineStart(2));
        eq(7, model.lineStart(3));
        eq(-1, model.lineStart(4));
        check(!model.canUndo());
        check(!TextCodec.exceedsUtf8Limit("中😀", 7));
        check(TextCodec.exceedsUtf8Limit("中😀", 6));
    }

    private static void replaceAllBoundaries() {
        EditorModel model = new EditorModel();
        model.load("aa");
        model.beginTransaction();
        try {
            model.replace(0, 0, "x");
            eq(2, model.replaceAll("a", "b"));
        } finally { model.endTransaction(); }
        eq("xbb", model.getText());
        check(model.undo()); eq("xaa", model.getText());
        check(model.undo()); eq("aa", model.getText());
        check(!model.isModified());

        // 结果的 UTF-16 长度可接受，UTF-8 的体积仍可能超限。
        char[] chars = new char[TextCodec.FILE_LIMIT_BYTES / 3 + 1];
        java.util.Arrays.fill(chars, 'a');
        String original = new String(chars);
        model.load(original);
        model.setSelection(1, 2);
        try {
            model.replaceAll("a", "中");
            throw new AssertionError("超限的全部替换应拒绝");
        } catch (IllegalArgumentException expected) {
            eq(TextKeys.REPLACE_TOO_LARGE, expected.getMessage());
        }
        eq(original, model.getText());
        eq(1, model.getSelectionStart()); eq(2, model.getSelectionEnd());
        check(!model.canUndo()); check(!model.isModified());
    }

    private static void randomKmp() {
        Random r = new Random(17);
        for (int i = 0; i < 6000; i++) {
            StringBuilder s = new StringBuilder(), p = new StringBuilder();
            for (int j = r.nextInt(180); j > 0; j--) s.append("aaab中".charAt(r.nextInt(5)));
            for (int j = 1 + r.nextInt(12); j > 0; j--) p.append("aaab中".charAt(r.nextInt(5)));
            GapBuffer gap = new GapBuffer(); gap.replace(0, 0, s.toString());
            int from = r.nextInt(s.length() + 1);
            eq(s.indexOf(p.toString(), from), Kmp.indexOf(gap, p.toString(), from));
        }
    }

    static String repeat(String text, int count) { StringBuilder s = new StringBuilder(); while (count-- > 0) s.append(text); return s.toString(); }
    static void check(boolean condition) { checks++; if (!condition) throw new AssertionError("check " + checks); }
    static void eq(Object expected, Object actual) { checks++; if (!expected.equals(actual)) throw new AssertionError(expected + " != " + actual); }
    static void rejects(Runnable action) {
        try { action.run(); throw new AssertionError("invalid input accepted"); }
        catch (IllegalArgumentException | IndexOutOfBoundsException expected) { checks++; }
    }
}
