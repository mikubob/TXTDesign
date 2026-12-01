package txteditor.windows;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.event.ActionEvent;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.util.UIScale;
import javax.swing.text.DefaultEditorKit;
import java.nio.file.*;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

/** Runs against a real visible Swing window; does not require third-party UI tools. */
public final class GuiTest {
    private static EditorWindow window;
    private static int checks;
    public static void main(String[] args) throws Exception {
        if (GraphicsEnvironment.isHeadless()) throw new IllegalStateException("GUI test requires an interactive Windows desktop");
        Path directory = Files.createTempDirectory("txteditor-gui-");
        try {
            // 会话与偏好落到临时目录，避免覆盖真实用户数据；主题固定为浅色保证断言确定。
            Path data = directory.resolve("data");
            Files.createDirectories(data);
            System.setProperty("txteditor.data", data.toString());
            java.util.Properties prefs = new java.util.Properties();
            prefs.setProperty("theme", "light");
            prefs.setProperty("recent.0", directory.resolve("已删除.txt").toString());
            EditorStore.savePrefs(prefs);
            window = edt(() -> { EditorWindow.installSavedTheme(); EditorWindow frame = new EditorWindow(); frame.setVisible(true); return frame; });
            Robot robot = new Robot(); robot.setAutoDelay(50);
            modernInteractions();
            docking();
            edt(() -> { window.area.requestFocusInWindow(); window.area.replaceSelection("中文😀\n第二行\n中文"); return null; });
            waitFor(() -> edt(() -> window.model.getText().equals(SyntaxPainter.text(window.area))));
            edt(() -> {
                eq("中文😀\n第二行\n中文", window.model.getText()); check(window.getTitle().startsWith("*"));
                window.query.setText("中文"); window.model.setSelection(0, 0); window.binding.syncSelection(); window.find();
                eq(0, window.area.getSelectionStart()); eq(2, window.area.getSelectionEnd());
                menu("查找", "上一处").doClick(); eq(9, window.area.getSelectionStart());
                menu("查找", "上一处").doClick(); eq(0, window.area.getSelectionStart());
                window.replacement.setText("替换");
                menu("查找", "全部替换").doClick(); eq("替换" + new String(Character.toChars(0x1f600)) + "\n第二行\n替换", window.model.getText());
                menu("编辑", "撤销").doClick();
                window.replaceCurrent(); eq("替换😀\n第二行\n中文", window.model.getText());
                menu("编辑", "撤销").doClick(); eq("中文😀\n第二行\n中文", SyntaxPainter.text(window.area));
                menu("编辑", "重做").doClick(); eq("替换😀\n第二行\n中文", SyntaxPainter.text(window.area));
                window.area.select(0, 2); window.area.copy(); window.area.setCaretPosition(SyntaxPainter.text(window.area).length()); window.area.paste();
                eq("替换😀\n第二行\n中文替换", window.model.getText());
                window.area.select(0, 2); menu("编辑", "剪切").doClick(); eq("😀\n第二行\n中文替换", window.model.getText());
                menu("编辑", "撤销").doClick(); eq("替换😀\n第二行\n中文替换", window.model.getText());
                menu("编辑", "全选").doClick(); eq(window.model.length(), window.area.getSelectionEnd());
                return null;
            });
            // Exercise Swing's real Backspace action; OS keyboard/IME still needs manual acceptance.
            edt(() -> { window.toFront(); window.requestFocus(); window.area.requestFocusInWindow(); window.area.setCaretPosition(4); return null; });
            waitFor(() -> edt(() -> window.area.isFocusOwner()));
            edt(() -> { window.area.getActionMap().get(DefaultEditorKit.deletePrevCharAction)
                    .actionPerformed(new ActionEvent(window.area, ActionEvent.ACTION_PERFORMED, "test")); return null; });
            robot.waitForIdle();
            edt(() -> { eq("替换\n第二行\n中文替换", window.model.getText()); menu("编辑", "撤销").doClick(); return null; });
            Path saved = directory.resolve("中文测试.txt");
            System.out.println("GuiTest: editing, clipboard, surrogate deletion checked; saving");
            invokeMenu("文件", "另存为…");
            choose(saved);
            waitFor(() -> Files.exists(saved) && edt(() -> !window.model.isModified() && window.area.isEditable()));
            eq("替换😀\n第二行\n中文替换", SafeFiles.read(saved));
            check(((JMenu) menu("文件", "最近文件")).getItem(0).isEnabled());
            edt(() -> {
                JButton recent = button(window, "最近文件");
                eq("最近文件", recent.getAccessibleContext().getAccessibleName());
                recent.doClick();
                JPopupMenu popup = (JPopupMenu) MenuSelectionManager.defaultManager().getSelectedPath()[0];
                eq(saved.getFileName().toString(), ((JMenuItem) popup.getComponent(0)).getText());
                popup.setVisible(false);
                return null;
            });
            System.out.println("GuiTest: saved UTF-8; checking leave protection");
            edt(() -> { insert(window, "未保存"); return null; });
            invokeMenu("文件", "新建", "纯文本（.txt）"); clickDialog("取消");
            edt(() -> { check(SyntaxPainter.text(window.area).endsWith("未保存")); check(window.model.isModified()); return null; });
            invokeMenu("文件", "新建", "纯文本（.txt）"); clickDialog("保存");
            waitFor(() -> edt(() -> window.model.getText().isEmpty() && !window.model.isModified() && window.area.isEditable()));
            check(SafeFiles.read(saved).endsWith("未保存"));
            invokeMenu("文件", "新建", "Markdown（.md）");
            waitFor(() -> edt(() -> window.language == txteditor.core.text.LanguageId.MARKDOWN
                    && window.getTitle().startsWith("未命名.md") && window.model.getText().isEmpty()));
            System.out.println("GuiTest: cancel/save leave checked; reopening");
            invokeMenu("文件", "打开…"); choose(saved);
            waitFor(() -> edt(() -> window.model.getText().endsWith("未保存") && window.area.isEditable()));
            edt(() -> { eq(window.model.length(), window.area.getCaretPosition()); return null; });
            Path invalid = directory.resolve("bad.txt"); Files.write(invalid, new byte[] {(byte) 0xff});
            String before = edt(() -> window.model.getText());
            invokeMenu("文件", "打开…"); choose(invalid); clickAnyError();
            edt(() -> { eq(before, window.model.getText()); check(!window.model.isModified()); return null; });
            oversizedSave(saved);
            saveFailure(directory);
            invokeMenu("文件", "打开…"); choose(Paths.get("sample.txt").toAbsolutePath());
            waitFor(() -> edt(() -> window.getTitle().startsWith("sample.txt") && window.area.isEditable()));
            robot.waitForIdle();
            previews(robot);
            sourceHighlighting(directory, robot);
            markdownPreview(directory, robot);
            editorStyles();
            readOnlyLargeFile(directory);
            sessionRestore();
            System.out.println("GuiTest PASS: " + checks + " checks; scale=" + UIScale.getUserScaleFactor() + "; previews=build/preview-*.png");
        } finally {
            edt(() -> { for (Window frame : Window.getWindows()) frame.dispose(); return null; });
            Path data = directory.resolve("data");
            if (Files.exists(data)) {
                try (DirectoryStream<Path> files = Files.newDirectoryStream(data)) { for (Path path : files) Files.deleteIfExists(path); }
                Files.delete(data);
            }
            try (DirectoryStream<Path> files = Files.newDirectoryStream(directory)) { for (Path path : files) Files.deleteIfExists(path); }
            Files.delete(directory);
        }
    }

    private static void oversizedSave(Path saved) throws Exception {
        String original = SafeFiles.read(saved);
        char[] chars = new char[txteditor.core.TextCodec.FILE_LIMIT_BYTES / 3 + 1];
        java.util.Arrays.fill(chars, '中');
        String oversized = new String(chars);
        // 保存动作读取模型快照，跳过大段落的 Swing 布局，避免把布局耗时算入文件校验。
        edt(() -> { window.model.replace(0, window.model.length(), oversized); return null; });
        invokeMenu("文件", "保存");
        waitFor(() -> edt(() -> findShowing(JOptionPane.class) != null));
        edt(() -> {
            eq(txteditor.core.TextKeys.TOO_LARGE_TO_SAVE, findShowing(JOptionPane.class).getMessage());
            return null;
        });
        clickAnyError();
        eq(original, SafeFiles.read(saved));
        edt(() -> {
            check(window.model.isModified());
            eq(oversized, window.model.getText());
            check(window.model.undo());
            window.binding.refresh();
            return null;
        });
    }

    private static void saveFailure(Path directory) throws Exception {
        Path folder = Files.createDirectory(directory.resolve("missing-after-open"));
        Path original = folder.resolve("original.txt");
        SafeFiles.write(original, "original");
        invokeMenu("文件", "打开…"); choose(original);
        waitFor(() -> edt(() -> window.area.isEditable() && window.model.getText().equals("original")));
        Files.delete(original); Files.delete(folder);
        edt(() -> { window.area.setCaretPosition(0); window.area.replaceSelection("edit "); return null; });
        invokeMenu("文件", "保存"); clickDialog("另存为");
        Path recovered = directory.resolve("recovered.txt");
        choose(recovered);
        waitFor(() -> Files.exists(recovered) && edt(() -> !window.model.isModified()));
        eq("edit original", SafeFiles.read(recovered));

        // 保存失败后选「另存为」成功，原本挂起的新建动作必须继续执行，不能被吞掉
        Path broken = Files.createDirectory(directory.resolve("missing-before-new"));
        Path gone = broken.resolve("gone.txt");
        SafeFiles.write(gone, "旧文");
        invokeMenu("文件", "打开…"); choose(gone);
        waitFor(() -> edt(() -> window.area.isEditable() && window.model.getText().equals("旧文")));
        Files.delete(gone); Files.delete(broken);
        edt(() -> { window.area.setCaretPosition(0); window.area.replaceSelection("改动 "); return null; });
        invokeMenu("文件", "新建", "纯文本（.txt）"); clickDialog("保存");
        clickDialog("另存为");
        Path resumed = directory.resolve("resumed.txt");
        choose(resumed);
        waitFor(() -> edt(() -> window.model.getText().isEmpty() && !window.model.isModified()));
        eq("改动 旧文", SafeFiles.read(resumed));
    }

    private static void modernInteractions() throws Exception {
        edt(() -> {
            check(UIManager.getLookAndFeel() instanceof FlatLaf);
            check(window.area.getFont().canDisplay(0x4e2d)); check(window.area.getFont().canDisplay(0x1f600));
            check(!window.searchPanel.isVisible());
            check(!menu("编辑", "撤销").isEnabled()); check(!menu("编辑", "重做").isEnabled());
            check(!menu("编辑", txteditor.core.TextKeys.INSERT_TASK).isEnabled());
            check(!menu("视图", txteditor.core.TextKeys.OUTLINE).isEnabled());
            check(!menu("视图", txteditor.core.TextKeys.TOGGLE_FOLD).isEnabled());
            JMenu recent = (JMenu) menu("文件", "最近文件");
            check(recent.getItemCount() == 1); check(!recent.getItem(0).isEnabled()); // 缺失文件置灰
            check(((JMenu) menu("文件", "新建")).getItemCount() == txteditor.core.text.LanguageId.values().length);
            check(window.area.getInputMap().get(KeyStroke.getKeyStroke("control H")).equals("替换…"));
            key("control F"); check(window.searchPanel.isVisible());
            check(!menu("查找", "下一处").isEnabled());
            return null;
        });
        waitFor(() -> edt(() -> window.query.isFocusOwner()));
        edt(() -> { key("control H"); return null; });
        waitFor(() -> edt(() -> window.replacement.isFocusOwner()));
        edt(() -> {
            window.query.setText("中文"); window.replacement.setText("汉字");
            check(menu("查找", "下一处").isEnabled());
            window.validate();
            Rectangle expanded = window.area.getVisibleRect();
            eq("查找面板已展开", window.searchPanel.getAccessibleContext().getAccessibleDescription());
            button(window, "关闭查找").doClick(); window.validate();
            check(!window.searchPanel.isVisible()); check(window.area.getVisibleRect().width > expanded.width
                    || window.area.getVisibleRect().height > expanded.height);
            eq("查找面板已收起", window.searchPanel.getAccessibleContext().getAccessibleDescription());
            eq("中文", window.query.getText()); eq("汉字", window.replacement.getText()); return null;
        });
        waitFor(() -> edt(() -> window.area.isFocusOwner()));
        edt(() -> {
            float font = window.area.getFont().getSize2D(); key("control EQUALS");
            check(window.area.getFont().getSize2D() > font); key("control 0");
            eq(font, window.area.getFont().getSize2D());
            key("control ADD");
            check(window.area.getFont().getSize2D() > font);
            key("control SUBTRACT");
            eq(font, window.area.getFont().getSize2D());
            key("control ADD"); key("control NUMPAD0");
            eq(font, window.area.getFont().getSize2D());
            float scale = UIScale.getUserScaleFactor();
            JScrollPane scroll = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, window.area);
            java.awt.event.MouseWheelEvent wheel = new java.awt.event.MouseWheelEvent(scroll,
                    java.awt.event.MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), java.awt.event.InputEvent.CTRL_DOWN_MASK,
                    10, 10, 0, false, java.awt.event.MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, -1);
            int scrollValue = scroll.getVerticalScrollBar().getValue(); scroll.dispatchEvent(wheel);
            check(wheel.isConsumed()); check(window.area.getFont().getSize2D() > font);
            eq(scrollValue, scroll.getVerticalScrollBar().getValue()); key("control 0");
            for (int i = 0; i < 12; i++) menu("视图", "放大").doClick();
            check(!menu("视图", "放大").isEnabled()); key("control 0");
            for (int i = 0; i < 5; i++) menu("视图", "缩小").doClick();
            check(!menu("视图", "缩小").isEnabled()); key("control 0");
            eq("", window.model.getText()); check(!window.model.canUndo()); check(!window.model.isModified());
            window.area.replaceSelection("主题切换保留中文😀与选区"); window.area.select(0, 4);
            String text = window.model.getText(); int start = window.area.getSelectionStart(), end = window.area.getSelectionEnd();
            menu("视图", "深色").doClick();
            check(FlatLaf.isLafDark()); eq(text, SyntaxPainter.text(window.area));
            eq(start, window.area.getSelectionStart()); eq(end, window.area.getSelectionEnd()); check(window.model.canUndo());
            check(menu("视图", "深色").isSelected());
            checkContrast(); menu("视图", "浅色").doClick(); check(!FlatLaf.isLafDark()); checkContrast();
            eq(scale, UIScale.getUserScaleFactor());
            menu("编辑", "撤销").doClick(); eq("", SyntaxPainter.text(window.area));
            window.model.load(""); window.binding.refresh(); return null;
        });
        System.out.println("GuiTest: theme, zoom, search visibility/focus, shortcuts and shared actions checked");
    }

    /** W5：宽度充足时查找栏停靠右侧且不超过 320，窄窗口回顶部条。 */
    private static void docking() throws Exception {
        edt(() -> { window.setSize(UIScale.scale(new Dimension(1080, 780))); menu("查找", "查找…").doClick(); return null; });
        edt(() -> {
            window.validate();
            check(window.searchPanel.getParent() == window.searchDock);
            check(window.searchPanel.getWidth() <= UIScale.scale(320));
            check(window.area.getVisibleRect().height >= UIScale.scale(100));
            return null;
        });
        edt(() -> { window.setSize(window.getMinimumSize()); return null; });
        edt(() -> {
            window.validate();
            check(window.searchPanel.getParent() == window.documentTop);
            return null;
        });
        edt(() -> { window.setSize(UIScale.scale(new Dimension(1080, 780))); key("ESCAPE"); return null; });
        edt(() -> { window.validate(); return null; });
        System.out.println("GuiTest: docked search bar checked");
    }

    /** W1：编辑后防抖落盘，模拟进程被杀后新窗口恢复文本、光标与提示只出现一次。 */
    private static void sessionRestore() throws Exception {
        edt(() -> { window.area.requestFocusInWindow(); window.area.setCaretPosition(0); window.area.selectAll();
            window.area.replaceSelection("会话恢复😀\n第二行"); return null; });
        waitFor(() -> edt(() -> window.model.getText().startsWith("会话恢复😀\n第二行")));
        edt(() -> { key("control E"); return null; }); // 预览状态一起写进 v2 会话
        waitFor(() -> edt(() -> window.previewMode));
        Thread.sleep(1200);
        Path session = EditorStore.directory().resolve("session.dat");
        check(Files.exists(session));
        check(SafeFiles.read(session).contains("会话恢复😀\n第二行"));
        check(SafeFiles.read(session).startsWith("txteditor-session 2"));
        String expected = edt(() -> window.model.getText());
        int caret = edt(() -> window.model.getSelectionEnd());
        edt(() -> { window.setVisible(false); return null; });
        EditorWindow second = edt(() -> { EditorWindow frame = new EditorWindow(); frame.setVisible(true); return frame; });
        waitFor(() -> edt(() -> second.previewMode));
        edt(() -> {
            eq(expected, SyntaxPainter.text(second.area)); eq(caret, second.model.getSelectionEnd());
            check(second.status.getText().startsWith("已恢复上次会话"));
            check(second.previewMode); check(second.area.isShowing() && second.preview.pane().isShowing()); // v2 会话恢复了分屏预览
            return null;
        });
        EditorWindow first = window;
        window = second; // 复用菜单 / 选择器助手
        Path resaved = EditorStore.directory().getParent().resolve("恢复后保存.txt");
        invokeMenu("文件", "另存为…"); choose(resaved);
        waitFor(() -> Files.exists(resaved) && edt(() -> !window.model.isModified() && window.area.isEditable()));
        eq(expected, SafeFiles.read(resaved));
        window = first;
        edt(() -> {
            insert(second, "继续");
            check(!second.status.getText().startsWith("已恢复上次会话")); // 提示只出现一次
            return null;
        });
        edt(() -> { second.dispose(); window.setVisible(true); return null; });
        System.out.println("GuiTest: session draft and crash restore checked");
    }

    /** 3.0：打开 .java 后可视行被上色（关键字有前景色、注释斜体），语言写进状态栏。 */
    private static void sourceHighlighting(Path directory, Robot robot) throws Exception {
        Path java = directory.resolve("示例.java");
        String source = "public class 示例 {\n    // 中文注释\n    private int value = 42;\n}\n";
        Files.write(java, source.getBytes("UTF-8"));
        invokeMenu("文件", "打开…"); choose(java);
        waitFor(() -> edt(() -> window.getTitle().startsWith("示例.java") && window.area.isEditable()));
        waitFor(() -> edt(() -> attrs(window, 0).isDefined(javax.swing.text.StyleConstants.Foreground))); // 上色在 invokeLater 里
        edt(() -> {
            eq(txteditor.core.text.LanguageId.JAVA, window.language);
            check(window.status.getText().contains("Java"));
            check(attrs(window, 0).isDefined(javax.swing.text.StyleConstants.Foreground));       // public
            check(attrs(window, source.indexOf("class")).isDefined(javax.swing.text.StyleConstants.Foreground));
            check(!attrs(window, 6).isDefined(javax.swing.text.StyleConstants.Foreground));      // 空白不上色
            int comment = source.indexOf("//");
            check(attrs(window, comment).isDefined(javax.swing.text.StyleConstants.Foreground));
            check(javax.swing.text.StyleConstants.isItalic(attrs(window, comment)));
            check(!menu("视图", "预览 Markdown").isEnabled());
            menu("视图", "显示行号").doClick();
            JScrollPane scroll = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, window.area);
            check(scroll.getRowHeader().getView() != null);
            window.area.setCaretPosition(source.indexOf('{') + 1);
            return null;
        });
        waitFor(() -> edt(() -> window.area.getHighlighter().getHighlights().length == 2));
        edt(() -> {
            eq(source.indexOf('{'), window.area.getHighlighter().getHighlights()[0].getStartOffset());
            eq(source.lastIndexOf('}'), window.area.getHighlighter().getHighlights()[1].getStartOffset());
            check(!window.model.canUndo());
            menu("视图", "显示行号").doClick();
            return null;
        });
        edt(() -> {
            window.area.setCaretPosition(source.indexOf("int"));
            Rectangle before = window.area.modelToView(source.lastIndexOf('}'));
            menu("视图", "折叠或展开代码块").doClick();
            window.validate();
            Rectangle folded = window.area.modelToView(source.lastIndexOf('}'));
            check(folded.y < before.y);
            eq(source, window.model.getText());
            check(!window.model.canUndo());
            menu("视图", "折叠或展开代码块").doClick();
            window.validate();
            eq(before.y, window.area.modelToView(source.lastIndexOf('}')).y);
            return null;
        });
        robot.waitForIdle();
        render("preview-java.png");
        edt(() -> { menu("视图", "深色").doClick(); window.validate(); return null; });
        waitFor(() -> edt(() -> attrs(window, 0).isDefined(javax.swing.text.StyleConstants.Foreground)));
        robot.waitForIdle();
        render("preview-java-dark.png");
        edt(() -> { menu("视图", "浅色").doClick(); return null; });
        System.out.println("GuiTest: java syntax colours and language label checked");
    }

    private static javax.swing.text.AttributeSet attrs(EditorWindow target, int offset) {
        return target.area.getStyledDocument().getCharacterElement(offset).getAttributes();
    }

    /** 3.0：Markdown 识别、Ctrl+E 预览、预览下缩放/主题、手动改语言。 */
    private static void markdownPreview(Path directory, Robot robot) throws Exception {
        Path md = directory.resolve("说明.md");
        String source = "# 标题\n\n段落 **粗体** 与 `代码` 与 [链接](https://example.com)。\n\n"
                + "- 项目一\n- 项目二\n\n> 引用一行\n\n```java\nclass A { int value = 1; }\n```\n\n"
                + "| 列 | 值 |\n| --- | --- |\n| a | 1 |\n\n---\n";
        StringBuilder longDocument = new StringBuilder(source);
        for (int i = 0; i < 80; i++) longDocument.append("\n## 节 ").append(i).append("\n\n段落\n");
        Files.write(md, longDocument.toString().getBytes("UTF-8"));
        invokeMenu("文件", "打开…"); choose(md);
        waitFor(() -> edt(() -> window.getTitle().startsWith("说明.md") && window.area.isEditable()));
        edt(() -> {
            eq(txteditor.core.text.LanguageId.MARKDOWN, window.language);
            check(window.status.getText().contains("Markdown"));
            check(menu("视图", "预览 Markdown").isEnabled());
            window.area.setCaretPosition(0); window.area.select(2, 4);
            return null;
        });
        waitFor(() -> edt(() -> window.model.getSelectionStart() == 2 && window.model.getSelectionEnd() == 4));
        String text = edt(() -> window.model.getText());
        edt(() -> { key("control E"); return null; });
        waitFor(() -> edt(() -> window.previewMode));
        edt(() -> {
            check(window.preview.pane().isShowing());
            check(window.preview.pane().getStyledDocument().getLength() > 0);
            eq("Markdown 预览区", window.preview.pane().getAccessibleContext().getAccessibleName());
            eq(text, window.model.getText());
            eq(2, window.model.getSelectionStart()); // 预览不动模型、不丢选区
            check(SyntaxPainter.text(window.area).startsWith("# 标题"));
            return null;
        });
        edt(() -> {
            key("control H"); window.query.setText("标题"); window.replacement.setText("新标题");
            window.validate(); checkLayout(window.getContentPane());
            eq(window.documentTop, window.searchPanel.getParent());
            eq("新标题", window.replacement.getText());
            return null;
        });
        render("preview-markdown-search" + scaleSuffix() + ".png");
        edt(() -> { key("ESCAPE"); window.setSize(window.getMinimumSize()); return null; });
        waitFor(() -> edt(() -> !window.area.isShowing() && window.preview.pane().isShowing()));
        render("preview-markdown-compact" + scaleSuffix() + ".png");
        edt(() -> {
            eq(2, window.model.getSelectionStart()); eq(4, window.model.getSelectionEnd());
            key("control F"); window.validate();
            check(window.area.isShowing()); check(!window.preview.pane().isShowing());
            eq("标题", window.query.getText()); eq("新标题", window.replacement.getText());
            return null;
        });
        waitFor(() -> edt(() -> window.query.isFocusOwner()));
        edt(() -> {
            key("ESCAPE"); key("control E");
            window.setSize(UIScale.scale(new Dimension(1080, 780)));
            return null;
        });
        waitFor(() -> edt(() -> window.area.isShowing() && window.preview.pane().isShowing()));
        // 实时预览：不切换视图，源码里继续输入，右侧预览跟着更新
        edt(() -> { insert(window, "\n实时预览追加"); return null; });
        waitFor(() -> edt(() -> SyntaxPainter.text(window.preview.pane()).contains("实时预览追加")));
        edt(() -> { menu("编辑", "撤销").doClick(); return null; });
        waitFor(() -> edt(() -> !window.model.isModified()
                && !SyntaxPainter.text(window.preview.pane()).contains("实时预览追加")));
        robot.waitForIdle();
        render("preview-markdown.png");
        edt(() -> { menu("视图", "深色").doClick(); key("control EQUALS"); window.validate(); return null; });
        robot.waitForIdle();
        render("preview-markdown-dark.png");
        edt(() -> {
            check(FlatLaf.isLafDark()); check(window.previewMode);
            check(window.preview.pane().getStyledDocument().getLength() > 0);
            menu("视图", "浅色").doClick(); key("control 0");
            return null;
        });
        edt(() -> {
            key("control E"); window.validate();
            return null;
        });
        waitFor(() -> edt(() -> !window.previewMode));
        edt(() -> {
            check(window.area.isShowing());
            eq(2, window.model.getSelectionStart()); eq(4, window.model.getSelectionEnd());
            eq(text, window.model.getText());
            check(!window.model.isModified());
            return null;
        });
        edt(() -> { key("control E"); return null; });
        robot.waitForIdle();
        edt(() -> {
            JScrollPane sourceScroll = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, window.area);
            JScrollPane renderedScroll = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, window.preview.pane());
            sourceScroll.getVerticalScrollBar().setValue(500);
            check(renderedScroll.getVerticalScrollBar().getValue() > 0);
            renderedScroll.getVerticalScrollBar().setValue(1100);
            check(sourceScroll.getVerticalScrollBar().getValue() > 500);
            int block = window.preview.document().headings().get(5);
            window.preview.pane().setCaretPosition(window.preview.renderedStart(block));
            ((JMenuItem) window.preview.pane().getComponentPopupMenu().getComponent(0)).doClick();
            eq(window.preview.document().start(block), window.area.getCaretPosition());
            key("control E");
            return null;
        });
        JMenu languages = (JMenu) menu("视图", "语言");
        edt(() -> {
            for (int i = 0; i < languages.getItemCount(); i++)
                if (languages.getItem(i).getText().equals("Java")) languages.getItem(i).doClick();
            return null;
        });
        edt(() -> {
            eq(txteditor.core.text.LanguageId.JAVA, window.language);
            check(!menu("视图", "预览 Markdown").isEnabled()); // 非 Markdown 无预览
            for (int i = 0; i < languages.getItemCount(); i++)
                if (languages.getItem(i).getText().equals("Markdown")) languages.getItem(i).doClick();
            return null;
        });
        edt(() -> { check(menu("视图", "预览 Markdown").isEnabled()); return null; });
        System.out.println("GuiTest: language detection, preview toggle, zoom and theme in preview checked");
    }

    private static void editorStyles() throws Exception {
        String original = edt(() -> {
            String text = window.model.getText();
            window.area.setCaretPosition(0);
            window.area.replaceSelection("# 主题检查\n");
            window.area.select(0, 2);
            if (!window.previewMode) menu("视图", "预览 Markdown").doClick();
            return text;
        });
        String changed = edt(() -> window.model.getText());
        java.util.Set<Color> backgrounds = new java.util.HashSet<Color>();
        for (String lightness : new String[] {"浅色", "深色"}) {
            invokeMenu("视图", lightness);
            for (EditorTheme.Style style : EditorTheme.Style.values()) {
                edt(() -> {
                    JMenuItem item = menu("视图", txteditor.core.TextKeys.UI_STYLE, style.title);
                    item.doClick();
                    check(item.isSelected());
                    eq(style.name(), EditorStore.loadPrefs().getProperty("editorStyle"));
                    eq(changed, window.model.getText());
                    check(window.model.isModified());
                    eq(0, window.model.getSelectionStart());
                    eq(2, window.model.getSelectionEnd());
                    check(window.previewMode);
                    Color background = window.area.getBackground();
                    check(contrast(window.area.getForeground(), background) >= 4.5);
                    backgrounds.add(background);
                    for (byte type = 0; type < txteditor.core.text.TokenType.COUNT; type++) {
                        Color ink = SyntaxPainter.color(type, com.formdev.flatlaf.FlatLaf.isLafDark());
                        if (ink != null) check(contrast(ink, background) >= 4.5);
                    }
                    window.validate();
                    checkToolbarAlignment();
                    return null;
                });
                if (style != EditorTheme.Style.CLASSIC) {
                    render("preview-style-" + style.name().toLowerCase(java.util.Locale.ROOT)
                            + ("深色".equals(lightness) ? "-dark" : "-light") + scaleSuffix() + ".png");
                }
            }
        }
        eq(16, backgrounds.size());
        edt(() -> {
            EditorWindow.installSavedTheme();
            EditorWindow reopened = new EditorWindow();
            try {
                JMenu view = reopened.getJMenuBar().getMenu(3);
                JMenu reopenedStyles = (JMenu) view.getItem(3);
                check(reopenedStyles.getItem(EditorTheme.Style.RETRO.ordinal()).isSelected());
                check(view.getItem(2).isSelected());
            } finally { reopened.dispose(); }
            menu("视图", txteditor.core.TextKeys.UI_STYLE, EditorTheme.Style.CLASSIC.title).doClick();
            menu("视图", "浅色").doClick();
            if (window.previewMode) key("control E");
            menu("编辑", "撤销").doClick();
            eq(original, window.model.getText());
            return null;
        });
    }

    /**
     * W6：超过阈值的文件只读展示，编辑器与保存入口一起关掉。
     * 阈值经 -Dtxteditor.largeFileLimit 缩到 64 字节，避免测试真的要造一个 16 MiB 文档。
     */
    private static void readOnlyLargeFile(Path directory) throws Exception {
        StringBuilder body = new StringBuilder();
        for (int i = 0; i < 40; i++) body.append("中文\n");
        Path large = directory.resolve("大文件.txt");
        Files.write(large, body.toString().getBytes("UTF-8"));
        String previous = System.getProperty("txteditor.largeFileLimit");
        System.setProperty("txteditor.largeFileLimit", "64");
        try {
            invokeMenu("文件", "打开…"); choose(large);
            waitFor(() -> edt(() -> window.readOnly));
            edt(() -> {
                check(!window.area.isEditable());
                // 64 字节落在第 10 行的「中」中间，只读预览退回到完整的 9 行
                eq(body.substring(0, 27), window.model.getText());
                // 徽标常驻说明“仅开头”，状态栏那行会被统计覆盖，不能当唯一依据
                eq("只读 · 仅开头", window.savedState.getText());
                eq(txteditor.core.TextKeys.of(txteditor.core.TextKeys.TOO_LARGE_PARTIAL, "16 MiB"), window.savedState.getToolTipText());
                check(!menu("文件", "保存").isEnabled());
                check(menu("文件", "另存为…").isEnabled());      // 仍有一条另存为的出路
                return null;
            });
            edt(() -> {
                // Swing 只有 Action 为 enabled 时才响应按键，这里断言的就是 Ctrl+S 会不会触发
                Object name = window.area.getInputMap().get(KeyStroke.getKeyStroke("control S"));
                check(!window.area.getActionMap().get(name).isEnabled());
                return null;
            });
            // 另存为选回原文件必须被挡住：内存里只有开头 16 MiB，写回去等于删掉其余内容
            invokeMenu("文件", "另存为…"); choose(large); clickAnyError();
            eq(body.toString(), SafeFiles.read(large));
            edt(() -> {
                check(window.readOnly); check(!window.area.isEditable());
                check(!menu("编辑", "剪切").isEnabled());
                check(!menu("编辑", "粘贴").isEnabled());
                check(menu("编辑", "复制").isEnabled());
                return null;
            });
            eq(body.toString(), SafeFiles.read(large));         // 打开后原文件未被改写
        } finally {
            if (previous == null) System.clearProperty("txteditor.largeFileLimit");
            else System.setProperty("txteditor.largeFileLimit", previous);
        }
        invokeMenu("文件", "新建", "纯文本（.txt）");
        waitFor(() -> edt(() -> !window.readOnly && window.area.isEditable()));
        edt(() -> { check(menu("文件", "保存").isEnabled()); return null; });
        // 交还给后续用例：恢复成 Markdown 文档，Ctrl+E 才有预览可切
        JMenu languages = (JMenu) menu("视图", "语言");
        edt(() -> {
            for (int i = 0; i < languages.getItemCount(); i++)
                if (languages.getItem(i).getText().equals("Markdown")) languages.getItem(i).doClick();
            return null;
        });
        waitFor(() -> edt(() -> window.language == txteditor.core.text.LanguageId.MARKDOWN));
        System.out.println("GuiTest: large file opened read-only without whole-file load checked");
    }

    private static String scaleSuffix() { return UIScale.getUserScaleFactor() == 1.5f ? "-150" : ""; }

    private static void previews(Robot robot) throws Exception {
        String scale = scaleSuffix();
        edt(() -> { window.setSize(UIScale.scale(new Dimension(1080, 780))); window.validate(); checkLayout(window.getContentPane()); return null; });
        render("preview-light" + scale + ".png");
        edt(() -> { reportVisibleLines("1080×780"); return null; });
        edt(() -> {
            menu("查找", "替换…").doClick(); window.query.setText("中文"); window.replacement.setText("文字");
            window.area.setCaretPosition(0); window.find(); menu("视图", "深色").doClick(); window.validate();
            checkLayout(window.getContentPane()); return null;
        });
        render("preview-dark" + scale + ".png");
        edt(() -> { window.setSize(window.getMinimumSize()); return null; });
        robot.waitForIdle(); // 先处理缩窗事件，紧凑布局才会收起文件信息行。
        edt(() -> { window.validate(); checkLayout(window.getContentPane()); return null; });
        render("preview-dark-compact" + scale + ".png");
        edt(() -> { menu("视图", "浅色").doClick(); window.validate(); checkLayout(window.getContentPane()); return null; });
        render("preview-light-compact" + scale + ".png");
        edt(() -> { key("ESCAPE"); window.setSize(UIScale.scale(new Dimension(1080, 780))); window.validate(); return null; });
        render("windows-render.png");
        robot.waitForIdle();
        BufferedImage screen = robot.createScreenCapture(edt(() -> window.getBounds()));
        ImageIO.write(screen, "png", Paths.get("build", "windows-screen-attempt" + scale + ".png").toFile());
        int colored = 0;
        for (int y = 0; y < screen.getHeight(); y += 8) for (int x = 0; x < screen.getWidth(); x += 8)
            if ((screen.getRGB(x, y) & 0xffffff) != 0) colored++;
        System.out.println("GuiTest: Robot screen capture non-black samples=" + colored + "; component renders are separate evidence");
    }

    private static void reportVisibleLines(String geometry) throws Exception {
        JTextPane area = window.area;
        Rectangle viewport = area.getVisibleRect();
        int height = area.modelToView(0).height;
        int lines = Math.max(0, viewport.height - area.getInsets().top) / height;
        System.out.println("GuiTest viewport " + geometry + ": " + lines + " full line heights ("
                + viewport.height + "px viewport; " + height + "px line)");
    }

    private static void checkLayout(Container parent) {
        for (Component c : parent.getComponents()) {
            if (!c.isVisible()) continue;
            if (c instanceof JButton || c instanceof JTextField) {
                check(c.getWidth() >= c.getMinimumSize().width);
                check(c.getHeight() >= c.getPreferredSize().height);
                check(c.getX() >= 0 && c.getX() + c.getWidth() <= parent.getWidth());
                if (c instanceof JButton && ((JButton) c).getAction() != null) {
                    JButton b = (JButton) c;
                    check(b.getToolTipText() != null); check(b.getAccessibleContext().getAccessibleName() != null);
                }
            }
            if (c instanceof JLabel) {
                // File paths intentionally use JLabel ellipsis; other labels must fit.
                JLabel label = (JLabel) c;
                if (label.getToolTipText() == null) check(c.getWidth() >= c.getPreferredSize().width);
            }
            if (c instanceof Container) checkLayout((Container) c);
        }
        if (window.area.getVisibleRect().height < UIScale.scale(100)) {
            StringBuilder geometry = new StringBuilder();
            for (Component c = window.area; c != null; c = c.getParent()) {
                geometry.append(c.getClass().getSimpleName()).append(' ').append(c.getBounds()).append('\n');
            }
            throw new AssertionError("编辑区可见高度不足：" + window.area.getVisibleRect() + "\n" + geometry);
        }
        checks++;
    }

    private static void checkToolbarAlignment() {
        int expectedY = -1;
        int expectedH = -1;
        for (Component c : window.toolbar.getComponents()) {
            if (!c.isVisible() || !(c instanceof AbstractButton)) continue;
            if (expectedH < 0) {
                expectedY = c.getY();
                expectedH = c.getHeight();
            } else {
                eq(expectedH, c.getHeight());
                eq(expectedY, c.getY());
            }
        }
        check(expectedH > 0);
        JButton open = button(window.toolbar, "打开…");
        JButton recent = button(window.toolbar, txteditor.core.TextKeys.RECENT_FILES);
        eq(open.getX() + open.getWidth(), recent.getX());
        eq(open.getHeight(), recent.getHeight());
        JButton undo = button(window.toolbar, "撤销");
        JButton redo = button(window.toolbar, "重做");
        eq(undo.getX() + undo.getWidth(), redo.getX());
        eq(undo.getWidth(), redo.getWidth());
        eq(undo.getHeight(), redo.getHeight());
    }

    private static void checkContrast() {
        check(contrast(window.area.getForeground(), window.area.getBackground()) >= 4.5);
        check(contrast(UIManager.getColor("Label.disabledForeground"), UIManager.getColor("Panel.background")) >= 4.5);
        check(contrast(Color.WHITE, new Color(0x2563EB)) >= 4.5);
    }

    private static double contrast(Color a, Color b) {
        double x = luminance(a), y = luminance(b); return (Math.max(x, y) + .05) / (Math.min(x, y) + .05);
    }

    private static double luminance(Color c) {
        double[] values = {c.getRed() / 255.0, c.getGreen() / 255.0, c.getBlue() / 255.0};
        for (int i = 0; i < values.length; i++) values[i] = values[i] <= .04045 ? values[i] / 12.92 : Math.pow((values[i] + .055) / 1.055, 2.4);
        return .2126 * values[0] + .7152 * values[1] + .0722 * values[2];
    }

    private static void render(String name) throws Exception {
        ImageIO.write(edt(GuiTest::renderWindow), "png", Paths.get("build", name).toFile());
    }

    private static BufferedImage renderWindow() {
        JRootPane root = window.getRootPane();
        BufferedImage image = new BufferedImage(root.getWidth(), root.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics(); root.printAll(graphics); graphics.dispose();
        return image;
    }

    /** JTextPane 没有 append；写文档才会经过 DocumentFilter 落进模型。 */
    private static void insert(EditorWindow target, String text) {
        try {
            javax.swing.text.Document document = target.area.getDocument();
            document.insertString(document.getLength(), text, null);
        } catch (javax.swing.text.BadLocationException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void key(String stroke) {
        Object name = window.area.getInputMap().get(KeyStroke.getKeyStroke(stroke));
        Action action = window.area.getActionMap().get(name); check(action != null);
        action.actionPerformed(new ActionEvent(window.area, ActionEvent.ACTION_PERFORMED, "test"));
    }

    private static JButton button(Container parent, String name) {
        for (Component c : parent.getComponents()) {
            if (c instanceof JButton && name.equals(((JButton) c).getAccessibleContext().getAccessibleName())) return (JButton) c;
            if (c instanceof Container) { JButton found = button((Container) c, name); if (found != null) return found; }
        }
        return null;
    }

    /** 支持「文件 → 新建 → 纯文本（.txt）」这样的子菜单路径。 */
    private static JMenuItem menu(String... path) {
        JMenuBar bar = window.getJMenuBar();
        JMenu menu = null;
        for (int i = 0; i < bar.getMenuCount(); i++) if (bar.getMenu(i).getText().equals(path[0])) menu = bar.getMenu(i);
        if (menu == null) throw new AssertionError(path[0]);
        for (int i = 1; i < path.length; i++) {
            JMenuItem found = null;
            for (int j = 0; j < menu.getItemCount(); j++) if (menu.getItem(j) != null && menu.getItem(j).getText().equals(path[i])) found = menu.getItem(j);
            if (found == null) throw new AssertionError(path[i]);
            if (i == path.length - 1) return found;
            menu = (JMenu) found;
        }
        return menu;
    }
    private static void invokeMenu(String... path) { SwingUtilities.invokeLater(() -> menu(path).doClick()); }
    private static void choose(Path path) throws Exception {
        waitFor(() -> edt(() -> findShowing(JFileChooser.class) != null));
        edt(() -> { JFileChooser chooser = findShowing(JFileChooser.class); chooser.setSelectedFile(path.toFile()); chooser.approveSelection(); return null; });
    }
    private static void clickDialog(String name) throws Exception {
        waitFor(() -> edt(() -> findButton(name) != null));
        edt(() -> { findButton(name).doClick(); return null; });
    }
    private static void clickAnyError() throws Exception {
        waitFor(() -> edt(() -> findShowing(JOptionPane.class) != null));
        edt(() -> { JOptionPane pane = findShowing(JOptionPane.class); JButton button = find(pane, JButton.class); button.doClick(); return null; });
    }
    private static JButton findButton(String name) {
        for (Window frame : Window.getWindows()) if (frame instanceof JDialog && frame.isShowing()) {
            JButton button = findButtonIn(frame, name); if (button != null) return button;
        }
        return null;
    }
    private static JButton findButtonIn(Container parent, String name) {
        for (Component c : parent.getComponents()) {
            if (c instanceof JButton && name.equals(((JButton) c).getText())) return (JButton) c;
            if (c instanceof Container) { JButton found = findButtonIn((Container) c, name); if (found != null) return found; }
        }
        return null;
    }
    private static <T> T findShowing(Class<T> type) {
        for (Window frame : Window.getWindows()) if (frame.isShowing()) { T result = find(frame, type); if (result != null) return result; }
        return null;
    }
    private static <T> T find(Container parent, Class<T> type) {
        if (type.isInstance(parent)) return type.cast(parent);
        for (Component c : parent.getComponents()) if (c instanceof Container) { T result = find((Container) c, type); if (result != null) return result; }
        return null;
    }
    private static void waitFor(Callable<Boolean> ready) throws Exception {
        long deadline = System.nanoTime() + 15_000_000_000L;
        while (!ready.call()) { if (System.nanoTime() > deadline) throw new AssertionError("GUI wait timed out"); Thread.sleep(40); }
    }
    private static <T> T edt(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<T>(action); SwingUtilities.invokeAndWait(task); return task.get();
    }
    private static void check(boolean condition) { checks++; if (!condition) throw new AssertionError("check " + checks); }
    private static void eq(Object expected, Object actual) { checks++; if (!expected.equals(actual)) throw new AssertionError(escaped(expected) + " != " + escaped(actual)); }
    private static String escaped(Object value) {
        StringBuilder out = new StringBuilder();
        for (char c : value.toString().toCharArray()) out.append(String.format("\\u%04x", (int) c));
        return out.toString();
    }
}
