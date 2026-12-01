package txteditor.android;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicReference;
import txteditor.core.EditorModel;
import txteditor.core.SessionSnapshot;
import txteditor.core.TextCodec;
import txteditor.core.TextKeys;
import txteditor.core.text.LanguageId;

public final class DeviceTests extends Instrumentation {
    private int checks;
    private Bundle arguments;
    private MainActivity activity;
    private EditorViewModel state;
    private CoreEditText editor;
    @Override public void onCreate(Bundle args) { super.onCreate(args); arguments = args; start(); }
    private void equal(Object expected, Object actual) {
        checks++; if (!expected.equals(actual)) throw new AssertionError("Expected " + expected + ", got " + actual);
    }
    private void ui(Runnable action) {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        runOnMainSync(() -> { try { action.run(); } catch (Throwable error) { failure.set(error); } });
        if (failure.get() != null) throw new AssertionError(failure.get());
        waitForIdleSync();
    }
    private void bind(MainActivity current) throws Exception {
        activity = current;
        Field field = MainActivity.class.getDeclaredField("state"); field.setAccessible(true);
        state = (EditorViewModel) field.get(activity); editor = activity.findViewById(R.id.editor);
    }
    private void ready() throws Exception {
        for (int i = 0; i < 100; i++) {
            boolean[] busy = {true}; ui(() -> busy[0] = state.busy);
            if (!busy[0]) return;
            Thread.sleep(50);
        }
        throw new AssertionError("文件任务未完成");
    }
    private void clickText(String text) throws Exception {
        for (int i = 0; i < 40; i++) {
            AccessibilityNodeInfo root = getUiAutomation().getRootInActiveWindow();
            if (root != null) {
                for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(text)) {
                    if (text.contentEquals(node.getText())) {
                        AccessibilityNodeInfo clickable = node;
                        while (clickable != null && !clickable.isClickable()) clickable = clickable.getParent();
                        if (clickable != null && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                            waitForIdleSync(); return;
                        }
                        android.graphics.Rect bounds = new android.graphics.Rect();
                        node.getBoundsInScreen(bounds);
                        if (node.isVisibleToUser() && !bounds.isEmpty()) {
                            long time = android.os.SystemClock.uptimeMillis();
                            for (int action : new int[] {android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP}) {
                                android.view.MotionEvent touch = android.view.MotionEvent.obtain(time, time, action,
                                        bounds.exactCenterX(), bounds.exactCenterY(), 0);
                                try { getUiAutomation().injectInputEvent(touch, true); } finally { touch.recycle(); }
                            }
                            waitForIdleSync(); return;
                        }
                    }
                }
            }
            Thread.sleep(50);
        }
        throw new AssertionError("未找到系统按钮：" + text);
    }
    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            ActivityMonitor previewMonitor = arguments.containsKey("preview") ? addMonitor(MainActivity.class.getName(), null, false) : null;
            boolean stageThree = "true".equals(arguments.getString("stageThree"));
            File damagedRecovery = new File(getTargetContext().getFilesDir(), "recovery.bin");
            if (stageThree) {
                File draft = new File(getTargetContext().getFilesDir(), "draft.bin");
                DraftStore.delete(damagedRecovery);
                DraftStore.write(draft, new SessionSnapshot("中文😀\nabc", "", "阶段三.txt", 4, 4, 0, "", "", false), "");
                try (java.io.FileOutputStream out = new java.io.FileOutputStream(damagedRecovery)) { out.write(0); }
                if (!damagedRecovery.setLastModified(draft.lastModified() + 1000))
                    throw new AssertionError("无法将损坏的恢复副本标为较新");
            }
            Intent intent = new Intent(Intent.ACTION_MAIN).setClassName(getTargetContext(), "txteditor.android.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            bind((MainActivity) startActivitySync(intent)); ready();
            if (previewMonitor != null) { preview(previewMonitor); removeMonitor(previewMonitor); }
            else if (arguments.containsKey("appearance")) appearance();
            else if (stageThree) stageThree(damagedRecovery);
            else if ("true".equals(arguments.getString("oversizedOpen"))) oversizedOpen();
            else if (arguments.containsKey("markdownLayout")) {
                if ("wide".equals(arguments.getString("markdownLayout"))) {
                    ActivityMonitor landscape = addMonitor(MainActivity.class.getName(), null, false);
                    rotateForPreview(landscape, true);
                    removeMonitor(landscape);
                }
                markdownNavigation();
            }
            else if ("true".equals(arguments.getString("restore"))) {
                ui(() -> {
                    equal("进程恢复😀\n", editor.getText().toString()); equal(true, state.core.isModified());
                    equal(false, state.core.canUndo()); equal(2, state.core.getLineCount());
                    equal("content://txteditor.android.tests.docs/saved", state.uri);
                });
            } else exercise();
            result.putString("stream", "DeviceTests passed: " + checks + " checks\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable error) {
            result.putString("stream", "DeviceTests FAILED: " + android.util.Log.getStackTraceString(error));
            finish(Activity.RESULT_CANCELED, result);
        }
    }

    private void selectAppearance(EditorAppearance.Style style) throws Exception {
        ui(() -> activity.findViewById(R.id.files).performClick());
        clickText(TextKeys.UI_STYLE);
        // 直接滚动到列表项，避免最小屏幕上的第八项在可视区域外。
        Field field = MainActivity.class.getDeclaredField("activeDialog");
        field.setAccessible(true);
        AtomicReference<androidx.appcompat.app.AlertDialog> active = new AtomicReference<>();
        for (int attempt = 0; attempt < 25 && active.get() == null; attempt++) {
            ui(() -> {
                try { active.set((androidx.appcompat.app.AlertDialog) field.get(activity)); }
                catch (IllegalAccessException impossible) { throw new AssertionError(impossible); }
            });
            if (active.get() == null) Thread.sleep(40);
        }
        if (active.get() == null) throw new AssertionError("界面风格对话框未打开：" + style.title);
        android.widget.ListView choices = active.get().getListView();
        ui(() -> choices.setSelection(style.ordinal()));
        ui(() -> {
            equal(style.title, choices.getAdapter().getItem(style.ordinal()).toString());
            int visibleIndex = style.ordinal() - choices.getFirstVisiblePosition();
            android.view.View row = choices.getChildAt(visibleIndex);
            equal(true, row != null);
            choices.performItemClick(row, style.ordinal(), choices.getAdapter().getItemId(style.ordinal()));
        });
    }

    private void appearance() throws Exception {
        String text = "# 主题检查\n\n正文与 English\n\n## 下一个标题\n\n`示例`";
        if ("restore".equals(arguments.getString("appearance"))) {
            ui(() -> {
                equal("STUDIO", activity.getPreferences(Context.MODE_PRIVATE).getString("editorStyle", ""));
                equal(1, ((android.widget.LinearLayout) activity.findViewById(R.id.root))
                        .indexOfChild(activity.findViewById(R.id.edit_actions)));
                equal(text, state.core.getText());
                equal(true, state.core.isModified());
                equal(EditorViewModel.PREVIEW, state.viewMode);
            });
            selectAppearance(EditorAppearance.Style.CLASSIC);
            return;
        }
        ui(() -> {
            editor.setShowSoftInputOnFocus(false);
            state.search = false;
            state.newDocument(LanguageId.MARKDOWN);
            editor.getText().replace(0, editor.length(), text);
            editor.setSelection(2, 6);
            editor.sync(false);
            activity.findViewById(R.id.mode_preview).performClick();
        });
        // 重启恢复提示会覆盖底部工具，退出动画也晚于主线程队列变空。
        Thread.sleep(2400);
        boolean dark = (activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        for (EditorAppearance.Style style : EditorAppearance.Style.values()) {
            selectAppearance(style);
            ui(() -> {
                equal(text, state.core.getText());
                equal(true, state.core.isModified());
                equal(true, state.core.canUndo());
                equal(2, state.core.getSelectionStart()); equal(6, state.core.getSelectionEnd());
                equal(EditorViewModel.PREVIEW, state.viewMode);
                equal(android.view.View.VISIBLE, activity.findViewById(R.id.preview).getVisibility());
                equal(style == EditorAppearance.Style.STUDIO ? 1 : 2,
                        ((android.widget.LinearLayout) activity.findViewById(R.id.root))
                                .indexOfChild(activity.findViewById(R.id.edit_actions)));
                if (style != EditorAppearance.Style.CLASSIC) {
                    android.graphics.drawable.ColorDrawable fill = (android.graphics.drawable.ColorDrawable)
                            activity.findViewById(R.id.preview).getBackground();
                    equal(dark ? style.darkSurface : style.lightSurface, fill.getColor());
                }
            });
            if (style != EditorAppearance.Style.CLASSIC) {
                getUiAutomation().waitForIdle(500, 4000);
                android.graphics.Bitmap screen = getUiAutomation().takeScreenshot();
                File file = new File(getTargetContext().getExternalFilesDir(null),
                        "style-" + style.name().toLowerCase(java.util.Locale.ROOT) + (dark ? "-dark" : "-light") + ".png");
                try (java.io.FileOutputStream output = new java.io.FileOutputStream(file)) {
                    if (!screen.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output))
                        throw new AssertionError("截图写入失败");
                } finally { screen.recycle(); }
            }
        }
        selectAppearance(EditorAppearance.Style.STUDIO);
        EditorModel model = state.core;
        ActivityMonitor monitor = addMonitor(MainActivity.class.getName(), null, false);
        try {
            rotateForPreview(monitor, activity.getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT);
            ui(() -> {
                equal(model, state.core);
                equal(1, ((android.widget.LinearLayout) activity.findViewById(R.id.root))
                        .indexOfChild(activity.findViewById(R.id.edit_actions)));
                equal(text, state.core.getText());
                equal(2, state.core.getSelectionStart()); equal(6, state.core.getSelectionEnd());
                equal(EditorViewModel.PREVIEW, state.viewMode);
                state.persist();
            });
        } finally { removeMonitor(monitor); }
        Field executor = EditorViewModel.class.getDeclaredField("io");
        executor.setAccessible(true);
        ((java.util.concurrent.ExecutorService) executor.get(state)).submit(() -> { }).get(5, java.util.concurrent.TimeUnit.SECONDS);
    }

    private void stageThree(File damagedRecovery) throws Exception {
        ui(() -> {
            equal("中文😀\nabc", editor.getText().toString());
            equal(true, damagedRecovery.isFile());
            activity.findViewById(R.id.files).performClick();
        });
        clickText(TextKeys.LINE_NUMBERS);
        ui(() -> equal(true, editor.lineNumbers()));
        ActivityMonitor monitor = addMonitor(MainActivity.class.getName(), null, false);
        ui(() -> activity.setRequestedOrientation(activity.getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT
                ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
        Activity rotated = waitForMonitorWithTimeout(monitor, 5000);
        removeMonitor(monitor);
        if (rotated == null) throw new AssertionError("旋转重建未发生");
        bind((MainActivity) rotated);
        ready();
        ui(() -> {
            equal(true, editor.lineNumbers());
            editor.setSelection(4);
            String status = ((android.widget.TextView) activity.findViewById(R.id.status)).getText().toString();
            equal(true, status.contains("第 1 行第 5 列"));
            equal(true, status.contains("UTF-8 / LF"));
            state.newDocument(LanguageId.MARKDOWN);
            editor.getText().replace(0, 0, "[安全](https://example.org) [本地](file:/x) ![图片](https://example.org/x)");
            editor.sync(false);
            activity.findViewById(R.id.mode_preview).performClick();
        });
        androidx.recyclerview.widget.RecyclerView preview = activity.findViewById(R.id.preview);
        android.widget.TextView block = waitForPreviewText(preview, "安全 [本地](file:/x) 图片");
        ui(() -> {
            android.text.Spanned rendered = (android.text.Spanned) block.getText();
            equal(1, rendered.getSpans(0, rendered.length(), android.text.style.ClickableSpan.class).length);
            equal(true, block.getHeight() >= Math.round(48 * block.getResources().getDisplayMetrics().density));
            char[] large = new char[TextCodec.STYLING_LIMIT_BYTES / 3 + 2048];
            java.util.Arrays.fill(large, '中');
            for (int i = 511; i < large.length; i += 512) large[i] = '\n';
            editor.getText().replace(0, editor.length(), new String(large));
            editor.sync(false);
            equal(true, TextCodec.exceedsUtf8Limit(state.core.getText(), TextCodec.STYLING_LIMIT_BYTES));
        });
        waitForPreviewText(preview, TextKeys.STYLING_TOO_LARGE);
        checks++;
        ui(() -> state.newDocument(LanguageId.PLAIN));
        DraftStore.delete(damagedRecovery);
    }

    private android.widget.TextView waitForPreviewText(androidx.recyclerview.widget.RecyclerView preview, String expected)
            throws Exception {
        android.widget.TextView[] found = {null};
        for (int i = 0; i < 100; i++) {
            ui(() -> {
                androidx.recyclerview.widget.RecyclerView.ViewHolder holder = preview.findViewHolderForAdapterPosition(0);
                if (holder != null && holder.itemView instanceof android.widget.TextView) {
                    android.widget.TextView item = (android.widget.TextView) holder.itemView;
                    if (expected.contentEquals(item.getText())) found[0] = item;
                }
            });
            if (found[0] != null) return found[0];
            Thread.sleep(50);
        }
        throw new AssertionError("预览未显示：" + expected);
    }

    private void sourceViews() throws Exception {
        String source = "class Example {\n    // }\n    int n = 1;\n}\n";
        ui(() -> {
            activity.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
            editor.setShowSoftInputOnFocus(false);
            state.newDocument(LanguageId.JAVA);
            editor.setLineNumbers(true);
            editor.getText().replace(0, editor.length(), source);
            editor.sync(false);
            state.core.load(source);
            editor.setSelection(source.indexOf("int"));
        });
        int[] before = {0};
        ui(() -> before[0] = editor.getLayout().getLineTop(editor.getLayout().getLineForOffset(source.lastIndexOf('}'))));
        boolean[] folded = {false};
        for (int i = 0; i < 40 && !folded[0]; i++) {
            ui(() -> folded[0] = editor.toggleFold());
            if (!folded[0]) Thread.sleep(50);
        }
        equal(true, folded[0]);
        ui(() -> {
            android.text.Layout layout = editor.getLayout();
            equal(true, layout.getLineTop(layout.getLineForOffset(source.lastIndexOf('}'))) < before[0]);
            equal(source, state.core.getText());
            equal(false, state.core.canUndo());
            equal(true, editor.toggleFold());
        });
        ui(() -> {
            android.text.Layout layout = editor.getLayout();
            equal(before[0], layout.getLineTop(layout.getLineForOffset(source.lastIndexOf('}'))));
            editor.setLineNumbers(false);
            state.newDocument(LanguageId.PLAIN);
        });
    }

    private void markdownNavigation() throws Exception {
        Uri uri = Uri.parse("content://txteditor.android.tests.docs/navigation");
        ui(() -> state.open(uri)); ready();
        ui(() -> {
            equal(LanguageId.MARKDOWN, state.language);
            editor.setSelection(4, 9);
            editor.restoreScroll(editor.getLineHeight() * 16);
            equal(true, editor.getScrollY() > 0);
        });
        int sourceScroll = editor.getScrollY();
        ui(() -> activity.findViewById(R.id.mode_preview).performClick());
        androidx.recyclerview.widget.RecyclerView preview = activity.findViewById(R.id.preview);
        MarkdownAdapter adapter = (MarkdownAdapter) preview.getAdapter();
        androidx.recyclerview.widget.LinearLayoutManager layout = (androidx.recyclerview.widget.LinearLayoutManager) preview.getLayoutManager();
        for (int i = 0; i < 40; i++) {
            int[] items = {0};
            ui(() -> items[0] = layout.findFirstVisibleItemPosition() >= 0 ? adapter.getItemCount() : 0);
            if (items[0] > 0) break;
            Thread.sleep(50);
        }
        boolean[] split = {false};
        ui(() -> {
            equal(160, adapter.getItemCount());
            equal(android.view.View.VISIBLE, preview.getVisibility());
            equal(4, editor.getSelectionStart()); equal(9, editor.getSelectionEnd());
            split[0] = editor.getVisibility() == android.view.View.VISIBLE;
            if (arguments.containsKey("markdownLayout"))
                equal("wide".equals(arguments.getString("markdownLayout")), split[0]);
            if (split[0]) editor.restoreScroll(editor.getHeight());
        });
        if (split[0]) {
            for (int i = 0; i < 20; i++) {
                int[] top = {-1};
                ui(() -> top[0] = layout.findFirstVisibleItemPosition());
                if (top[0] > 0) break;
                Thread.sleep(50);
            }
            ui(() -> {
                equal(true, layout.findFirstVisibleItemPosition() > 0);
                int before = editor.getScrollY();
                preview.scrollBy(0, preview.getHeight());
                equal(true, editor.getScrollY() > before);
            });
        } else {
            ui(() -> {
                equal(android.view.View.GONE, editor.getVisibility());
                preview.scrollBy(0, preview.getHeight());
                activity.findViewById(R.id.mode_source).performClick();
            });
            waitForIdleSync();
            ui(() -> {
                equal(android.view.View.VISIBLE, editor.getVisibility());
                equal(4, editor.getSelectionStart()); equal(9, editor.getSelectionEnd());
                equal(true, Math.abs(editor.getScrollY() - sourceScroll) <= editor.getLineHeight());
                activity.findViewById(R.id.mode_preview).performClick();
            });
            waitForIdleSync();
        }
        ui(() -> activity.findViewById(R.id.files).performClick());
        clickText("Markdown 大纲");
        clickText("　Section 2");
        ui(() -> {
            equal(adapter.document().start(4), editor.getSelectionStart());
            if (!split[0]) activity.findViewById(R.id.mode_preview).performClick();
            preview.scrollToPosition(4);
        });
        waitForIdleSync();
        ui(() -> {
            androidx.recyclerview.widget.RecyclerView.ViewHolder holder = preview.findViewHolderForAdapterPosition(4);
            equal(true, holder != null && holder.itemView.isClickable());
            editor.setSelection(0);
            equal(true, holder.itemView.performClick());
            equal(adapter.document().start(4), editor.getSelectionStart());
            equal(android.view.View.VISIBLE, editor.getVisibility());
        });
        int[] position = {0, 0};
        ui(() -> {
            int target = adapter.document().start(6);
            editor.setSelection(target);
            editor.restoreScroll(editor.getHeight() * 2);
            editor.sync(false);
            position[0] = editor.getSelectionStart();
            position[1] = editor.getScrollY();
            state.newDocument(LanguageId.PLAIN);
            state.open(uri);
        });
        ready();
        ui(() -> {
            equal(position[0], editor.getSelectionStart());
            equal(true, position[1] > 0 && Math.abs(editor.getScrollY() - position[1]) <= editor.getLineHeight());
            state.newDocument(LanguageId.PLAIN);
        });
    }

    private void oversizedOpen() throws Exception {
        String text = "当前😀\n仍可编辑";
        ui(() -> {
            state.newDocument();
            editor.getText().replace(0, editor.length(), text);
            editor.sync(false);
        });
        for (String name : new String[] {"declared-oversized", "stream-oversized"}) {
            Uri uri = Uri.parse("content://txteditor.android.tests.docs/" + name);
            AtomicReference<String> notice = new AtomicReference<>();
            Runnable observer = state.observer;
            try {
                ui(() -> {
                    state.observer = () -> {
                        if (!state.busy) notice.set(state.message);
                        observer.run();
                    };
                    state.open(uri);
                });
                ready();
                ui(() -> {
                    equal(TextKeys.of(TextKeys.TOO_LARGE_REFUSED, "16 MiB"), notice.get());
                    equal(text, state.core.getText());
                    equal(text, editor.getText().toString());
                    equal(true, state.core.isModified());
                    equal("", state.uri);
                });
            } finally { ui(() -> state.observer = observer); }
        }
        ui(state::newDocument);
    }

    private void exerciseComposition() throws Exception {
        // Keep the installed keyboard from asynchronously finishing the synthetic test connection.
        Thread.sleep(500); waitForIdleSync();
        InputConnection[] connection = new InputConnection[1];
        ui(() -> {
            editor.requestFocus(); connection[0] = editor.onCreateInputConnection(new EditorInfo());
            connection[0].beginBatchEdit(); connection[0].setComposingText("zhong", 1); connection[0].endBatchEdit();
        });
        ui(() -> equal("", state.core.getText()));
        ui(() -> connection[0].setComposingText("中", 1));
        ui(() -> equal("", state.core.getText()));
        ui(() -> connection[0].finishComposingText());
        ui(() -> {
            equal("中", state.core.getText()); activity.findViewById(R.id.undo).performClick(); equal("", editor.getText().toString());
            activity.findViewById(R.id.redo).performClick(); equal("中", editor.getText().toString());
        });
    }

    private void exercise() throws Exception {
        oversizedOpen();
        sourceViews();
        markdownNavigation();
        ui(() -> {
            equal(true, activity.findViewById(R.id.toolbar) instanceof com.google.android.material.appbar.MaterialToolbar);
            equal(true, activity.findViewById(R.id.save) instanceof com.google.android.material.button.MaterialButton);
            equal(true, activity.findViewById(R.id.pattern) instanceof com.google.android.material.textfield.TextInputEditText);
            for (int id : new int[]{R.id.undo, R.id.redo, R.id.files}) {
                android.view.View control = activity.findViewById(id);
                equal(true, control.getWidth() >= 48 * activity.getResources().getDisplayMetrics().density);
                equal(true, control.getContentDescription() != null);
            }
            activity.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
            state.search = false; state.pattern = ""; state.replacement = "";
            if (activity.findViewById(R.id.replace_panel).getVisibility() == android.view.View.VISIBLE)
                activity.findViewById(R.id.replace_toggle).performClick();
            state.newDocument(); editor.setShowSoftInputOnFocus(false);
            ((android.view.inputmethod.InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(editor.getWindowToken(), 0);
        });
        if (!"true".equals(arguments.getString("nonCompositionFlows"))) exerciseComposition();
        else ui(() -> { editor.requestFocus(); editor.setText("中"); editor.sync(true); });
        ui(() -> { editor.setSelection(0, 1); editor.getText().replace(0, 1, "中文😀\nabc abc"); });
        ui(() -> { equal("中文😀\nabc abc", state.core.getText()); equal(11, state.core.getCodePointCount()); });
        ui(() -> {
            activity.findViewById(R.id.search_toggle).performClick();
            equal(android.view.View.VISIBLE, activity.findViewById(R.id.search_panel).getVisibility());
            equal(android.view.View.GONE, activity.findViewById(R.id.replace_panel).getVisibility());
            activity.findViewById(R.id.replace_toggle).performClick();
            ((EditText) activity.findViewById(R.id.pattern)).setText("abc");
            ((EditText) activity.findViewById(R.id.replacement)).setText("测试");
            editor.setSelection(0); activity.findViewById(R.id.find_next).performClick();
            equal(5, state.core.getSelectionStart()); equal(8, state.core.getSelectionEnd());
            activity.findViewById(R.id.replace_one).performClick(); equal("中文😀\n测试 abc", state.core.getText());
            activity.findViewById(R.id.undo).performClick(); equal("中文😀\nabc abc", editor.getText().toString());
        });
        ui(() -> {
            ((EditText) activity.findViewById(R.id.replacement)).setText("");
            activity.findViewById(R.id.replace_all).performClick();
            equal(TextKeys.of(TextKeys.REPLACED_COUNT, 2), ((android.widget.TextView) activity.findViewById(R.id.match_count)).getText().toString());
            equal("中文" + new String(Character.toChars(0x1f600)) + "\n ", state.core.getText());
            activity.findViewById(R.id.undo).performClick();
            equal("中文" + new String(Character.toChars(0x1f600)) + "\nabc abc", state.core.getText());
        });
        EditorModel previous = state.core;
        ActivityMonitor monitor = addMonitor(MainActivity.class.getName(), null, false);
        ui(() -> activity.setRequestedOrientation(activity.getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT
                ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
        Activity rotated = waitForMonitorWithTimeout(monitor, 5000); removeMonitor(monitor);
        if (rotated == null) throw new AssertionError("旋转重建未发生");
        bind((MainActivity) rotated); ready();
        ui(() -> {
            equal(previous, state.core); equal("中文😀\nabc abc", editor.getText().toString()); equal(true, state.core.canUndo());
            equal("abc", ((EditText) activity.findViewById(R.id.pattern)).getText().toString());
            equal(android.view.View.VISIBLE, activity.findViewById(R.id.replace_panel).getVisibility());
            equal(true, editor.getHeight() >= 90 * activity.getResources().getDisplayMetrics().density);
        });
        ui(() -> activity.getOnBackPressedDispatcher().onBackPressed());
        ui(() -> { equal(false, state.search); equal(false, activity.isFinishing()); });
        ui(() -> activity.getOnBackPressedDispatcher().onBackPressed()); clickText("取消");
        ui(() -> { equal(false, activity.isFinishing()); equal("中文😀\nabc abc", state.core.getText()); });
        ui(() -> {
            ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(ClipData.newPlainText("fixture", "跨行\n😀"));
            editor.requestFocus(); editor.setSelection(0, editor.length()); editor.onTextContextMenuItem(android.R.id.paste);
        });
        ui(() -> equal("跨行\n😀", state.core.getText()));
        ui(() -> { editor.setSelection(0, 2); editor.onTextContextMenuItem(android.R.id.cut); });
        ui(() -> { equal("\n😀", state.core.getText()); activity.findViewById(R.id.undo).performClick(); equal("跨行\n😀", state.core.getText()); });
        ui(() -> activity.findViewById(R.id.files).performClick()); clickText("打开"); clickText(TextKeys.DISCARD);
        // The actual system SAF picker is cancelled; neither URI nor text may change.
        Thread.sleep(350); sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); waitForIdleSync();
        ui(() -> { equal("跨行\n😀", state.core.getText()); equal("", state.uri); });
        // Same fixed UTF-16 sequence published by editor-core/README.md, driven through the widget.
        ui(() -> {
            state.core.load("中文😀\nabc abc"); editor.render(); editor.setSelection(0, 2);
            editor.onCreateInputConnection(new EditorInfo()).commitText("新", 1);
        });
        ui(() -> {
            equal("新😀\nabc abc", state.core.getText()); equal(1, state.core.getSelectionStart());
            activity.findViewById(R.id.undo).performClick(); equal("中文😀\nabc abc", editor.getText().toString());
            equal(0, state.core.getSelectionStart()); equal(2, state.core.getSelectionEnd());
            activity.findViewById(R.id.redo).performClick(); editor.setSelection(0);
            activity.findViewById(R.id.search_toggle).performClick();
            activity.findViewById(R.id.find_next).performClick(); equal(4, state.core.getSelectionStart());
            ((EditText) activity.findViewById(R.id.replacement)).setText("中😀");
            activity.findViewById(R.id.replace_one).performClick(); equal("新😀\n中😀 abc", state.core.getText());
            equal(7, state.core.getSelectionStart()); activity.findViewById(R.id.undo).performClick();
            equal("新😀\nabc abc", state.core.getText()); equal(4, state.core.getSelectionStart()); equal(7, state.core.getSelectionEnd());
        });
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            ui(() -> { editor.setSelection(4, 7); editor.onCreateInputConnection(new EditorInfo()).commitText("新接口", 1, null); });
            ui(() -> {
                equal("新😀\n新接口 abc", state.core.getText()); activity.findViewById(R.id.undo).performClick();
                equal("新😀\nabc abc", state.core.getText()); equal(4, state.core.getSelectionStart()); equal(7, state.core.getSelectionEnd());
            });
        }
        ui(() -> { state.core.load("A😀B"); editor.render(); editor.setSelection(3); editor.getText().delete(2, 3); });
        ui(() -> { equal("AB", editor.getText().toString()); state.core.undo(); editor.render(); equal("A😀B", editor.getText().toString()); });
        ui(() -> {
            state.core.load(""); editor.render();
            for (int i = 0; i < 105; i++) { editor.getText().append("字"); editor.sync(true); }
            for (int i = 0; i < 100; i++) activity.findViewById(R.id.undo).performClick();
            equal("字字字字字", editor.getText().toString()); equal(false, state.core.canUndo());
            for (int i = 0; i < 100; i++) activity.findViewById(R.id.redo).performClick();
            equal(105, editor.length()); equal(false, state.core.canRedo());
        });
        ui(() -> state.open(Uri.parse("content://txteditor.android.tests.docs/valid"))); ready();
        ui(() -> { equal("中文😀\n第二行\n", editor.getText().toString()); equal(false, state.core.isModified()); });
        ui(() -> state.open(Uri.parse("content://txteditor.android.tests.docs/invalid"))); ready();
        ui(() -> equal("中文😀\n第二行\n", editor.getText().toString()));
        ui(() -> state.open(Uri.parse("content://txteditor.android.tests.docs/missing"))); ready();
        ui(() -> equal("中文😀\n第二行\n", state.core.getText()));
        ui(() -> { editor.getText().append("保存😀"); });
        String[] snapshot = new String[1]; ui(() -> snapshot[0] = state.core.getText());
        ui(() -> state.save(Uri.parse("content://txteditor.android.tests.docs/saved"))); ready();
        ui(() -> equal(false, state.core.isModified()));
        try (InputStream in = getTargetContext().getContentResolver().openInputStream(Uri.parse("content://txteditor.android.tests.docs/saved"))) {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream(); byte[] buf = new byte[256]; int n;
            while ((n = in.read(buf)) != -1) bytes.write(buf, 0, n);
            equal(snapshot[0], TextCodec.decodeUtf8(bytes.toByteArray()));
            equal(false, bytes.toByteArray()[0] == (byte) 0xEF);
        }
        Uri savedUri = Uri.parse("content://txteditor.android.tests.docs/saved");
        android.content.ContentResolver resolver = getTargetContext().getContentResolver();
        try (java.io.OutputStream out = resolver.openOutputStream(savedUri, "wt")) {
            out.write("external".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        Runnable observer = state.observer;
        ui(() -> { state.observer = null; state.save(savedUri); }); ready();
        try (InputStream in = resolver.openInputStream(savedUri)) { equal((int) 'e', in.read()); }
        ui(() -> {
            equal(savedUri.toString(), state.conflictUri);
            state.conflictUri = "";
            state.observer = observer;
            state.save(savedUri, true);
        }); ready();
        ui(() -> equal(snapshot[0], state.core.getText()));
        ui(() -> { editor.getText().append("失败"); });
        ui(() -> state.save(Uri.parse("content://txteditor.android.tests.docs/fail"))); ready();
        ui(() -> {
            equal(true, state.core.isModified()); equal(snapshot[0] + "失败", state.core.getText());
            equal(true, new File(getTargetContext().getFilesDir(), "recovery.bin").exists());
            equal("content://txteditor.android.tests.docs/saved", state.uri);
        });
        // Finish with a durable dirty document, then the script force-stops and runs the restore case.
        ui(() -> { state.core.load(""); state.saved = ""; editor.render(); editor.getText().append("进程恢复😀\n"); });
        ui(() -> { editor.sync(true); state.persist(); });
        File draft = new File(getTargetContext().getFilesDir(), "draft.bin");
        Field executor = EditorViewModel.class.getDeclaredField("io"); executor.setAccessible(true);
        ((java.util.concurrent.ExecutorService) executor.get(state)).submit(() -> { }).get(5, java.util.concurrent.TimeUnit.SECONDS);
        equal("进程恢复😀\n", DraftStore.read(draft).snapshot.text);
        // 快照字段顺序经 AtomicFile 真实落盘再读回，字段不能串位。
        File probe = new File(getTargetContext().getFilesDir(), "draft-probe.bin");
        SessionSnapshot expected = new SessionSnapshot("快照😀", "旧", "草稿.txt", 1, 3, 42, "查", "换", true);
        DraftStore.write(probe, expected, "content://example/doc/9");
        DraftFormat.Decoded stored = DraftStore.read(probe);
        equal("content://example/doc/9", stored.uri); equal("快照😀", stored.snapshot.text);
        equal("旧", stored.snapshot.savedText); equal("草稿.txt", stored.snapshot.fileName);
        equal("查", stored.snapshot.pattern); equal("换", stored.snapshot.replacement);
        equal(1, stored.snapshot.selectionStart); equal(3, stored.snapshot.selectionEnd);
        equal(42, stored.snapshot.scroll); equal(true, stored.snapshot.searchOpen);
        DraftStore.delete(probe); equal(false, probe.exists());
    }

    private void rotateForPreview(ActivityMonitor monitor, boolean landscape) throws Exception {
        int orientation = landscape ? Configuration.ORIENTATION_LANDSCAPE : Configuration.ORIENTATION_PORTRAIT;
        ui(() -> activity.setRequestedOrientation(landscape ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
        for (int i = 0; i < 100; i++) {
            Thread.sleep(50); waitForIdleSync();
            Activity restarted = monitor.getLastActivity();
            if (restarted != null && restarted != activity) bind((MainActivity) restarted);
            if (activity.getResources().getConfiguration().orientation == orientation) break;
        }
        ready();
        ui(() -> equal(orientation, activity.getResources().getConfiguration().orientation));
    }

    private void preview(ActivityMonitor monitor) throws Exception {
        String mode = arguments.getString("preview");
        rotateForPreview(monitor, mode.contains("landscape"));
        boolean javaMode = mode.startsWith("java"), markdownMode = mode.startsWith("markdown");
        ui(() -> {
            state.newDocument(); state.search = false;
            state.name = javaMode ? "示例.java" : markdownMode ? "说明.md" : "随手记.txt";
            state.language = javaMode ? LanguageId.JAVA : markdownMode ? LanguageId.MARKDOWN : LanguageId.PLAIN;
            state.core.load(javaMode ? JAVA_SAMPLE : markdownMode ? MD_SAMPLE
                    : "简文本，让思绪流动\n\n今天，留一点时间给文字。\n在这里记录灵感、整理课程笔记，或写下一段还没成形的想法。\n\n把注意力交给内容\n• 中文与表情自然输入 😀\n• 随时撤销，安心修改\n• 查找与替换，快速定位\n\n每一次保存，都由你掌握。\n");
            state.saved = state.core.getText();
            state.documentVersion++; state.notifyChange();
            if (!javaMode && !markdownMode) {
                editor.getText().append("\n从一个想法，开始。\n"); editor.sync(true);
            }
            editor.setSelection(0); editor.scrollTo(0, 0);
            if ("true".equals(arguments.getString("search"))) {
                activity.findViewById(R.id.search_toggle).performClick();
                if (activity.findViewById(R.id.replace_panel).getVisibility() != android.view.View.VISIBLE)
                    activity.findViewById(R.id.replace_toggle).performClick();
                ((EditText) activity.findViewById(R.id.pattern)).setText("文字");
                ((EditText) activity.findViewById(R.id.replacement)).setText("灵感");
            }
            if ("true".equals(arguments.getString("keyboard"))) {
                android.view.View target = state.search ? activity.findViewById(R.id.pattern) : editor;
                target.requestFocus();
                ((android.view.inputmethod.InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(target, 0);
            } else {
                editor.clearFocus();
                ((android.view.inputmethod.InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(editor.getWindowToken(), 0);
            }
        });
        if (markdownMode) { ui(() -> activity.findViewById(R.id.mode_preview).performClick()); Thread.sleep(600); }
        Thread.sleep(5200); waitForIdleSync();
        // Display changes can recreate the Activity while the keyboard is opening.
        if (monitor.getLastActivity() != activity) { bind((MainActivity) monitor.getLastActivity()); ready(); }
        android.accessibilityservice.AccessibilityServiceInfo info = getUiAutomation().getServiceInfo();
        info.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        getUiAutomation().setServiceInfo(info);
        for (android.view.accessibility.AccessibilityWindowInfo window : getUiAutomation().getWindows()) {
            if (window.getType() != android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD || window.getRoot() == null) continue;
            for (AccessibilityNodeInfo node : window.getRoot().findAccessibilityNodeInfosByText("OK"))
                if ("OK".contentEquals(node.getText())) node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
        Thread.sleep(250); waitForIdleSync();
        String name = arguments.getString("preview");
        if ("large-type-search".equals(name)) {
            ui(() -> activity.findViewById(R.id.find_next).performClick());
            Thread.sleep(350); waitForIdleSync();
            ui(() -> {
                equal("文字", editor.getText().subSequence(editor.getSelectionStart(), editor.getSelectionEnd()).toString());
                android.text.Layout textLayout = editor.getLayout();
                int first = textLayout.getLineForOffset(editor.getSelectionStart());
                int last = textLayout.getLineForOffset(editor.getSelectionEnd() - 1);
                int top = editor.getTotalPaddingTop() - editor.getScrollY();
                equal(true, top + textLayout.getLineTop(first) >= 0);
                equal(true, top + textLayout.getLineBottom(last) <= editor.getHeight() - editor.getTotalPaddingBottom());
            });
        }
        screenshot(name);
        ui(() -> {
            if (!markdownMode && editor.getHeight() < editor.getLineHeight() + editor.getPaddingTop() + editor.getPaddingBottom())
                throw new AssertionError("正文高度不足：" + editor.getHeight());
            checks++;
            if (markdownMode) {
                android.view.View pane = activity.findViewById(R.id.preview);
                equal(android.view.View.VISIBLE, pane.getVisibility());
                equal(true, pane.getWidth() > 0 && pane.getHeight() > 0);
                int expectedEditor = mode.contains("split") ? android.view.View.VISIBLE : android.view.View.GONE;
                equal(expectedEditor, editor.getVisibility());
            }
            if ("true".equals(arguments.getString("keyboard")))
                equal(true, androidx.core.view.ViewCompat.getRootWindowInsets(editor).isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()));
            if ("large-type-search".equals(name)) {
                int visibleTextHeight = editor.getHeight() - editor.getTotalPaddingTop() - editor.getTotalPaddingBottom();
                equal(true, visibleTextHeight >= editor.getLineHeight() * 2);
                equal(android.view.View.GONE, activity.findViewById(R.id.edit_actions).getVisibility());
            }
        });
        if ("light".equals(name)) {
            ui(() -> activity.findViewById(R.id.files).performClick()); Thread.sleep(300); screenshot("file-menu");
            sendKeyDownUpSync(KeyEvent.KEYCODE_BACK); waitForIdleSync();
            ui(() -> activity.getOnBackPressedDispatcher().onBackPressed()); Thread.sleep(300); screenshot("leave-dialog"); clickText("取消");
        }
    }

    private void screenshot(String name) throws Exception {
        File directory = getTargetContext().getExternalFilesDir("previews");
        android.graphics.Bitmap bitmap = getUiAutomation().takeScreenshot();
        if (bitmap == null) throw new AssertionError("截图失败");
        try (java.io.FileOutputStream output = new java.io.FileOutputStream(new File(directory, name + ".png"))) {
            if (!bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output)) throw new AssertionError("截图写入失败");
        } finally { bitmap.recycle(); }
    }

    private static final String JAVA_SAMPLE = "package demo;\n\n"
            + "import java.util.List;\n\n"
            + "/** 语法高亮示例 */\n"
            + "public class 示例 {\n"
            + "    // 行注释\n"
            + "    private static final int VALUE = 42;\n"
            + "    private String text = \"中文字符串\";\n\n"
            + "    /* 块注释\n"
            + "       跨行 */\n"
            + "    @Override\n"
            + "    public String toString() {\n"
            + "        return text + VALUE + 'x' + 3.14f;\n"
            + "    }\n"
            + "}\n";

    private static final String MD_SAMPLE = "# 标题\n\n"
            + "段落包含 **粗体**、*斜体*、`行内代码` 与 [链接](https://example.com)。\n\n"
            + "- 项目一\n"
            + "- 项目二\n"
            + "  - 嵌套项目\n\n"
            + "> 引用一行\n\n"
            + "```java\n"
            + "class A { int value = 1; }\n"
            + "```\n\n"
            + "| 列 | 值 |\n"
            + "| --- | --- |\n"
            + "| a | 1 |\n\n"
            + "---\n";
}
