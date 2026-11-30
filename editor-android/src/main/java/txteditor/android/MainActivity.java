package txteditor.android;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.ActionMode;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.appcompat.app.AppCompatActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import txteditor.core.TextCodec;
import txteditor.core.TextKeys;
import txteditor.core.EditorModel;
import txteditor.core.text.LanguageId;

public final class MainActivity extends AppCompatActivity {
    private static final int PICK_OPEN = 10, PICK_SAVE = 11;
    /** refresh() 每帧都会禁用/启用一批控件；onCreate 里一次性解析，避免每次都走一遍 View 树。 */
    private static final int[] CONTROL_IDS = {R.id.save, R.id.files, R.id.search_toggle, R.id.close_search,
            R.id.replace_toggle, R.id.find_next, R.id.find_previous, R.id.replace_one, R.id.replace_all,
            R.id.pattern, R.id.replacement, R.id.editor, R.id.mode_source, R.id.mode_preview};
    private EditorViewModel state;
    private CoreEditText editor;
    private EditText pattern, replacement;
    private HighlightController highlight;
    private PreviewController preview;
    private View[] controls;
    private View root, searchPanel, replacePanel, searchContent, editActions, previewView, toolbar, toolbarContent;
    private LinearLayout workspace;
    private TextView filename, subtitle, status, matchCount;
    private MaterialButtonToggleGroup modeGroup;
    private MaterialButton replaceToggle, findNext, findPrevious, replaceOne, replaceAll;
    private LanguageId appliedLanguage = LanguageId.PLAIN;
    /** 新建文档的类型；先记下来，未保存确认走完保存后仍用这一次的选择。 */
    private LanguageId newType = LanguageId.PLAIN;
    private int renderedVersion = -1;
    private boolean settingFields, replacing, previewShown, settingMode;
    /** fitSearchPanel 上次生效的尺寸与状态；没变化就不用再改一遍布局（每次全局重排都会回调）。 */
    private int fittedWidth = -1, fittedHeight = -1, fittedContent = -1;
    private boolean fittedVisible, fittedLandscape;
    private String pendingUri;
    private androidx.appcompat.app.AlertDialog activeDialog;
    private final android.view.ViewTreeObserver.OnGlobalLayoutListener fitLayout = this::fitSearchPanel;
    private final Runnable fitPanel = this::fitSearchPanel;

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        state = new ViewModelProvider(this, new ViewModelProvider.Factory() {
            @Override public <T extends ViewModel> T create(Class<T> type) {
                return type.cast(new EditorViewModel(getApplicationContext()));
            }
        }).get(EditorViewModel.class);
        setContentView(R.layout.main);
        root = findViewById(R.id.root);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime() | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        ViewCompat.requestApplyInsets(root);
        root.getViewTreeObserver().addOnGlobalLayoutListener(fitLayout);
        editor = findViewById(R.id.editor);
        pattern = findViewById(R.id.pattern); replacement = findViewById(R.id.replacement);
        ((com.google.android.material.textfield.TextInputLayout) findViewById(R.id.pattern_layout)).setHint(TextKeys.FIND_PATTERN);
        filename = findViewById(R.id.filename); subtitle = findViewById(R.id.subtitle);
        status = findViewById(R.id.status); matchCount = findViewById(R.id.match_count);
        searchPanel = findViewById(R.id.search_panel); replacePanel = findViewById(R.id.replace_panel);
        searchContent = findViewById(R.id.search_content); editActions = findViewById(R.id.edit_actions);
        previewView = findViewById(R.id.preview);
        toolbar = findViewById(R.id.toolbar);
        toolbarContent = findViewById(R.id.toolbar_content); workspace = findViewById(R.id.workspace);
        modeGroup = findViewById(R.id.mode_group); replaceToggle = findViewById(R.id.replace_toggle);
        findNext = findViewById(R.id.find_next); findPrevious = findViewById(R.id.find_previous);
        replaceOne = findViewById(R.id.replace_one); replaceAll = findViewById(R.id.replace_all);
        controls = new View[CONTROL_IDS.length];
        for (int i = 0; i < CONTROL_IDS.length; i++) controls[i] = findViewById(CONTROL_IDS[i]);
        editor.bind(state.core, changed -> {
            captureFields(); state.edited(changed); refresh();
            if (changed) hideMatchCount();
        });
        editor.setLineNumbers(state.lineNumbers);
        editor.setCaretChanged(this::updateDocumentStatus);
        highlight = new HighlightController(this::updateDocumentStatus);
        editor.attachHighlight(highlight);
        preview = new PreviewController(state, editor, (androidx.recyclerview.widget.RecyclerView) previewView, this::revealSource);
        modeGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (settingMode || !isChecked) return;
            setMode(checkedId == R.id.mode_preview);
        });
        ActionMode.Callback noNativeHistory = new ActionMode.Callback() {
            public boolean onCreateActionMode(ActionMode mode, Menu menu) { return true; }
            public boolean onPrepareActionMode(ActionMode mode, Menu menu) {
                menu.removeItem(android.R.id.undo); menu.removeItem(android.R.id.redo); return false;
            }
            public boolean onActionItemClicked(ActionMode mode, MenuItem item) { return false; }
            public void onDestroyActionMode(ActionMode mode) { }
        };
        editor.setCustomSelectionActionModeCallback(noNativeHistory);
        editor.setCustomInsertionActionModeCallback(noNativeHistory);
        TextWatcher fields = new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            public void onTextChanged(CharSequence s, int start, int before, int count) { }
            public void afterTextChanged(Editable s) { if (!settingFields) { captureFields(); state.edited(false); updateFindButtons(); hideMatchCount(); } }
        };
        pattern.addTextChangedListener(fields); replacement.addTextChangedListener(fields);
        findViewById(R.id.files).setOnClickListener(this::filesMenu);
        findViewById(R.id.save).setOnClickListener(v -> save(false));
        findViewById(R.id.undo).setOnClickListener(v -> history(false));
        findViewById(R.id.redo).setOnClickListener(v -> history(true));
        replacing = savedInstanceState != null ? savedInstanceState.getBoolean("replacing") : !state.replacement.isEmpty();
        if (savedInstanceState != null) {
            preview.restorePosition(savedInstanceState.getInt("previewPos", 0));
            pendingUri = savedInstanceState.getString("pendingUri");
            newType = LanguageId.parse(savedInstanceState.getString("newType"));
        }
        findViewById(R.id.search_toggle).setOnClickListener(v -> showSearch(!state.search));
        findViewById(R.id.close_search).setOnClickListener(v -> showSearch(false));
        replaceToggle.setOnClickListener(v -> { replacing = !replacing; refresh(); });
        findNext.setOnClickListener(v -> find(false));
        findPrevious.setText(TextKeys.PREVIOUS_MATCH);
        findPrevious.setOnClickListener(v -> find(false, true));
        replaceAll.setText(TextKeys.REPLACE_ALL);
        replaceAll.setOnClickListener(v -> replaceAll());
        replaceOne.setOnClickListener(v -> find(true));
        pattern.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            find(false); return true;
        });
        replacement.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            find(true); return true;
        });
        state.observer = this::refresh;
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (state.search) showSearch(false);
                else if (isPreview()) setMode(false);
                else guard(EditorViewModel.EXIT);
            }
        });
        refresh();
    }

    private void refresh() {
        if (state.language != appliedLanguage) {
            editor.expandFold();
            appliedLanguage = state.language;
            highlight.setLanguage(state.language);
            boolean prose = state.language == LanguageId.PLAIN || state.language == LanguageId.MARKDOWN;
            int flags = editor.getInputType();
            int next = prose ? flags | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES : flags & ~InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
            if (flags != next) {
                editor.setRawInputType(next);
                ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).restartInput(editor);
            }
        }
        if (renderedVersion != state.documentVersion) {
            editor.expandFold();
            editor.render();
            settingFields = true;
            pattern.setText(state.pattern); replacement.setText(state.replacement);
            settingFields = false;
            int top = state.scroll, anchor = state.recentTop, version = state.documentVersion;
            // TextView 在预绘制时自动把光标移入视口，恢复文件锚点需等它完成。
            editor.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                @Override public boolean onPreDraw() {
                    editor.getViewTreeObserver().removeOnPreDrawListener(this);
                    if (state.documentVersion != version) return true;
                    if (anchor >= 0) {
                        preview.scrollSource(anchor);
                        captureFields(); state.edited(false);
                    } else editor.restoreScroll(top);
                    return true;
                }
            });
            renderedVersion = state.documentVersion;
            hideMatchCount();
        }
        applyMode();
        filename.setText(getString(R.string.document_title, state.name, state.core.isModified() ? " *" : ""));
        subtitle.setText(getString(R.string.subtitle_language, state.language.title));
        updateDocumentStatus();
        searchPanel.setVisibility(state.search && !isPreview() ? View.VISIBLE : View.GONE);
        replacePanel.setVisibility(replacing ? View.VISIBLE : View.GONE);
        replaceToggle.setText(replacing ? R.string.hide_replace : R.string.show_replace);
        replaceToggle.setIconResource(replacing ? R.drawable.ic_collapse : R.drawable.ic_expand);
        ViewCompat.setStateDescription(findViewById(R.id.search_toggle), getString(state.search ? R.string.state_expanded : R.string.state_collapsed));
        ViewCompat.setStateDescription(replaceToggle, getString(replacing ? R.string.state_expanded : R.string.state_collapsed));
        searchPanel.removeCallbacks(fitPanel);
        searchPanel.post(fitPanel);
        for (View control : controls) control.setEnabled(!state.busy);
        updateFindButtons();
        findViewById(R.id.undo).setEnabled(!state.busy && state.core.canUndo());
        findViewById(R.id.redo).setEnabled(!state.busy && state.core.canRedo());
        if (!state.conflictUri.isEmpty() && activeDialog == null) {
            Uri target = Uri.parse(state.conflictUri);
            showDialog(new MaterialAlertDialogBuilder(this)
                    .setMessage(TextKeys.of(TextKeys.EXTERNALLY_MODIFIED, state.name))
                    .setPositiveButton(TextKeys.OVERWRITE, (d, w) -> {
                        state.conflictUri = "";
                        state.save(target, true);
                    })
                    .setNeutralButton(TextKeys.SAVE_AS, (d, w) -> {
                        state.conflictUri = "";
                        save(true);
                    })
                    .setNegativeButton(TextKeys.CANCEL, (d, w) -> cancelConflict())
                    .setOnCancelListener(d -> cancelConflict()));
        }
        if (!state.message.isEmpty()) {
            String message = state.message; state.message = "";
            boolean failed = state.saveFailed; state.saveFailed = false;
            if (failed) showDialog(new MaterialAlertDialogBuilder(this).setTitle(TextKeys.SAVE_INCOMPLETE)
                    .setMessage(message).setPositiveButton(TextKeys.SAVE_AS, (d, w) -> save(true))
                    .setNegativeButton(TextKeys.CONTINUE_EDITING, null));
            else Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        }
        if (!state.busy && state.readyAction != EditorViewModel.NONE) {
            int action = state.readyAction; state.readyAction = EditorViewModel.NONE; execute(action);
        }
    }

    private androidx.appcompat.app.AlertDialog showDialog(MaterialAlertDialogBuilder builder) {
        if (activeDialog != null) activeDialog.dismiss();
        androidx.appcompat.app.AlertDialog dialog = builder.create();
        activeDialog = dialog;
        dialog.setOnDismissListener(d -> { if (activeDialog == dialog) activeDialog = null; });
        dialog.show();
        return dialog;
    }

    private void cancelConflict() {
        state.conflictUri = "";
        state.afterSave = EditorViewModel.NONE;
    }

    private void updateDocumentStatus() {
        if (state.busy) { status.setText(R.string.file_busy); return; }
        int caret = editor.statusCaret();
        int line = state.core.lineAt(caret);
        int column = caret - state.core.lineStart(line) + 1;
        String stats = getString(R.string.document_status, state.core.getCodePointCount(), state.core.getLineCount(),
                line, column, getString(state.core.isModified() ? R.string.unsaved : R.string.saved));
        status.setText(highlight.isLimited() ? TextKeys.STYLING_TOO_LARGE + "  ·  " + stats : stats);
    }

    private boolean isPreview() {
        return state.language == LanguageId.MARKDOWN && state.viewMode == EditorViewModel.PREVIEW;
    }

    /** 源码常驻，Markdown 预览作为同屏第二块；编辑时预览按 textVersion 防抖重排。 */
    private void applyMode() {
        boolean markdown = state.language == LanguageId.MARKDOWN;
        boolean live = isPreview();
        modeGroup.setVisibility(markdown ? View.VISIBLE : View.GONE);
        preview.update(live);
        int checked = live ? R.id.mode_preview : R.id.mode_source;
        if (modeGroup.getCheckedButtonId() != checked) {
            settingMode = true;
            modeGroup.check(checked);
            settingMode = false;
        }
        if (!live && previewShown) editor.post(() -> editor.restoreScroll(state.scroll));
        previewShown = live;
    }

    private void revealSource(int offset) {
        if (state.busy || editor.isComposing()) return;
        editor.sync(false);
        int caret = state.core.clampOffset(offset);
        state.core.setSelection(caret, caret);
        editor.render(); editor.requestFocus();
        preview.scrollSource(caret);
    }

    private void showOutline() {
        final int version = state.textVersion;
        final String text = state.core.getText();
        if (TextCodec.exceedsUtf8Limit(text, TextCodec.STYLING_LIMIT_BYTES)) {
            Toast.makeText(this, TextKeys.STYLING_TOO_LARGE, Toast.LENGTH_LONG).show();
            return;
        }
        txteditor.core.text.md.MdDocument ready = preview.document(version);
        if (ready != null) {
            showHeadings(ready, version);
        } else state.outline(text, doc -> showHeadings(doc, version));
    }

    private void showHeadings(txteditor.core.text.md.MdDocument doc, int version) {
        if (isFinishing() || isDestroyed() || version != state.textVersion) return;
        java.util.List<Integer> headings = doc.headings();
        if (headings.isEmpty()) { Toast.makeText(this, TextKeys.NO_HEADINGS, Toast.LENGTH_SHORT).show(); return; }
        String[] labels = new String[headings.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = doc.headingLabel(headings.get(i));
        showDialog(new MaterialAlertDialogBuilder(this).setTitle(TextKeys.OUTLINE).setItems(labels, (dialog, item) -> {
            if (version == state.textVersion) revealSource(doc.start(headings.get(item)));
        }));
    }

    /** 切换源码 / 预览：光标、选区和滚动位置都留在核心与 state 里，回来时原样恢复。 */
    private void setMode(boolean preview) {
        if (state.busy || settingMode) return;
        if (!preview) this.preview.saveScroll();
        editor.sync(true);
        captureFields();
        state.viewMode = preview ? EditorViewModel.PREVIEW : EditorViewModel.SOURCE;
        state.edited(false);
        refresh();
        if (preview) ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(editor.getWindowToken(), 0);
        else editor.requestFocus();
    }

    private void showSearch(boolean show) {
        editor.sync(true); state.search = show;
        if (!show) {
            editor.requestFocus();
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(editor.getWindowToken(), 0);
        }
        refresh(); state.edited(false);
        if (show) pattern.requestFocus();
    }

    private void fitSearchPanel() {
        int height = root.getHeight() - root.getPaddingTop() - root.getPaddingBottom();
        if (height <= 0) return;
        int width = root.getWidth();
        int content = searchContent.getHeight();
        boolean visible = searchPanel.getVisibility() == View.VISIBLE;
        boolean landscape = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        // 全局重排会在键盘每帧动画、每次 setVisibility 后触发；尺寸和面板状态都没变就没必要再算一遍。
        if (width == fittedWidth && height == fittedHeight && content == fittedContent
                && visible == fittedVisible && landscape == fittedLandscape) return;
        fittedWidth = width; fittedHeight = height; fittedContent = content;
        fittedVisible = visible; fittedLandscape = landscape;
        float density = getResources().getDisplayMetrics().density;
        boolean compact = height < 300 * density;
        subtitle.setVisibility(compact || width < 300 * density ? View.GONE : View.VISIBLE);
        status.setVisibility(compact ? View.GONE : View.VISIBLE);
        // 预览分屏时源码仍可编辑，撤销与查找保持可用。
        boolean hideActions = compact && (landscape || height < 240 * density);
        editActions.setVisibility(hideActions ? View.GONE : View.VISIBLE);
        // A very short IME window needs the remaining height for actual text lines.
        toolbar.setVisibility(height < 160 * density ? View.GONE : View.VISIBLE);
        int toolbarHeight = Math.round((compact ? 48 : 64) * density);
        if (toolbar.getMinimumHeight() != toolbarHeight) toolbar.setMinimumHeight(toolbarHeight);
        int toolbarPadding = Math.round((compact ? 0 : 8) * density);
        if (toolbarContent.getPaddingTop() != toolbarPadding)
            toolbarContent.setPadding(toolbarContent.getPaddingLeft(), toolbarPadding, toolbarContent.getPaddingRight(), toolbarPadding);
        int vertical = Math.round((height < 200 * density ? 2 : compact ? 8 : 20) * density);
        if (editor.getPaddingTop() != vertical) editor.setPadding(editor.getPaddingLeft(), vertical, editor.getPaddingRight(), vertical);
        workspace.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        LinearLayout.LayoutParams body = (LinearLayout.LayoutParams) editor.getLayoutParams();
        int bodyWidth = landscape ? 0 : LinearLayout.LayoutParams.MATCH_PARENT;
        int bodyHeight = landscape ? LinearLayout.LayoutParams.MATCH_PARENT : 0;
        if (body.width != bodyWidth || body.height != bodyHeight) {
            body.width = bodyWidth; body.height = bodyHeight; editor.setLayoutParams(body);
        }
        LinearLayout.LayoutParams second = (LinearLayout.LayoutParams) previewView.getLayoutParams();
        if (second.width != bodyWidth || second.height != bodyHeight) {
            second.width = bodyWidth; second.height = bodyHeight; previewView.setLayoutParams(second);
        }
        int panelWidth = landscape ? Math.min(Math.round(320 * density), (int) (workspace.getWidth() * 0.45f)) : LinearLayout.LayoutParams.MATCH_PARENT;
        int panelHeight = landscape ? LinearLayout.LayoutParams.MATCH_PARENT : Math.min(content,
                Math.max(Math.round(48 * density), workspace.getHeight() - Math.round(96 * density)));
        if (panelHeight != 0 && (searchPanel.getLayoutParams().width != panelWidth || searchPanel.getLayoutParams().height != panelHeight)) {
            android.view.ViewGroup.LayoutParams params = searchPanel.getLayoutParams();
            params.width = panelWidth; params.height = panelHeight; searchPanel.setLayoutParams(params);
        }
    }

    private void captureFields() {
        state.pattern = pattern.getText().toString(); state.replacement = replacement.getText().toString();
        state.positionTop = preview.topSourceOffset();
        state.recentTop = -1;
        state.scroll = editor.getScrollY(); // 编辑区常驻，预览分屏时滚动位置照常记录
    }

    private void filesMenu(View anchor) {
        editor.sync(false);
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, R.string.new_document_item); menu.getMenu().add(0, 2, 1, R.string.open_item);
        // 最近打开按时间倒序（RecentFiles 写入时已置顶）；用 ViewModel 的内存快照，主线程不读盘。
        // 拷一份再展示：菜单展开期间若有保存完成，点击时用的仍是打开菜单那一刻的列表。
        final java.util.List<RecentFiles.Entry> recents = new java.util.ArrayList<RecentFiles.Entry>(state.recents());
        if (!recents.isEmpty()) {
            android.view.SubMenu recent = menu.getMenu().addSubMenu(0, 9, 2, TextKeys.RECENT_FILES);
            for (int i = 0; i < recents.size(); i++) recent.add(0, 100 + i, i, recents.get(i).name);
        }
        menu.getMenu().add(0, 3, 3, R.string.save_as); menu.getMenu().add(0, 4, 4, R.string.close_document);
        menu.getMenu().add(0, 10, 5, TextKeys.GO_TO_LINE);
        if (state.language == LanguageId.MARKDOWN) menu.getMenu().add(0, 11, 6, TextKeys.OUTLINE);
        menu.getMenu().add(0, 12, 7, TextKeys.LINE_NUMBERS).setCheckable(true).setChecked(editor.lineNumbers());
        menu.getMenu().add(0, 13, 8, TextKeys.TOGGLE_FOLD);
        for (EditorModel.Command command : EditorModel.Command.values()) {
            if (!command.markdownOnly() || state.language == LanguageId.MARKDOWN)
                menu.getMenu().add(0, 20 + command.ordinal(), 9, command.title);
        }
        if (editActions.getVisibility() == View.GONE) {
            if (!isPreview()) {
                menu.getMenu().add(0, 5, 5, R.string.undo).setEnabled(state.core.canUndo());
                menu.getMenu().add(0, 6, 6, R.string.redo).setEnabled(state.core.canRedo());
                menu.getMenu().add(0, 7, 7, state.search ? R.string.search_panel_close : R.string.search_panel_open);
            }
            if (state.language == LanguageId.MARKDOWN) {
                menu.getMenu().add(0, 8, 8, isPreview() ? R.string.preview_hide : R.string.preview_show);
            }
        }
        menu.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id >= 100) {
                if (id - 100 < recents.size()) { pendingUri = recents.get(id - 100).uri; guard(EditorViewModel.OPEN); }
                return true;
            }
            if (id >= 20) {
                if (editor.isComposing() || state.busy) return true;
                editor.sync(false);
                state.core.apply(EditorModel.Command.values()[id - 20]);
                editor.render(); editor.requestFocus(); captureFields(); state.edited(true); refresh(); hideMatchCount();
                return true;
            }
            switch (id) {
                case 1: newTypeDialog(); break;
                case 2: pendingUri = null; guard(EditorViewModel.OPEN); break;
                case 3: save(true); break;
                case 4: guard(EditorViewModel.EXIT); break;
                case 5: history(false); break;
                case 6: history(true); break;
                case 7: showSearch(!state.search); break;
                case 8: setMode(!isPreview()); break;
                case 10: goToLine(); break;
                case 11: showOutline(); break;
                case 12: state.lineNumbers = !state.lineNumbers; editor.setLineNumbers(state.lineNumbers); break;
                case 13:
                    if (!editor.isComposing() && !editor.toggleFold())
                        Toast.makeText(this, TextKeys.NO_FOLD, Toast.LENGTH_SHORT).show();
                    break;
                default: return false;
            }
            return true;
        });
        menu.show();
    }

    /** 新建可选类型：默认后缀与高亮语言一起定下来，选完仍走未保存确认。 */
    private void newTypeDialog() {
        LanguageId[] types = LanguageId.values();
        String[] labels = new String[types.length];
        for (int i = 0; i < types.length; i++) labels[i] = getString(R.string.new_type_item, types[i].title, types[i].defaultSuffix);
        showDialog(new MaterialAlertDialogBuilder(this).setTitle(R.string.new_document_title)
                .setItems(labels, (dialog, which) -> { newType = types[which]; guard(EditorViewModel.NEW); }));
    }

    private void history(boolean redo) {
        editor.sync(true);
        boolean changed = redo ? state.core.redo() : state.core.undo();
        hideMatchCount();
        editor.render(); captureFields(); state.edited(changed); refresh();
    }

    /** 空查找词时禁用「下一处 / 替换」，与桌面端一致；输入法的直接提交仍由 find() 兜住。 */
    private void updateFindButtons() {
        boolean ready = !state.busy && !state.pattern.isEmpty();
        findNext.setEnabled(ready);
        findPrevious.setEnabled(ready);
        replaceOne.setEnabled(ready);
        replaceAll.setEnabled(ready);
    }

    private void hideMatchCount() { matchCount.setVisibility(View.GONE); }

    private void find(boolean replace) { find(replace, false); }

    private void find(boolean replace, boolean previous) {
        if (state.busy) return;
        editor.sync(true); captureFields();
        String needle = state.pattern;
        if (needle.isEmpty()) { Toast.makeText(this, TextKeys.NEED_PATTERN, Toast.LENGTH_SHORT).show(); return; }
        try {
            int start = state.core.getSelectionStart(), end = state.core.getSelectionEnd();
            if (!replace || !state.core.getText().substring(start, end).equals(needle)) {
                start = previous ? state.core.findPrevious(needle, start) : state.core.findNext(needle, end);
                if (start < 0) {
                    showMatchCount(0);
                    return;
                }
                end = start + needle.length(); state.core.setSelection(start, end);
            }
            if (replace) state.core.replace(start, end, state.replacement);
            editor.render(); editor.requestFocus(); state.edited(replace); refresh();
            showMatchCount(state.core.countMatches(needle));
        } catch (IllegalArgumentException error) { Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show(); }
    }

    private void replaceAll() {
        if (state.busy) return;
        captureFields();
        if (state.pattern.isEmpty()) return;
        editor.sync(true);
        try {
            int count = state.core.replaceAll(state.pattern, state.replacement);
            if (count > 0) { editor.render(); state.edited(!state.pattern.equals(state.replacement)); refresh(); }
            showSearchResult(TextKeys.of(TextKeys.REPLACED_COUNT, count));
        } catch (IllegalArgumentException error) { Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show(); }
    }

    private void showMatchCount(int count) { showSearchResult(TextKeys.of(TextKeys.MATCH_COUNT, count)); }

    private void showSearchResult(String message) {
        matchCount.setText(message);
        matchCount.setVisibility(View.VISIBLE);
    }

    private void goToLine() {
        if (state.busy) return;
        editor.sync(true);
        String hint = TextKeys.of(TextKeys.LINE_RANGE, state.core.getLineCount());
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint(hint);
        input.setContentDescription(hint);
        android.widget.FrameLayout container = new android.widget.FrameLayout(this);
        int inset = Math.round(24 * getResources().getDisplayMetrics().density);
        container.setPadding(inset, 0, inset, 0);
        container.addView(input);
        androidx.appcompat.app.AlertDialog dialog = showDialog(new MaterialAlertDialogBuilder(this)
                .setTitle(TextKeys.GO_TO_LINE).setView(container)
                .setPositiveButton(TextKeys.GO_TO_LINE, null).setNegativeButton(TextKeys.CANCEL, null));
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int offset = -1;
            try { offset = state.core.lineStart(Integer.parseInt(input.getText().toString().trim())); }
            catch (NumberFormatException invalid) { /* 与越界行号使用同一范围提示。 */ }
            if (offset < 0) { input.setError(hint); return; }
            dialog.dismiss();
            state.core.setSelection(offset, offset);
            editor.render(); editor.requestFocus(); editor.bringPointIntoView(offset); captureFields();
            state.persist();
        });
    }

    private void guard(int action) {
        if (state.busy) return;
        editor.sync(true); captureFields();
        if (!state.core.isModified()) { execute(action); return; }
        showDialog(new MaterialAlertDialogBuilder(this).setTitle(TextKeys.LEAVE_TITLE)
                .setMessage(TextKeys.of(TextKeys.LEAVE_MESSAGE, state.name))
                .setPositiveButton(TextKeys.SAVE, (d, w) -> { state.afterSave = action; save(false); })
                .setNegativeButton(TextKeys.DISCARD, (d, w) -> execute(action)).setNeutralButton(TextKeys.CANCEL, null));
    }

    private void execute(int action) {
        if (action == EditorViewModel.NEW) state.newDocument(newType);
        else if (action == EditorViewModel.OPEN) {
            String uri = pendingUri; pendingUri = null;
            if (uri == null) launchPicker(false); else state.open(Uri.parse(uri));
        } else if (action == EditorViewModel.EXIT) {
            // 放弃退出后清除未保存内容；普通退到后台仍恢复草稿。
            state.newDocument(); finish();
        }
    }

    private void save(boolean asNew) {
        if (state.busy) return;
        editor.sync(true); captureFields();
        if (TextCodec.exceedsUtf8Limit(editor.getText(), TextCodec.FILE_LIMIT_BYTES)) {
            state.afterSave = EditorViewModel.NONE;
            Toast.makeText(this, TextKeys.TOO_LARGE_TO_SAVE, Toast.LENGTH_LONG).show();
            return;
        }
        if (asNew || state.uri.isEmpty()) launchPicker(true); else state.save(Uri.parse(state.uri));
    }

    private void launchPicker(boolean save) {
        Intent intent = new Intent(save ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT);
        // */* 而不是 text/plain：不少提供者给 .java/.c 的 MIME 是 application/octet-stream，
        // 用 text/plain 过滤会让这些文件在选择器里直接消失；类型改由后缀判定。
        intent.addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        if (save) intent.putExtra(Intent.EXTRA_TITLE, state.name);
        try { startActivityForResult(intent, save ? PICK_SAVE : PICK_OPEN); }
        catch (ActivityNotFoundException error) {
            state.afterSave = EditorViewModel.NONE;
            Toast.makeText(this, R.string.no_file_picker, Toast.LENGTH_LONG).show();
        }
    }

    @android.annotation.SuppressLint("WrongConstant") // Only the READ/WRITE grant bits below reach ContentResolver.
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_OPEN && request != PICK_SAVE) return;
        if (result != RESULT_OK || data == null || data.getData() == null) { state.afterSave = EditorViewModel.NONE; return; }
        Uri uri = data.getData();
        if ((data.getFlags() & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0) {
            try { getContentResolver().takePersistableUriPermission(uri,
                    data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION)); }
            catch (SecurityException ignored) { /* 临时授权仍可用，失效后提示重新选择。 */ }
        }
        if (request == PICK_OPEN) state.open(uri); else state.save(uri);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        editor.sync(true); captureFields();
        if (previewShown) this.preview.saveScroll();
        out.putBoolean("replacing", replacing);
        out.putInt("previewPos", preview.position());
        out.putString("pendingUri", pendingUri);
        out.putString("newType", newType.name());
        super.onSaveInstanceState(out);
    }

    @Override protected void onStop() {
        if (!state.busy) { editor.sync(true); captureFields(); state.rememberPosition(); state.persist(); }
        super.onStop();
    }

    @Override protected void onDestroy() {
        state.observer = null;
        if (activeDialog != null) activeDialog.dismiss();
        root.getViewTreeObserver().removeOnGlobalLayoutListener(fitLayout);
        searchPanel.removeCallbacks(fitPanel);
        editor.setCaretChanged(null);
        highlight.shutdown();
        preview.close();
        super.onDestroy();
    }
}
