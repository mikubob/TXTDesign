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
import androidx.appcompat.app.AppCompatDelegate;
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
    private static final int[] CONTROL_IDS = {R.id.save, R.id.files, R.id.search_toggle, R.id.theme_toggle, R.id.close_search,
            R.id.replace_toggle, R.id.find_next, R.id.find_previous, R.id.replace_one, R.id.replace_all,
            R.id.pattern, R.id.replacement, R.id.editor, R.id.mode_source, R.id.mode_preview};
    private EditorViewModel state;
    private EditorAppearance appearance;
    private EditorAppearance.Style editorStyle;
    private MaterialButton outlineButton, themeToggle;
    private static final String STYLE_PREF = "editorStyle";
    private static final String THEME_PREF = "themeMode";
    private String themeMode = "system";
    private boolean classicLightStatus, classicLightNavigation;
    private CoreEditText editor;
    private EditText pattern, replacement;
    private HighlightController highlight;
    private PreviewController preview;
    private View[] controls;
    private View root, searchPanel, replacePanel, searchContent, editActions, editHistory, previewView, toolbar, toolbarContent;
    private LinearLayout workspace;
    private TextView filename, status, matchCount;
    private MaterialButtonToggleGroup modeGroup;
    private MaterialButton saveButton, previewButton, replaceToggle, findNext, findPrevious, replaceOne, replaceAll;
    private LanguageId appliedLanguage = LanguageId.PLAIN;
    /** 新建文档的类型；先记下来，未保存确认走完保存后仍用这一次的选择。 */
    private LanguageId newType = LanguageId.PLAIN;
    private int renderedVersion = -1;
    private boolean settingFields, replacing, settingMode, imeVisible, splitAvailable;
    /** fitSearchPanel 上次生效的尺寸与状态；没变化就不用再改一遍布局（每次全局重排都会回调）。 */
    private int fittedWidth = -1, fittedHeight = -1, fittedContent = -1, fittedWorkspace = -1;
    private boolean fittedVisible, fittedIme;
    private String pendingUri;
    private androidx.appcompat.app.AlertDialog activeDialog;
    private final android.view.ViewTreeObserver.OnGlobalLayoutListener fitLayout = this::fitSearchPanel;
    private final Runnable fitPanel = this::fitSearchPanel;

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        themeMode = getPreferences(MODE_PRIVATE).getString(THEME_PREF, "system");
        int wantNight = nightModeFor(themeMode);
        if (AppCompatDelegate.getDefaultNightMode() != wantNight) {
            AppCompatDelegate.setDefaultNightMode(wantNight);
        }
        state = new ViewModelProvider(this, new ViewModelProvider.Factory() {
            @Override public <T extends ViewModel> T create(Class<T> type) {
                return type.cast(new EditorViewModel(getApplicationContext()));
            }
        }).get(EditorViewModel.class);
        setContentView(R.layout.main);
        root = findViewById(R.id.root);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        androidx.core.view.WindowInsetsControllerCompat barController = WindowCompat.getInsetsController(getWindow(), root);
        classicLightStatus = barController.isAppearanceLightStatusBars();
        classicLightNavigation = barController.isAppearanceLightNavigationBars();
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime() | WindowInsetsCompat.Type.displayCutout());
            imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            view.removeCallbacks(fitPanel);
            view.post(fitPanel);
            return insets;
        });
        ViewCompat.requestApplyInsets(root);
        root.getViewTreeObserver().addOnGlobalLayoutListener(fitLayout);
        editor = findViewById(R.id.editor);
        pattern = findViewById(R.id.pattern); replacement = findViewById(R.id.replacement);
        filename = findViewById(R.id.filename);
        status = findViewById(R.id.status); matchCount = findViewById(R.id.match_count);
        searchPanel = findViewById(R.id.search_panel); replacePanel = findViewById(R.id.replace_panel);
        searchContent = findViewById(R.id.search_content); editActions = findViewById(R.id.edit_actions);
        editHistory = findViewById(R.id.edit_history);
        previewView = findViewById(R.id.preview);
        toolbar = findViewById(R.id.toolbar);
        toolbarContent = findViewById(R.id.toolbar_content); workspace = findViewById(R.id.workspace);
        saveButton = findViewById(R.id.save); previewButton = findViewById(R.id.mode_preview);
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
        outlineButton = findViewById(R.id.outline);
        outlineButton.setContentDescription(TextKeys.OUTLINE);
        outlineButton.setTooltipText(TextKeys.OUTLINE);
        outlineButton.setOnClickListener(v -> showOutline());
        themeToggle = findViewById(R.id.theme_toggle);
        themeToggle.setIconResource(isNightActive() ? R.drawable.ic_sun : R.drawable.ic_moon);
        themeToggle.setOnClickListener(v -> setThemeMode(isNightActive() ? "light" : "dark"));
        appearance = new EditorAppearance(new View[] {root, toolbar, workspace, editor, previewView, editActions,
                searchPanel, status, modeGroup}, new MaterialButton[] {saveButton, findViewById(R.id.files),
                findViewById(R.id.undo), findViewById(R.id.redo), findViewById(R.id.search_toggle), themeToggle,
                outlineButton, findViewById(R.id.mode_source), previewButton, findPrevious, findNext,
                findViewById(R.id.close_search), replaceToggle, replaceOne, replaceAll},
                new com.google.android.material.textfield.TextInputLayout[] {
                        findViewById(R.id.pattern_layout), findViewById(R.id.replacement_layout)});
        applyStyle(EditorAppearance.Style.read(getPreferences(MODE_PRIVATE).getString(STYLE_PREF, null)));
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
        replaceToggle.setOnClickListener(v -> {
            if (workspace.isLaidOut()) android.transition.TransitionManager.beginDelayedTransition((android.view.ViewGroup) workspace);
            replacing = !replacing;
            fittedWidth = -1;
            refresh();
        });
        findNext.setOnClickListener(v -> find(false));
        findPrevious.setContentDescription(TextKeys.PREVIOUS_MATCH);
        findPrevious.setTooltipText(TextKeys.PREVIOUS_MATCH);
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
        outlineButton.setEnabled(!state.busy);
        updateOutlineVisibility(root.getWidth());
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
        ViewCompat.setStateDescription(filename, getString(state.core.isModified() ? R.string.unsaved : R.string.saved));
        updateDocumentStatus();
        replacePanel.setVisibility(replacing ? View.VISIBLE : View.GONE);
        replaceToggle.setText(replacing ? R.string.hide_replace : R.string.show_replace);
        replaceToggle.setIconResource(replacing ? R.drawable.ic_collapse : R.drawable.ic_expand);
        ViewCompat.setStateDescription(findViewById(R.id.search_toggle), getString(state.search ? R.string.state_expanded : R.string.state_collapsed));
        ViewCompat.setStateDescription(replaceToggle, getString(replacing ? R.string.state_expanded : R.string.state_collapsed));
        root.removeCallbacks(fitPanel);
        root.post(fitPanel);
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
        String stats = documentStats();
        status.setText(highlight.isLimited() ? TextKeys.STYLING_TOO_LARGE + "  ·  " + stats : stats);
    }

    private String documentStats() {
        int caret = editor.statusCaret();
        int line = state.core.lineAt(caret);
        int column = caret - state.core.lineStart(line) + 1;
        return getString(R.string.document_status, line, column, state.core.getCodePointCount(), state.core.getLineCount());
    }

    private boolean isPreview() {
        return state.language == LanguageId.MARKDOWN && state.viewMode == EditorViewModel.PREVIEW;
    }

    private void applyMode() {
        boolean markdown = state.language == LanguageId.MARKDOWN;
        boolean live = isPreview() && (splitAvailable || !imeVisible && !state.search);
        boolean sourceVisible = !live || splitAvailable;
        boolean sourceWasVisible = editor.getVisibility() == View.VISIBLE;
        if (sourceWasVisible && !sourceVisible && ViewCompat.isLaidOut(editor) && editor.getLayout() != null)
            rememberSourcePosition();
        editor.setVisibility(sourceVisible ? View.VISIBLE : View.GONE);
        if (sourceVisible && !sourceWasVisible) {
            int version = state.documentVersion;
            int anchor = state.positionTop, top = state.scroll;
            editor.post(() -> {
                if (version != state.documentVersion || !editor.isShown()) return;
                if (anchor > 0) preview.scrollSource(anchor);
                else editor.restoreScroll(top);
            });
        }
        modeGroup.setVisibility(markdown ? View.VISIBLE : View.GONE);
        editHistory.setVisibility(markdown && fittedWidth > 0
                && fittedWidth < 336 * getResources().getDisplayMetrics().density ? View.GONE : View.VISIBLE);
        themeToggle.setVisibility(markdown && fittedWidth > 0
                && fittedWidth < 360 * getResources().getDisplayMetrics().density ? View.GONE : View.VISIBLE);
        preview.update(live);
        searchPanel.setVisibility(state.search ? View.VISIBLE : View.GONE);
        int checked = live ? R.id.mode_preview : R.id.mode_source;
        if (modeGroup.getCheckedButtonId() != checked) {
            settingMode = true;
            modeGroup.check(checked);
            settingMode = false;
        }
    }

    private void revealSource(int offset) {
        if (state.busy || editor.isComposing()) return;
        if (editor.getVisibility() == View.GONE) setMode(false);
        editor.sync(false);
        int caret = state.core.clampOffset(offset);
        state.core.setSelection(caret, caret);
        editor.render(); editor.requestFocus();
        editor.post(() -> preview.scrollSource(caret));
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
        if (preview && !splitAvailable) state.search = false;
        state.viewMode = preview ? EditorViewModel.PREVIEW : EditorViewModel.SOURCE;
        state.edited(false);
        refresh();
        if (preview) {
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(root.getWindowToken(), 0);
        }
        else editor.requestFocus();
    }

    private void showSearch(boolean show) {
        if (show && editor.getVisibility() == View.GONE) setMode(false);
        editor.sync(true); state.search = show;
        fittedWidth = -1;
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
        int width = root.getWidth() - root.getPaddingLeft() - root.getPaddingRight();
        int content = searchContent.getHeight();
        int workspaceHeight = workspace.getHeight();
        boolean visible = state.search;
        // Insets 和工具栏都可能改变正文可用高度，定尺寸之前先等实际布局。
        if (width == fittedWidth && height == fittedHeight && content == fittedContent
                && workspaceHeight == fittedWorkspace && visible == fittedVisible && imeVisible == fittedIme) return;
        fittedWidth = width; fittedHeight = height; fittedContent = content;
        fittedWorkspace = workspaceHeight; fittedVisible = visible; fittedIme = imeVisible;
        float density = getResources().getDisplayMetrics().density;
        float fontScale = getResources().getConfiguration().fontScale;
        boolean compact = height < 300 * density;
        boolean saveIcon = width < (fontScale > 1.3f ? 360 : 300) * density;
        String saveLabel = saveIcon ? "" : getString(R.string.save);
        if (!saveLabel.contentEquals(saveButton.getText())) {
            saveButton.setText(saveLabel);
            int target = Math.round(48 * density);
            saveButton.setMinWidth(saveIcon ? target : Math.round(80 * density));
            android.view.ViewGroup.LayoutParams params = saveButton.getLayoutParams();
            params.width = saveIcon ? target : android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
            saveButton.setLayoutParams(params);
            saveButton.setIconPadding(Math.round((saveIcon ? 0 : 6) * density));
        }
        boolean tightType = width < 272 * density && fontScale > 1.3f;
        status.setVisibility(imeVisible || compact || tightType ? View.GONE : View.VISIBLE);
        boolean hideActions = imeVisible && (visible || compact) || height < 240 * density;
        editActions.setVisibility(hideActions ? View.GONE : View.VISIBLE);
        toolbar.setVisibility(height < 160 * density ? View.GONE : View.VISIBLE);
        updateOutlineVisibility(width);
        boolean compactToolbar = compact || editorStyle == EditorAppearance.Style.STUDIO || editorStyle == EditorAppearance.Style.MICA;
        int toolbarHeight = Math.round((compactToolbar ? 48 : 56) * density);
        if (toolbar.getMinimumHeight() != toolbarHeight) toolbar.setMinimumHeight(toolbarHeight);
        int toolbarPadding = Math.round((compactToolbar ? 0 : 4) * density);
        if (toolbarContent.getPaddingTop() != toolbarPadding)
            toolbarContent.setPadding(toolbarContent.getPaddingLeft(), toolbarPadding, toolbarContent.getPaddingRight(), toolbarPadding);
        int vertical = Math.round((height < 200 * density ? 2 : compact || imeVisible ? 8 : 16) * density);
        // 左内边距包含 CoreEditText 给行号保留的宽度。
        if (editor.getPaddingTop() != vertical)
            editor.setPadding(editor.getPaddingLeft(), vertical, editor.getPaddingRight(), vertical);
        com.google.android.material.textfield.TextInputLayout patternLayout = findViewById(R.id.pattern_layout);
        int clear = width < 272 * density ? com.google.android.material.textfield.TextInputLayout.END_ICON_NONE
                : com.google.android.material.textfield.TextInputLayout.END_ICON_CLEAR_TEXT;
        if (patternLayout.getEndIconMode() != clear) patternLayout.setEndIconMode(clear);

        boolean canSplit = width >= (visible ? 960 : 640) * density && height >= 350 * density && !imeVisible;
        boolean dockSearch = visible && width >= 560 * density && (canSplit || width > height);
        boolean horizontalWorkspace = canSplit || dockSearch;
        workspace.setOrientation(horizontalWorkspace ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        int bodyWidth = horizontalWorkspace ? 0 : LinearLayout.LayoutParams.MATCH_PARENT;
        int bodyHeight = horizontalWorkspace ? LinearLayout.LayoutParams.MATCH_PARENT : 0;
        for (View pane : new View[] {editor, previewView}) {
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) pane.getLayoutParams();
            int divider = canSplit && pane == previewView && editorStyle != EditorAppearance.Style.CLASSIC
                    ? Math.round((editorStyle == EditorAppearance.Style.STUDIO ? 3 : 1) * density) : 0;
            if (params.width != bodyWidth || params.height != bodyHeight || params.getMarginStart() != divider) {
                params.width = bodyWidth; params.height = bodyHeight; params.setMarginStart(divider);
                pane.setLayoutParams(params);
            }
        }
        int panelWidth = dockSearch ? Math.min(Math.round(320 * density), (int) (width * 0.45f)) : LinearLayout.LayoutParams.MATCH_PARENT;
        int sourceHeight = Math.max(Math.round((imeVisible && fontScale > 1.3f ? 124 : 104) * density),
                2 * editor.getLineHeight() + editor.getTotalPaddingTop() + editor.getTotalPaddingBottom());
        int panelHeight;
        if (dockSearch) {
            panelHeight = LinearLayout.LayoutParams.MATCH_PARENT;
        } else if (!visible || workspaceHeight <= 0) {
            panelHeight = LinearLayout.LayoutParams.WRAP_CONTENT;
        } else {
            // 始终按实际宽度测量查找内容真实高度，避免初次展开或键盘弹起时把高度锁死在 48dp 导致按钮/输入框截断。
            searchContent.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            int desiredContent = searchContent.getMeasuredHeight();
            fittedContent = desiredContent;
            int maxPanelHeight = Math.max(Math.round(56 * density), workspaceHeight - sourceHeight);
            panelHeight = (desiredContent <= 0 || desiredContent <= maxPanelHeight)
                    ? LinearLayout.LayoutParams.WRAP_CONTENT : maxPanelHeight;
        }
        if (searchPanel.getLayoutParams().width != panelWidth || searchPanel.getLayoutParams().height != panelHeight) {
            android.view.ViewGroup.LayoutParams params = searchPanel.getLayoutParams();
            params.width = panelWidth; params.height = panelHeight; searchPanel.setLayoutParams(params);
        }
        if (splitAvailable != canSplit) {
            splitAvailable = canSplit;
            previewButton.setText(canSplit ? R.string.mode_split : R.string.mode_preview);
            previewButton.setContentDescription(getString(canSplit ? R.string.mode_split_description : R.string.mode_preview_description));
        }
        applyMode();
    }

    private void rememberSourcePosition() {
        state.positionTop = preview.topSourceOffset();
        state.scroll = editor.getScrollY();
    }

    private void captureFields() {
        state.pattern = pattern.getText().toString(); state.replacement = replacement.getText().toString();
        if (editor.getVisibility() == View.VISIBLE) rememberSourcePosition();
        state.recentTop = -1;
    }

    private void applyStyle(EditorAppearance.Style style) {
        boolean animate = editorStyle != null && editorStyle != style && workspace.isLaidOut();
        editorStyle = style;
        appearance.apply(style);
        if (animate) {
            workspace.setAlpha(0.84f);
            workspace.animate().alpha(1f).setDuration(150).start();
        }
        boolean light = (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                != android.content.res.Configuration.UI_MODE_NIGHT_YES;
        androidx.core.view.WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(getWindow(), root);
        bars.setAppearanceLightStatusBars(style == EditorAppearance.Style.CLASSIC ? classicLightStatus : light);
        bars.setAppearanceLightNavigationBars(style == EditorAppearance.Style.CLASSIC ? classicLightNavigation : light);
        preview.setSerif(style.serif());
        LinearLayout layout = (LinearLayout) root;
        int target = style == EditorAppearance.Style.STUDIO ? 1 : 2;
        if (layout.indexOfChild(editActions) != target) {
            layout.removeView(editActions);
            layout.addView(editActions, target);
        }
        filename.setTypeface(style.serif() ? android.graphics.Typeface.SERIF : android.graphics.Typeface.DEFAULT,
                android.graphics.Typeface.BOLD);
        updateOutlineVisibility(root.getWidth());
        fittedWidth = -1;
        root.post(fitPanel);
    }

    private void updateOutlineVisibility(int width) {
        float density = getResources().getDisplayMetrics().density;
        float fontScale = getResources().getConfiguration().fontScale;
        boolean visible = editorStyle == EditorAppearance.Style.STICKY && state.language == LanguageId.MARKDOWN
                && width >= (fontScale > 1.3f ? 400 : 320) * density;
        outlineButton.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private boolean isNightActive() {
        return (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    private static int nightModeFor(String mode) {
        if ("light".equals(mode)) return AppCompatDelegate.MODE_NIGHT_NO;
        if ("dark".equals(mode)) return AppCompatDelegate.MODE_NIGHT_YES;
        return AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
    }

    private void setThemeMode(String mode) {
        themeMode = mode;
        getPreferences(MODE_PRIVATE).edit().putString(THEME_PREF, mode).apply();
        AppCompatDelegate.setDefaultNightMode(nightModeFor(mode));
    }

    private void chooseThemeMode() {
        final String[] modes = {"system", "light", "dark"};
        String[] labels = {getString(R.string.theme_system), getString(R.string.theme_light), getString(R.string.theme_dark)};
        int selected = "light".equals(themeMode) ? 1 : "dark".equals(themeMode) ? 2 : 0;
        showDialog(new MaterialAlertDialogBuilder(this).setTitle(R.string.theme_mode)
                .setSingleChoiceItems(labels, selected, (dialog, index) -> {
                    dialog.dismiss();
                    if (!modes[index].equals(themeMode)) setThemeMode(modes[index]);
                })
                .setNegativeButton(android.R.string.cancel, null));
    }

    private void chooseStyle() {
        EditorAppearance.Style[] styles = EditorAppearance.Style.values();
        String[] titles = new String[styles.length];
        for (int i = 0; i < styles.length; i++) titles[i] = styles[i].title;
        showDialog(new MaterialAlertDialogBuilder(this).setTitle(TextKeys.UI_STYLE)
                .setSingleChoiceItems(titles, editorStyle.ordinal(), (dialog, index) -> {
                    if (styles[index] != editorStyle) {
                        applyStyle(styles[index]);
                        getPreferences(MODE_PRIVATE).edit().putString(STYLE_PREF, editorStyle.name()).apply();
                    }
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null));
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
        menu.getMenu().add(0, 14, 8, R.string.document_info);
        menu.getMenu().add(0, 15, 8, TextKeys.UI_STYLE);
        menu.getMenu().add(0, 16, 8, R.string.theme_mode);
        if (editActions.getVisibility() == View.GONE || editHistory.getVisibility() == View.GONE) {
            if (editor.getVisibility() == View.VISIBLE) {
                menu.getMenu().add(0, 5, 5, R.string.undo).setEnabled(state.core.canUndo());
                menu.getMenu().add(0, 6, 6, R.string.redo).setEnabled(state.core.canRedo());
            }
        }
        if (editActions.getVisibility() == View.GONE) {
            menu.getMenu().add(0, 7, 7, state.search ? R.string.search_panel_close : R.string.search_panel_open);
            if (state.language == LanguageId.MARKDOWN) menu.getMenu().add(0, 8, 8,
                    previewView.getVisibility() == View.VISIBLE ? R.string.mode_source : splitAvailable ? R.string.mode_split : R.string.preview_show);
        }
        menu.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id >= 100) {
                if (id - 100 < recents.size()) { pendingUri = recents.get(id - 100).uri; guard(EditorViewModel.OPEN); }
                return true;
            }
            if (id >= 20) {
                if (editor.isComposing() || state.busy) return true;
                if (editor.getVisibility() == View.GONE) setMode(false);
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
                case 8: setMode(previewView.getVisibility() != View.VISIBLE); break;
                case 10: goToLine(); break;
                case 11: showOutline(); break;
                case 12: state.lineNumbers = !state.lineNumbers; editor.setLineNumbers(state.lineNumbers); break;
                case 15: chooseStyle(); break;
                case 16: chooseThemeMode(); break;
                case 14:
                    showDialog(new MaterialAlertDialogBuilder(this).setTitle(R.string.document_info)
                            .setMessage(state.name + "\n" + state.language.title + "\n" + documentStats()
                                    + (state.uri.isEmpty() ? "" : "\n" + state.uri))
                            .setPositiveButton(android.R.string.ok, null));
                    break;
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

    private void hideMatchCount() { matchCount.setText(""); }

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
            int matchStart = state.core.getSelectionStart(), matchEnd = state.core.getSelectionEnd();
            int version = state.documentVersion;
            editor.post(() -> {
                android.text.Layout layout = editor.getLayout();
                if (layout == null || version != state.documentVersion || state.core.getSelectionStart() != matchStart
                        || state.core.getSelectionEnd() != matchEnd) return;
                int first = layout.getLineForOffset(matchStart);
                int last = layout.getLineForOffset(Math.max(matchStart, matchEnd - 1));
                int top = layout.getLineTop(first), bottom = layout.getLineBottom(last);
                int scroll = editor.getScrollY();
                int height = editor.getHeight() - editor.getTotalPaddingTop() - editor.getTotalPaddingBottom();
                if (top < scroll || bottom > scroll + height) editor.restoreScroll(top);
            });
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
            revealSource(offset);
            editor.post(() -> { captureFields(); state.persist(); });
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
        preview.saveScroll();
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
        root.removeCallbacks(fitPanel);
        editor.setCaretChanged(null);
        highlight.shutdown();
        preview.close();
        super.onDestroy();
    }
}
