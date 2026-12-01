package txteditor.windows;

import txteditor.core.EditorModel;
import txteditor.core.SessionSnapshot;
import txteditor.core.TextKeys;
import txteditor.core.text.LanguageId;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.util.UIScale;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.text.Element;
import javax.swing.text.JTextComponent;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.dnd.*;
import java.awt.event.*;
import java.io.File;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import static txteditor.windows.EditorIcon.Kind.*;

public final class EditorWindow extends JFrame {
    private static Properties cachedPrefs;
    final EditorModel model = new EditorModel();
    /**
     * JTextPane 默认不折行；视口宽度跟随即恢复原来 setLineWrap(true) 的效果。
     * shortcut: 折行按字符而非单词（JTextPane 没有 setWrapStyleWord），等有人抱怨断词再写 View。
     */
    final JTextPane area = new JTextPane() {
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
    };
    final MarkdownPreview preview = new MarkdownPreview();
    final JTextField query;
    final JTextField replacement;
    final JLabel status = new JLabel(" ");
    final SearchBar searchPanel;
    LanguageId language = LanguageId.PLAIN;
    boolean previewMode;
    /** 只读提示常驻在状态栏，包内可见供测试断言。 */
    final JLabel savedState = new JLabel();
    private final JLabel position = new JLabel();
    private final StyleChrome.StyledButton zoomLabel = new StyleChrome.StyledButton("100%", StyleChrome.Role.PILL);
    private final Map<LanguageId, JRadioButtonMenuItem> languageItems = new EnumMap<LanguageId, JRadioButtonMenuItem>(LanguageId.class);
    private final RecentFiles recentFiles = new RecentFiles(path -> leave(() -> openPath(path)));
    private final Properties prefs;
    private final Timer sessionTimer = new Timer(700, event -> persistSession());
    /** 草稿落盘单独一条后台线程：SafeFiles.write 的 force(true) 在 EDT 上会把界面卡住。 */
    private final java.util.concurrent.ExecutorService draftWriter = java.util.concurrent.Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "txteditor-draft");
        thread.setDaemon(true);
        return thread;
    });
    /** 编辑时防抖重排预览；每次 render 都要重建整篇文档，逐键重排会卡输入。 */
    private final Timer previewTimer = new Timer(180, event -> renderPreview());
    final JPanel documentTop = surface(new JPanel(new BorderLayout()));
    final JPanel searchDock = surface(new JPanel(new BorderLayout()));
    final EditorBinding binding;
    private final JScrollPane scroll, previewScroll;
    private final JSplitPane split;
    private final List<Action> actions = new ArrayList<Action>();
    private final List<JComponent> searchControls = new ArrayList<JComponent>();
    private Action undoAction, redoAction, nextAction, previousAction, replaceAction, replaceAllAction, zoomInAction, zoomOutAction, previewAction;
    private Action saveAction, foldAction, outlineAction;
    private final List<Action> editCommands = new ArrayList<Action>();
    private final List<Action> markdownCommands = new ArrayList<Action>();
    private StyleChrome.StyledToggleButton previewToggle;
    private JRadioButtonMenuItem themeSystem, themeLight, themeDark;
    private JButton searchToggle;
    private JPanel shell, document, footer;
    StyleChrome.ToolbarPanel toolbar;
    private JButton outlineButton, toolbarSave;
    private StyleChrome.StyledButton stylePickerButton, themeToggleButton;
    private final List<StyleChrome.StyledButton> styledButtons = new ArrayList<StyleChrome.StyledButton>();
    private final java.util.EnumMap<EditorTheme.Style, JRadioButtonMenuItem> styleItems =
            new java.util.EnumMap<EditorTheme.Style, JRadioButtonMenuItem>(EditorTheme.Style.class);
    private EditorTheme.Style editorStyle;
    private boolean singlePreview;
    private int sourceTopBeforePreview;
    private Path file;
    private boolean busy, checkingSystemTheme;
    boolean readOnly;
    private boolean restored;
    private boolean docked;
    private int zoom = 100;
    private String previewSource;
    private boolean previewStale, syncingScroll;
    private boolean showLineNumbers;
    private int foldedHead = -1, foldedClose = -1;
    private final LineNumberGutter gutter = new LineNumberGutter(model, area);
    private long fileModified;
    private long fileSize;
    private String themeMode;
    /** 文本每次变化 +1：查找匹配数等 O(N) 结果靠它判断能不能复用。 */
    private int editVersion;
    private String countedPattern;
    private int countedVersion = -1, countedValue;

    public EditorWindow() {
        super("文本编辑器");
        setIconImages(AppIcon.windowIcons());
        prefs = preferences();
        editorStyle = EditorTheme.Style.read(prefs.getProperty("editorStyle"));
        themeMode = prefs.getProperty("theme", "system");
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setSize(UIScale.scale(new Dimension(1080, 780)));
        setMinimumSize(UIScale.scale(new Dimension(720, 520)));
        Rectangle saved = savedBounds();
        if (saved == null) { setLocationByPlatform(true); setLocationRelativeTo(null); }
        else { setSize(saved.width, saved.height); setLocation(saved.x, saved.y); }
        area.setFont(javax.swing.text.StyleContext.getDefaultStyleContext()
                .getFont("Microsoft YaHei UI", Font.PLAIN, 18).deriveFont(UIScale.scale(18f)));
        // JTextPane 没有 setMargin；边框留白等效，BasicTextUI 用 getInsets() 排版正文。
        area.setBorder(scaledBorder(22, 26, 22, 26));
        area.getAccessibleContext().setAccessibleName("纯文本编辑区");
        area.setEditorKit(new FoldingEditorKit());
        binding = new EditorBinding(area, model, this::documentChanged, this::caretChanged, this::showError);
        area.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { sourceChanged(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { sourceChanged(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { }
        });
        area.addPropertyChangeListener(SyntaxPainter.LIMITED, event -> updateState());
        JMenuBar menus = new JMenuBar();
        JMenu files = new JMenu("文件"); files.setMnemonic(KeyEvent.VK_F);
        // 新建先选类型：决定默认后缀与高亮语言，Ctrl+N 仍直接建纯文本。
        JMenu newFile = new JMenu("新建");
        for (final LanguageId type : LanguageId.values())
            addAction(newFile, type.title + "（" + type.defaultSuffix + "）",
                    type == LanguageId.PLAIN ? "control N" : null, () -> leave(() -> newDocument(type)));
        files.add(newFile);
        Action newAction = (Action) newFile.getItem(0).getAction();
        Action openAction = addAction(files, "打开…", "control O", () -> leave(this::chooseOpen));
        files.add(recentFiles.menu);
        saveAction = addAction(files, "保存", "control S", () -> save(false, () -> { }));
        addAction(files, "另存为…", "control shift S", () -> save(true, () -> { }));
        addAction(files, "文件信息…", null, this::showFileInfo);
        files.addSeparator(); addAction(files, "退出", "alt F4", () -> leave(this::shutdown));
        JMenu edit = new JMenu("编辑"); edit.setMnemonic(KeyEvent.VK_E);
        undoAction = addAction(edit, "撤销", "control Z", () -> { binding.finishInput(); model.undo(); binding.refresh(); area.requestFocusInWindow(); });
        redoAction = addAction(edit, "重做", "control Y", () -> { binding.finishInput(); model.redo(); binding.refresh(); area.requestFocusInWindow(); });
        edit.addSeparator();
        editCommands.add(addAction(edit, "剪切", "control X", () -> focusedText().cut()));
        addAction(edit, "复制", "control C", () -> focusedText().copy());
        editCommands.add(addAction(edit, "粘贴", "control V", () -> focusedText().paste()));
        addAction(edit, "全选", "control A", () -> focusedText().selectAll());
        edit.addSeparator();
        for (EditorModel.Command command : EditorModel.Command.values()) {
            List<Action> commands = command.markdownOnly() ? markdownCommands : editCommands;
            commands.add(addAction(edit, command.title, null, () -> runEdit(command)));
        }
        JMenu searchMenu = new JMenu("查找");
        Action showFind = addAction(searchMenu, "查找…", "control F", () -> showSearch(false));
        nextAction = addAction(searchMenu, "下一处", "F3", this::find);
        previousAction = addAction(searchMenu, TextKeys.PREVIOUS_MATCH, "shift F3", () -> find(true));
        addAction(searchMenu, TextKeys.GO_TO_LINE + "…", "control G", this::goToLine);
        addAction(searchMenu, "替换…", "control H", () -> showSearch(true));
        replaceAction = action("替换当前", null, this::replaceCurrent);
        replaceAllAction = addAction(searchMenu, TextKeys.REPLACE_ALL, null, this::replaceAll);
        Action closeSearch = action("关闭查找", "ESCAPE", this::closeSearch);
        JMenu view = new JMenu("视图");
        ButtonGroup modes = new ButtonGroup();
        themeSystem = themeItem(view, modes, "跟随系统", "system");
        themeLight = themeItem(view, modes, "浅色", "light");
        themeDark = themeItem(view, modes, "深色", "dark");
        JMenu styles = new JMenu(TextKeys.UI_STYLE);
        ButtonGroup styleGroup = new ButtonGroup();
        for (EditorTheme.Style style : EditorTheme.Style.values()) {
            JRadioButtonMenuItem item = new JRadioButtonMenuItem(style.title);
            item.addActionListener(event -> { if (!busy && style != editorStyle) {
                editorStyle = style;
                setTheme(themeMode, FlatLaf.isLafDark(), true);
            } });
            styleGroup.add(item);
            styles.add(item);
            styleItems.put(style, item);
        }
        view.add(styles);
        view.addSeparator();
        zoomInAction = addAction(view, "放大", "control EQUALS", () -> setZoom(zoom + 10));
        zoomOutAction = addAction(view, "缩小", "control MINUS", () -> setZoom(zoom - 10));
        Action resetZoom = addAction(view, "重置缩放", "control 0", () -> setZoom(100));
        bindShortcut(zoomInAction, "control ADD");
        bindShortcut(zoomOutAction, "control SUBTRACT");
        bindShortcut(resetZoom, "control NUMPAD0");
        view.addSeparator();
        previewAction = addAction(view, "预览 Markdown", "control E", () -> setPreview(!previewMode));
        JCheckBoxMenuItem numbers = new JCheckBoxMenuItem(TextKeys.LINE_NUMBERS);
        numbers.addActionListener(e -> setLineNumbers(numbers.isSelected()));
        view.add(numbers);
        foldAction = addAction(view, TextKeys.TOGGLE_FOLD, null, this::toggleFold);
        outlineAction = addAction(view, TextKeys.OUTLINE, null, this::showOutline);
        view.addSeparator();
        JMenu languageMenu = new JMenu("语言");
        ButtonGroup languageGroup = new ButtonGroup();
        for (LanguageId id : LanguageId.values()) {
            JRadioButtonMenuItem item = new JRadioButtonMenuItem(id.title);
            item.setSelected(id == language);
            item.addActionListener(event -> { if (!busy) adoptLanguage(id); });
            languageGroup.add(item); languageMenu.add(item);
            languageItems.put(id, item);
        }
        view.add(languageMenu);
        menus.add(files); menus.add(edit); menus.add(searchMenu); menus.add(view); setJMenuBar(menus);

        shell = new JPanel(new BorderLayout(0, UIScale.scale(5)));
        shell.setBorder(scaledBorder(4, 10, 5, 10));
        toolbar = new StyleChrome.ToolbarPanel();
        StyleChrome.StyledButton newButton = styledButton(newAction, NEW, false, StyleChrome.Role.GHOST);
        // 工具栏放不下类型后缀，按钮与无障碍名称统一叫「新建」。
        newButton.setText("新建"); newButton.getAccessibleContext().setAccessibleName("新建");
        toolbar.add(newButton); toolbar.add(Box.createHorizontalStrut(UIScale.scale(4)));
        StyleChrome.StyledButton open = styledButton(openAction, OPEN, false, StyleChrome.Role.GHOST)
                .position(StyleChrome.Position.LEFT);
        open.setText("打开");
        toolbar.add(open);
        StyleChrome.StyledButton recent = new StyleChrome.StyledButton("", StyleChrome.Role.ICON)
                .position(StyleChrome.Position.RIGHT);
        recent.setIcon(new EditorIcon(CHEVRON_DOWN, 13));
        recent.setToolTipText(TextKeys.RECENT_FILES);
        recent.getAccessibleContext().setAccessibleName(TextKeys.RECENT_FILES);
        styledButtons.add(recent);
        searchControls.add(recent);
        recent.addActionListener(e -> {
            SwingUtilities.updateComponentTreeUI(recentFiles.popup);
            recentFiles.popup.show(recent, -open.getWidth(), recent.getHeight());
        });
        toolbar.add(recent); toolbar.add(Box.createHorizontalStrut(UIScale.scale(8)));
        StyleChrome.StyledButton save = styledButton(saveAction, SAVE, false, StyleChrome.Role.PRIMARY);
        toolbarSave = save;
        toolbar.add(save); toolbar.add(Box.createHorizontalStrut(UIScale.scale(10)));
        JSeparator separator = new JSeparator(SwingConstants.VERTICAL);
        separator.setAlignmentY(Component.CENTER_ALIGNMENT);
        separator.setPreferredSize(UIScale.scale(new Dimension(3, 20)));
        separator.setMaximumSize(UIScale.scale(new Dimension(3, 20))); toolbar.add(separator);
        toolbar.add(Box.createHorizontalStrut(UIScale.scale(10)));
        toolbar.add(styledButton(undoAction, UNDO, true, StyleChrome.Role.ICON).position(StyleChrome.Position.LEFT));
        toolbar.add(styledButton(redoAction, REDO, true, StyleChrome.Role.ICON).position(StyleChrome.Position.RIGHT));
        toolbar.add(Box.createHorizontalGlue());

        StyleChrome.StyledButton searchButton = styledButton(showFind, SEARCH, false, StyleChrome.Role.GHOST);
        searchButton.setText("查找");
        searchButton.getAccessibleContext().setAccessibleName(searchButton.getText());
        searchButton.setToolTipText("查找（Ctrl+F）");
        searchToggle = searchButton;
        toolbar.add(searchButton);
        toolbar.add(Box.createHorizontalStrut(UIScale.scale(4)));
        StyleChrome.StyledButton outlineBtn = styledButton(outlineAction, OUTLINE, false, StyleChrome.Role.GHOST);
        outlineButton = outlineBtn;
        toolbar.add(outlineBtn);
        toolbar.add(Box.createHorizontalStrut(UIScale.scale(4)));
        previewToggle = new StyleChrome.StyledToggleButton(previewAction);
        previewToggle.setText("预览");
        previewToggle.setToolTipText("预览 Markdown（Ctrl+E）");
        previewToggle.getAccessibleContext().setAccessibleName("预览 Markdown");
        previewToggle.getAccessibleContext().setAccessibleDescription("在源码与 Markdown 预览之间切换");
        toolbar.add(previewToggle);
        toolbar.add(Box.createHorizontalStrut(UIScale.scale(8)));
        JSeparator rightSep = new JSeparator(SwingConstants.VERTICAL);
        rightSep.setAlignmentY(Component.CENTER_ALIGNMENT);
        rightSep.setPreferredSize(UIScale.scale(new Dimension(3, 20)));
        rightSep.setMaximumSize(UIScale.scale(new Dimension(3, 20))); toolbar.add(rightSep);
        toolbar.add(Box.createHorizontalStrut(UIScale.scale(8)));

        // 快捷界面风格选择器（带色卡圆点，点一下直达全部八款风格）
        stylePickerButton = new StyleChrome.StyledButton(editorStyle.title, StyleChrome.Role.PILL);
        stylePickerButton.setToolTipText(TextKeys.UI_STYLE);
        stylePickerButton.getAccessibleContext().setAccessibleName(TextKeys.UI_STYLE);
        stylePickerButton.addActionListener(e -> showStylePicker());
        styledButtons.add(stylePickerButton);
        searchControls.add(stylePickerButton);
        toolbar.add(stylePickerButton);
        toolbar.add(Box.createHorizontalStrut(UIScale.scale(4)));

        // 一键明暗切换按钮
        themeToggleButton = new StyleChrome.StyledButton("", StyleChrome.Role.ICON);
        themeToggleButton.setToolTipText("切换浅色 / 深色主题");
        themeToggleButton.getAccessibleContext().setAccessibleName("切换深浅主题");
        themeToggleButton.addActionListener(e -> { if (!busy) setTheme(FlatLaf.isLafDark() ? "light" : "dark"); });
        styledButtons.add(themeToggleButton);
        searchControls.add(themeToggleButton);
        toolbar.add(themeToggleButton);
        shell.add(toolbar, BorderLayout.NORTH);

        document = surface(new JPanel(new BorderLayout()));
        StyleChrome.StyledButton previous = styledButton(previousAction, null, true, StyleChrome.Role.COMPACT)
                .position(StyleChrome.Position.LEFT); previous.setText("↑");
        StyleChrome.StyledButton next = styledButton(nextAction, null, true, StyleChrome.Role.COMPACT)
                .position(StyleChrome.Position.RIGHT); next.setText("↓");
        StyleChrome.StyledButton toggleReplace = styledButton(action("展开或收起替换", null,
                this::toggleReplace), null, false, StyleChrome.Role.COMPACT);
        toggleReplace.setText("替换");
        searchPanel = new SearchBar(previous, next, styledButton(closeSearch, CLOSE, true, StyleChrome.Role.COMPACT),
                toggleReplace, styledButton(replaceAction, null, false, StyleChrome.Role.COMPACT),
                styledButton(replaceAllAction, null, false, StyleChrome.Role.COMPACT));
        query = searchPanel.query;
        replacement = searchPanel.replacement;
        documentTop.add(searchPanel, BorderLayout.CENTER);
        document.add(documentTop, BorderLayout.NORTH);
        scroll = new JScrollPane(area) {
            @Override protected void processMouseWheelEvent(MouseWheelEvent event) {
                if (event.isControlDown()) { setZoom(zoom - event.getWheelRotation() * 10); event.consume(); }
                else super.processMouseWheelEvent(event);
            }
        };
        scroll.setBorder(BorderFactory.createEmptyBorder());
        // 滚动时补色：SyntaxPainter 自己判断可视区是否已覆盖，重复调用是廉价的。
        scroll.getVerticalScrollBar().addAdjustmentListener(event -> binding.painter.schedule());
        JScrollPane previewScroll = new JScrollPane(preview.pane()) {
            @Override protected void processMouseWheelEvent(MouseWheelEvent event) {
                if (event.isControlDown()) { setZoom(zoom - event.getWheelRotation() * 10); event.consume(); }
                else super.processMouseWheelEvent(event);
            }
        };
        previewScroll.setBorder(BorderFactory.createEmptyBorder());
        previewScroll.getVerticalScrollBar().setUnitIncrement(UIScale.scale(24));
        // 预览固定占右侧一块（可拖动分隔条调整），窗口变大时多出的宽度留给源码。
        previewScroll.setPreferredSize(new Dimension(UIScale.scale(384), 0));
        scroll.setMinimumSize(UIScale.scale(new Dimension(372, 0)));
        previewScroll.setMinimumSize(UIScale.scale(new Dimension(364, 0)));
        this.previewScroll = previewScroll;
        scroll.getVerticalScrollBar().addAdjustmentListener(e -> syncPreviewScroll(true));
        previewScroll.getVerticalScrollBar().addAdjustmentListener(e -> syncPreviewScroll(false));
        JPopupMenu previewMenu = new JPopupMenu();
        JMenuItem locate = new JMenuItem(TextKeys.GO_TO_SOURCE);
        locate.addActionListener(e -> {
            int block = preview.blockAt(preview.pane().getCaretPosition());
            if (!previewStale && block >= 0) revealSource(preview.document().start(block));
        });
        previewMenu.add(locate);
        preview.pane().setComponentPopupMenu(previewMenu);
        preview.pane().addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() != 2 || !SwingUtilities.isLeftMouseButton(e) || previewStale) return;
                int block = preview.blockAt(preview.pane().viewToModel(e.getPoint()));
                if (block >= 0) revealSource(preview.document().start(block));
            }
        });
        // 复用同一个源码和预览控件，切换布局时保留各自的文档与滚动条。
        split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, scroll, null);
        split.setBorder(BorderFactory.createEmptyBorder());
        split.setDividerSize(0);
        split.setResizeWeight(0);
        split.setContinuousLayout(true);
        JPanel body = new JPanel(new BorderLayout());
        body.add(split, BorderLayout.CENTER); body.add(searchDock, BorderLayout.EAST);
        document.add(body, BorderLayout.CENTER); shell.add(document, BorderLayout.CENTER);
        footer = new JPanel(new BorderLayout(UIScale.scale(8), 0));
        status.setToolTipText("文件 → 文件信息");
        footer.add(muted(position), BorderLayout.WEST);
        footer.add(muted(status), BorderLayout.CENTER);
        JPanel zoomControls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        zoomControls.setOpaque(false);
        savedState.setBorder(scaledBorder(0, 0, 0, 8));
        zoomControls.add(muted(savedState));
        StyleChrome.StyledButton minus = styledButton(zoomOutAction, null, true, StyleChrome.Role.PILL)
                .position(StyleChrome.Position.LEFT);
        minus.setText("−"); zoomControls.add(minus);
        zoomLabel.setAction(resetZoom); zoomLabel.setText("100%"); zoomLabel.setToolTipText("重置缩放（Ctrl+0）");
        zoomLabel.getAccessibleContext().setAccessibleName("重置编辑区缩放");
        zoomLabel.position(StyleChrome.Position.MIDDLE);
        styledButtons.add(zoomLabel); zoomControls.add(zoomLabel);
        StyleChrome.StyledButton plus = styledButton(zoomInAction, null, true, StyleChrome.Role.PILL)
                .position(StyleChrome.Position.RIGHT);
        plus.setText("+"); zoomControls.add(plus);
        footer.add(zoomControls, BorderLayout.EAST); shell.add(footer, BorderLayout.SOUTH);
        setContentPane(shell);
        query.addActionListener(e -> find()); replacement.addActionListener(e -> replaceCurrent());
        searchControls.add(query); searchControls.add(replacement);
        query.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { searchChanged(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { searchChanged(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { searchChanged(); }
        });
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { leave(EditorWindow.this::shutdown); }
            @Override public void windowDeactivated(WindowEvent e) { if (!busy) persistSession(); }
        });
        addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent event) { layoutWorkspace(); }
        });
        installDropTarget();
        recentFiles.load(prefs);
        setZoom(zoomOf(prefs));
        layoutWorkspace();
        restoreSession();
        applyTheme();
        updateState();
        sessionTimer.setRepeats(false);
        // 系统主题只在窗口重新获得焦点时比对；常驻轮询会让 reg 子进程每秒起一次。
        addWindowFocusListener(new WindowAdapter() {
            @Override public void windowGainedFocus(WindowEvent event) { followSystemTheme(); }
        });
    }

    @Override public void dispose() {
        sessionTimer.stop();
        previewTimer.stop();
        binding.painter.dispose();
        preview.dispose();
        draftWriter.shutdownNow(); // daemon 线程：正常退出已由 shutdown() 等写完，这里只防止调试/测试残留
        super.dispose();
    }

    /** 首帧前完成主题安装，避免先白后黑。 */
    static void installSavedTheme() {
        Properties saved = preferences();
        EditorTheme.install(isDark(saved.getProperty("theme", "system")), EditorTheme.Style.read(saved.getProperty("editorStyle")));
    }

    private static synchronized Properties preferences() {
        if (cachedPrefs == null) cachedPrefs = EditorStore.loadPrefs();
        return cachedPrefs;
    }

    private static boolean isDark(String mode) {
        return "dark".equals(mode) || "system".equals(mode) && Boolean.TRUE.equals(EditorTheme.systemIsDark());
    }

    private static int zoomOf(Properties prefs) {
        try { return Math.max(70, Math.min(200, Integer.parseInt(prefs.getProperty("zoom", "100")))); }
        catch (RuntimeException invalid) { return 100; }
    }

    private Rectangle savedBounds() {
        String value = prefs.getProperty("bounds");
        if (value == null) return null;
        String[] parts = value.split(",");
        if (parts.length != 4) return null;
        try {
            Rectangle bounds = new Rectangle(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                    Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
            if (bounds.width < 400 || bounds.height < 300) return null;
            Rectangle centre = new Rectangle(bounds.x + bounds.width / 2, bounds.y + bounds.height / 2, 1, 1);
            for (GraphicsDevice screen : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices())
                if (screen.getDefaultConfiguration().getBounds().intersects(centre)) return bounds;
        } catch (RuntimeException invalid) {
            return null;
        }
        return null; // 还原点落在已拔掉的显示器，回落主屏居中
    }

    private Action addAction(JMenu menu, String name, String key, Runnable operation) {
        Action action = action(name, key, operation); menu.add(action); return action;
    }

    private Action action(String name, String key, Runnable operation) {
        Action action = new AbstractAction(name) { public void actionPerformed(ActionEvent event) { if (!busy) operation.run(); } };
        if (key != null) {
            action.putValue(Action.ACCELERATOR_KEY, KeyStroke.getKeyStroke(key));
            bindShortcut(action, key);
        }
        actions.add(action); return action;
    }

    private void bindShortcut(Action action, String key) {
        KeyStroke stroke = KeyStroke.getKeyStroke(key);
        Object name = action.getValue(Action.NAME);
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(stroke, name);
        getRootPane().getActionMap().put(name, action);
        area.getInputMap().put(stroke, name);
        area.getActionMap().put(name, action);
    }

    private JRadioButtonMenuItem themeItem(JMenu menu, ButtonGroup group, String name, String mode) {
        JRadioButtonMenuItem item = new JRadioButtonMenuItem(name);
        item.addActionListener(event -> { if (!busy) setTheme(mode); });
        group.add(item); menu.add(item); return item;
    }

    private StyleChrome.StyledButton styledButton(Action action, EditorIcon.Kind icon, boolean iconOnly, StyleChrome.Role role) {
        StyleChrome.StyledButton button = new StyleChrome.StyledButton(action, role);
        configureButton(button, action, icon, iconOnly);
        styledButtons.add(button);
        return button;
    }

    private JButton button(Action action, EditorIcon.Kind icon, boolean iconOnly) {
        JButton button = new JButton(action);
        configureButton(button, action, icon, iconOnly);
        return button;
    }

    private static void configureButton(JButton button, Action action, EditorIcon.Kind icon, boolean iconOnly) {
        if (icon != null) button.setIcon(new EditorIcon(icon));
        if (iconOnly) button.setText("");
        String name = action.getValue(Action.NAME).toString();
        Object key = action.getValue(Action.ACCELERATOR_KEY);
        String hint = name + (key == null ? "" : "（" + key.toString().replace("pressed ", "").replace("control", "Ctrl") + "）");
        button.setToolTipText(hint);
        button.getAccessibleContext().setAccessibleName(name);
        button.getAccessibleContext().setAccessibleDescription(hint); // 快捷键写进可访问描述
        action.addPropertyChangeListener(event -> {
            if (Action.NAME.equals(event.getPropertyName())) {
                button.setToolTipText(event.getNewValue().toString());
                button.getAccessibleContext().setAccessibleName(event.getNewValue().toString());
                button.getAccessibleContext().setAccessibleDescription(event.getNewValue().toString());
            }
        });
    }

    private void showStylePicker() {
        if (busy) return;
        boolean dark = FlatLaf.isLafDark();
        JPopupMenu menu = new JPopupMenu();
        ButtonGroup group = new ButtonGroup();
        for (EditorTheme.Style style : EditorTheme.Style.values()) {
            JRadioButtonMenuItem item = new JRadioButtonMenuItem(style.title, StyleChrome.swatchIcon(style, dark), style == editorStyle);
            item.addActionListener(e -> {
                if (!busy && style != editorStyle) {
                    editorStyle = style;
                    setTheme(themeMode, FlatLaf.isLafDark(), true);
                }
            });
            group.add(item);
            menu.add(item);
        }
        menu.show(stylePickerButton, 0, stylePickerButton.getHeight() + UIScale.scale(2));
    }

    private static javax.swing.border.Border scaledBorder(int top, int left, int bottom, int right) {
        return BorderFactory.createEmptyBorder(UIScale.scale(top), UIScale.scale(left), UIScale.scale(bottom), UIScale.scale(right));
    }

    private static JPanel surface(JPanel panel) { panel.putClientProperty("FlatLaf.styleClass", "surface"); return panel; }
    private static JLabel muted(JLabel label) { label.putClientProperty("FlatLaf.styleClass", "muted"); return label; }

    private void toggleReplace() { showSearch(!searchPanel.replaceRow.isVisible()); }

    private void showSearch(boolean replace) {
        if (singlePreview) setPreview(false);
        searchPanel.setVisible(true); searchPanel.replaceRow.setVisible(replace);
        searchPanel.result.setText(" ");
        announceSearch(); layoutWorkspace();
        JTextField field = replace ? replacement : query;
        field.requestFocusInWindow();
        SwingUtilities.invokeLater(() -> { if (searchPanel.isShowing()) field.requestFocusInWindow(); });
        if (!replace) query.selectAll();
    }

    private void closeSearch() {
        if (!searchPanel.isVisible()) return;
        searchPanel.setVisible(false); announceSearch();
        if (previewMode && !canSplit()) setPreview(false);
        else { layoutWorkspace(); area.requestFocusInWindow(); }
    }

    private boolean canSplit() {
        Insets insets = getInsets();
        int width = getWidth() - insets.left - insets.right - UIScale.scale(18);
        return width >= scroll.getMinimumSize().width + previewScroll.getMinimumSize().width + UIScale.scale(6);
    }

    private int dividerSize() {
        if (editorStyle == EditorTheme.Style.STUDIO) return UIScale.scale(3);
        if (editorStyle == EditorTheme.Style.MICA) return UIScale.scale(8);
        return UIScale.scale(6);
    }

    private void layoutWorkspace() {
        boolean searching = searchPanel.isVisible();
        boolean sideBySide = previewMode && canSplit();
        boolean showOnlyPreview = previewMode && !sideBySide && !searching;
        Component left = showOnlyPreview ? previewScroll : scroll;
        Component right = sideBySide ? previewScroll : null;
        if (split.getLeftComponent() != left || split.getRightComponent() != right) {
            Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            boolean focusInBody = focus != null && SwingUtilities.isDescendingFrom(focus, split);
            boolean restoreSource = singlePreview && !showOnlyPreview;
            if (showOnlyPreview && area.isShowing()) sourceTopBeforePreview = model.clampOffset(area.viewToModel(
                    new Point(area.getInsets().left, scroll.getViewport().getViewPosition().y)));
            syncingScroll = true;
            try {
                split.setRightComponent(null);
                split.setLeftComponent(left);
                split.setRightComponent(right);
                split.setDividerSize(right == null ? 0 : dividerSize());
                singlePreview = showOnlyPreview;
                if (restoreSource) {
                    validate();
                    scrollTo(area, scroll, sourceTopBeforePreview);
                }
            } finally { syncingScroll = false; }
            if (focusInBody) {
                Component target = focus.isShowing() ? focus : showOnlyPreview ? preview.pane() : area;
                SwingUtilities.invokeLater(target::requestFocusInWindow);
            }
        }
        previewToggle.setText(previewMode && singlePreview ? "编辑" : canSplit() ? "分屏" : "预览");
        previewToggle.setSelected(previewMode);
        if (stylePickerButton != null) {
            boolean showLabel = getWidth() >= UIScale.scale(880);
            stylePickerButton.setText(showLabel ? editorStyle.title : "");
        }
        boolean wide = !previewMode && getWidth() >= UIScale.scale(960);
        if (wide != docked || searchPanel.getParent() == null) {
            Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            boolean refocus = focus != null && SwingUtilities.isDescendingFrom(focus, searchPanel);
            docked = wide;
            searchPanel.setDocked(wide);
            if (wide) searchDock.add(searchPanel, BorderLayout.NORTH);
            else documentTop.add(searchPanel, BorderLayout.CENTER);
            if (refocus) SwingUtilities.invokeLater(focus::requestFocusInWindow);
        }
        searchDock.setPreferredSize(docked
                ? new Dimension(searching ? UIScale.scale(320) : 0, 0) : null);
        revalidate(); repaint();
    }

    /** 展开/收起状态写进可访问描述，屏幕阅读器随按钮播报。 */
    private void announceSearch() {
        String state = searchPanel.isVisible() ? "查找面板已展开" : "查找面板已收起";
        searchToggle.getAccessibleContext().setAccessibleDescription(state);
        searchPanel.getAccessibleContext().setAccessibleDescription(state);
    }

    private void searchChanged() {
        searchPanel.result.setText(" ");
        nextAction.setEnabled(!busy && !query.getText().isEmpty());
        previousAction.setEnabled(nextAction.isEnabled());
        replaceAllAction.setEnabled(!busy && !readOnly && !query.getText().isEmpty());
        replaceAction.setEnabled(replaceAllAction.isEnabled());
    }

    private void setTheme(String mode) {
        setTheme(mode, isDark(mode));
    }

    private void setTheme(String mode, boolean wantDark) {
        setTheme(mode, wantDark, false);
    }

    private void setTheme(String mode, boolean wantDark, boolean styleChanged) {
        themeMode = mode;
        if (styleChanged || wantDark != FlatLaf.isLafDark()) {
            binding.finishInput();
            EditorTheme.install(wantDark, editorStyle); FlatLaf.updateUI();
        }
        applyTheme();
        EditorStore.savePrefs(prefs); // 手动选择立即落盘，进程被杀也不回退到系统主题
        area.requestFocusInWindow();
    }

    private void applyTheme() {
        themeSystem.setSelected("system".equals(themeMode));
        themeLight.setSelected("light".equals(themeMode));
        themeDark.setSelected("dark".equals(themeMode));
        prefs.setProperty("theme", themeMode);
        prefs.setProperty("editorStyle", editorStyle.name());
        styleItems.get(editorStyle).setSelected(true);
        applyStyle();
        binding.painter.applyTheme(FlatLaf.isLafDark());
        previewSource = null; // 深浅色切换必须重排一次预览
        if (previewMode) renderPreview();
    }

    private void applyStyle() {
        EditorTheme.Style style = editorStyle;
        boolean dark = FlatLaf.isLafDark();
        Color line = UIManager.getColor("Component.borderColor");
        Color surface = UIManager.getColor("TextPane.background");
        Color accent = UIManager.getColor("Component.accentColor");
        toolbar.setEditorStyle(style);
        document.setBorder(new StyleChrome.DocumentChromeBorder(style));
        footer.setBorder(style == EditorTheme.Style.STICKY
                ? BorderFactory.createDashedBorder(StyleChrome.withAlpha(accent, 140), 3f, 2f)
                : style == EditorTheme.Style.MICA || style == EditorTheme.Style.NOTEBOOK
                ? BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(UIScale.scale(1), 0, 0, 0, line),
                        scaledBorder(3, 2, 1, 2))
                : scaledBorder(2, 2, 1, 2));
        searchPanel.setBorder(style == EditorTheme.Style.STICKY
                ? BorderFactory.createDashedBorder(StyleChrome.withAlpha(accent, 140), 3f, 2f) : null);
        for (StyleChrome.StyledButton b : styledButtons) b.setEditorStyle(style);
        previewToggle.setEditorStyle(style);
        stylePickerButton.setIcon(StyleChrome.swatchIcon(style, dark));
        stylePickerButton.setText(getWidth() >= UIScale.scale(880) ? style.title : "");
        stylePickerButton.setToolTipText(TextKeys.UI_STYLE + "：" + style.title);
        themeToggleButton.setIcon(new EditorIcon(dark ? SUN : MOON, 16));
        themeToggleButton.setToolTipText(dark ? "切换到浅色主题" : "切换到深色主题");
        split.setDividerSize(split.getRightComponent() == null ? 0 : dividerSize());
        split.setBackground(style == EditorTheme.Style.MICA ? line : UIManager.getColor("Panel.background"));
        outlineButton.setVisible(style == EditorTheme.Style.STICKY && language == LanguageId.MARKDOWN);
        query.putClientProperty("JTextField.placeholderText", style == EditorTheme.Style.STUDIO ? "查找词（Ctrl+F）" : TextKeys.FIND_PATTERN);
        preview.setSerif(style.serif());
        preview.setStylePalette(accent, surface);
        shell.revalidate();
        shell.repaint();
    }

    private void followSystemTheme() {
        if (!"system".equals(themeMode) || busy || checkingSystemTheme || !isDisplayable()) return;
        checkingSystemTheme = true;
        CompletableFuture.supplyAsync(EditorTheme::systemIsDark).whenComplete((systemDark, failure) -> SwingUtilities.invokeLater(() -> {
            checkingSystemTheme = false;
            if (failure == null && systemDark != null && isDisplayable() && !busy && "system".equals(themeMode)
                    && systemDark != FlatLaf.isLafDark()) setTheme("system", systemDark);
        }));
    }

    private void setZoom(int value) {
        zoom = Math.max(70, Math.min(200, value));
        float size = UIScale.scale(18f) * zoom / 100;
        binding.setFontSize(area.getFont().deriveFont(size));
        if (showLineNumbers) { gutter.revalidate(); gutter.repaint(); }
        zoomLabel.setText(zoom + "%");
        if (zoomInAction != null) zoomInAction.setEnabled(!busy && zoom < 200);
        if (zoomOutAction != null) zoomOutAction.setEnabled(!busy && zoom > 70);
    }

    /** 源码 / 预览分屏：预览只是右侧多一块，光标、选区与输入都不受影响。 */
    private void setPreview(boolean on) {
        if (on && language != LanguageId.MARKDOWN) { updateState(); return; }
        binding.finishInput();
        previewMode = on;
        if (on) {
            renderPreview();
            if (!canSplit() && searchPanel.isVisible()) { searchPanel.setVisible(false); announceSearch(); }
        }
        String previewName = on ? "关闭预览" : "预览 Markdown";
        previewAction.putValue(Action.NAME, previewName);
        layoutWorkspace();
        previewToggle.getAccessibleContext().setAccessibleName(previewName);
        previewToggle.setToolTipText(previewName + "（Ctrl+E）");
        preview.pane().getAccessibleContext().setAccessibleDescription(on ? "预览已展开" : "预览已收起");
        (singlePreview ? preview.pane() : area).requestFocusInWindow();
        updateState();
    }

    /** 实时预览：文本没变就不重排，重建后先同步复位滚动条，再按块对齐，避免先跳回顶部。 */
    private void renderPreview() {
        String text = model.getText();
        previewStale = false;
        if (text.equals(previewSource)) return;
        previewSource = text;
        final int top = previewScroll.getVerticalScrollBar().getValue();
        syncingScroll = true;
        try { preview.render(text, FlatLaf.isLafDark(), () -> previewScroll.getVerticalScrollBar().setValue(top)); }
        finally { syncingScroll = false; }
        SwingUtilities.invokeLater(() -> syncPreviewScroll(true));
    }

    void setLineNumbers(boolean visible) {
        showLineNumbers = visible;
        gutter.setState(visible, foldedHead, foldedClose);
        scroll.setRowHeaderView(visible || foldedHead > 0 ? gutter : null);
    }

    private void sourceChanged() {
        previewStale = true;
        if (previewMode) previewTimer.restart();
        expandAfterEdit();
    }

    private void expandAfterEdit() {
        if (foldedHead > 0) SwingUtilities.invokeLater(this::expandFold);
    }

    /**
     * 折叠属性挂在段落元素上并随文本一起移动，所以按"真正带 HIDDEN 的段落"恢复：
     * 只改被折叠过的那几段，不再整篇 setParagraphAttributes。
     */
    private void expandFold() {
        if (foldedHead < 0) return;
        foldedHead = foldedClose = -1;
        javax.swing.text.Element root = area.getDocument().getDefaultRootElement();
        javax.swing.text.SimpleAttributeSet attrs = new javax.swing.text.SimpleAttributeSet();
        attrs.addAttribute(FoldingEditorKit.HIDDEN, Boolean.FALSE);
        for (int i = 0, count = root.getElementCount(); i < count; i++) {
            javax.swing.text.Element paragraph = root.getElement(i);
            if (!Boolean.TRUE.equals(paragraph.getAttributes().getAttribute(FoldingEditorKit.HIDDEN))) continue;
            area.getStyledDocument().setParagraphAttributes(paragraph.getStartOffset(),
                    paragraph.getEndOffset() - paragraph.getStartOffset(), attrs, false);
        }
        setLineNumbers(showLineNumbers);
        gutter.repaint();
    }

    void toggleFold() {
        if (busy || binding.isComposing()) return;
        if (foldedHead > 0) { expandFold(); return; }
        int[] range = binding.painter.fold(model.getSelectionEnd());
        if (range.length == 0) { status.setText(TextKeys.NO_FOLD); return; }
        foldedHead = range[0] + 1; foldedClose = range[1] + 1;
        int head = model.lineStart(foldedHead);
        model.setSelection(head, head); binding.syncSelection();
        // `{\n}` 这类两行块没有可隐藏的中间行；此时 start == end，而 setParagraphAttributes
        // 长度为 0 仍会作用到 start 所在段落，把闭括号行一起藏掉。
        if (foldedHead + 1 < foldedClose) {
            int start = model.lineStart(foldedHead + 1), end = model.lineStart(foldedClose);
            javax.swing.text.SimpleAttributeSet attrs = new javax.swing.text.SimpleAttributeSet();
            attrs.addAttribute(FoldingEditorKit.HIDDEN, Boolean.TRUE);
            area.getStyledDocument().setParagraphAttributes(start, end - start, attrs, false);
        }
        setLineNumbers(showLineNumbers);
        gutter.repaint();
    }

    private void showOutline() {
        if (busy || binding.isComposing() || language != LanguageId.MARKDOWN) return;
        if (previewMode) renderPreview();
        String text = model.getText();
        if (txteditor.core.TextCodec.exceedsUtf8Limit(text, txteditor.core.TextCodec.STYLING_LIMIT_BYTES)) {
            showError(TextKeys.STYLING_TOO_LARGE);
            return;
        }
        txteditor.core.text.md.MdDocument doc = previewMode && !previewStale && preview.document() != null
                ? preview.document() : txteditor.core.text.md.MdParser.parse(text);
        List<Integer> headings = doc.headings();
        if (headings.isEmpty()) { showError(TextKeys.NO_HEADINGS); return; }
        JList<String> list = new JList<String>(headings.stream().map(doc::headingLabel).toArray(String[]::new));
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setSelectedIndex(0);
        list.setVisibleRowCount(Math.min(12, headings.size()));
        JOptionPane options = new JOptionPane(new JScrollPane(list), JOptionPane.PLAIN_MESSAGE,
                JOptionPane.OK_CANCEL_OPTION);
        JDialog dialog = options.createDialog(this, TextKeys.OUTLINE);
        list.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() != 2 || !SwingUtilities.isLeftMouseButton(event)) return;
                int row = list.locationToIndex(event.getPoint());
                if (row < 0 || !list.getCellBounds(row, row).contains(event.getPoint())) return;
                list.setSelectedIndex(row);
                options.setValue(JOptionPane.OK_OPTION);
                dialog.setVisible(false);
            }
        });
        list.getInputMap().put(KeyStroke.getKeyStroke("ENTER"), "confirmHeading");
        list.getActionMap().put("confirmHeading", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) {
                options.setValue(JOptionPane.OK_OPTION);
                dialog.setVisible(false);
            }
        });
        SwingUtilities.invokeLater(list::requestFocusInWindow);
        dialog.setVisible(true);
        dialog.dispose();
        if (Integer.valueOf(JOptionPane.OK_OPTION).equals(options.getValue()) && list.getSelectedIndex() >= 0)
            revealSource(doc.start(headings.get(list.getSelectedIndex())));
    }

    private void revealSource(int offset) {
        if (busy || binding.isComposing()) return;
        if (singlePreview) setPreview(false);
        binding.finishInput();
        int caret = model.clampOffset(offset);
        model.setSelection(caret, caret);
        binding.syncSelection();
        scrollTo(area, scroll, caret);
        area.requestFocusInWindow();
    }

    private void syncPreviewScroll(boolean fromSource) {
        if (!previewMode || split == null || split.getRightComponent() == null || previewStale || syncingScroll || preview.document() == null) return;
        txteditor.core.text.md.MdDocument doc = preview.document();
        if (doc.count() == 0 || doc.isPlain()) return;
        int source = area.viewToModel(new Point(area.getInsets().left, scroll.getViewport().getViewPosition().y));
        int rendered = preview.pane().viewToModel(new Point(preview.pane().getInsets().left,
                previewScroll.getViewport().getViewPosition().y));
        int sourceBlock = doc.blockAt(source), previewBlock = preview.blockAt(rendered);
        if (sourceBlock == previewBlock || previewBlock < 0) return;
        syncingScroll = true;
        try {
            if (fromSource) scrollTo(preview.pane(), previewScroll, preview.renderedStart(sourceBlock));
            else scrollTo(area, scroll, doc.start(previewBlock));
        } finally { syncingScroll = false; }
    }

    private static void scrollTo(JTextPane pane, JScrollPane scrollPane, int offset) {
        if (offset == 0) {
            scrollPane.getVerticalScrollBar().setValue(0);
            return;
        }
        try {
            Rectangle bounds = pane.modelToView(offset);
            if (bounds != null) scrollPane.getVerticalScrollBar().setValue(bounds.y);
        } catch (javax.swing.text.BadLocationException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** 识别到新语言：只在真的变了时才通知高亮器，避免打开文件时白扫一遍旧文本。 */
    private void adoptLanguage(LanguageId next) {
        if (next == null) next = LanguageId.PLAIN;
        if (next != language) {
            expandFold();
            language = next;
            binding.setLanguage(next);
        }
        languageItems.get(next).setSelected(true);
        if (previewMode && next != LanguageId.MARKDOWN) setPreview(false);
        updateState();
    }

    private JTextComponent focusedText() {
        Component focused = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        return focused instanceof JTextComponent ? (JTextComponent) focused : area;
    }

    void find() { find(false); }

    void find(boolean previous) {
        if (busy) return;
        if (singlePreview) showSearch(false);
        binding.finishInput();
        if (query.getText().isEmpty()) { showSearch(false); searchPanel.result.setText(TextKeys.NEED_PATTERN); return; }
        try {
            String pattern = query.getText();
            int hit = previous ? model.findPrevious(pattern, model.getSelectionStart())
                    : model.findNext(pattern, model.getSelectionEnd());
            if (hit < 0) { showSearch(false); searchPanel.result.setText(TextKeys.of(TextKeys.NOT_FOUND, query.getText())); return; }
            model.setSelection(hit, hit + query.getText().length()); binding.syncSelection(); area.requestFocusInWindow();
            searchPanel.result.setText(TextKeys.of(TextKeys.MATCH_COUNT, matchCount(pattern)));
            updateState();
        } catch (IllegalArgumentException invalid) { showError(invalid.getMessage()); }
    }

    /** 匹配总数是一次 O(N) 扫描；文本没变、查找词没变就直接用上次的结果。 */
    private int matchCount(String pattern) {
        if (!pattern.equals(countedPattern) || countedVersion != editVersion) {
            countedPattern = pattern;
            countedVersion = editVersion;
            countedValue = model.countMatches(pattern);
        }
        return countedValue;
    }

    private void goToLine() {
        if (busy) return;
        binding.finishInput();
        String hint = TextKeys.of(TextKeys.LINE_RANGE, model.getLineCount());
        String value = JOptionPane.showInputDialog(this, hint, TextKeys.GO_TO_LINE, JOptionPane.QUESTION_MESSAGE);
        if (value == null) return;
        int offset = -1;
        try { offset = model.lineStart(Integer.parseInt(value.trim())); }
        catch (NumberFormatException invalid) { /* 与越界行号使用同一范围提示。 */ }
        if (offset < 0) { showError(hint); return; }
        revealSource(offset);
    }

    private void runEdit(EditorModel.Command command) {
        if (busy || readOnly || binding.isComposing()) return;
        if (command.markdownOnly() && language != LanguageId.MARKDOWN) return;
        if (singlePreview) setPreview(false);
        binding.finishInput();
        model.apply(command);
        binding.refresh(); area.requestFocusInWindow();
    }

    void replaceAll() {
        if (singlePreview) showSearch(true);
        if (busy || readOnly || query.getText().isEmpty()) return;
        binding.finishInput();
        try {
            int count = model.replaceAll(query.getText(), replacement.getText());
            if (count > 0) binding.refresh();
            searchPanel.result.setText(TextKeys.of(TextKeys.REPLACED_COUNT, count));
        } catch (IllegalArgumentException invalid) { showError(invalid.getMessage()); }
    }

    void replaceCurrent() {
        if (singlePreview) showSearch(true);
        if (busy || readOnly) return;
        binding.finishInput();
        String pattern = query.getText();
        if (pattern.isEmpty()) { showSearch(true); searchPanel.result.setText(TextKeys.NEED_PATTERN); return; }
        try {
            int start = model.getSelectionStart(), end = model.getSelectionEnd();
            if (!model.getText().substring(start, end).equals(pattern)) {
                start = model.findNext(pattern, end);
                if (start < 0) { showSearch(true); searchPanel.result.setText(TextKeys.of(TextKeys.NOT_FOUND, pattern)); return; }
                end = start + pattern.length(); model.setSelection(start, end);
            }
            model.replace(start, end, replacement.getText()); binding.refresh(); area.requestFocusInWindow();
            searchPanel.result.setText("已替换一处 · 可使用 Ctrl+Z 撤销");
        } catch (IllegalArgumentException invalid) { showError(invalid.getMessage()); }
    }

    private void leave(Runnable next) {
        if (busy) return;
        binding.finishInput();
        if (!model.isModified()) { next.run(); return; }
        Object[] options = {TextKeys.SAVE, TextKeys.DISCARD, TextKeys.CANCEL};
        int answer = JOptionPane.showOptionDialog(this, TextKeys.of(TextKeys.LEAVE_MESSAGE, displayName()), TextKeys.LEAVE_TITLE,
                JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[0]);
        if (answer == 0) save(false, next);
        else if (answer == 1) next.run();
    }

    /** 三个过滤器覆盖源码 / Markdown / 纯文本，另外保留“所有文件”；按当前语言预选。 */
    static JFileChooser chooser(Path selected, String defaultName) {
        JFileChooser chooser = new JFileChooser();
        FileNameExtensionFilter source = new FileNameExtensionFilter("源代码 (*.java, *.c, *.h, *.cpp, *.json, *.xml)",
                "java", "c", "h", "cpp", "cc", "cxx", "hpp", "hh", "json", "xml", "html", "htm", "xhtml", "svg");
        FileNameExtensionFilter markdown = new FileNameExtensionFilter("Markdown (*.md, *.markdown)", "md", "markdown", "mdown");
        FileNameExtensionFilter plain = new FileNameExtensionFilter("纯文本 (*.txt, *.log, *.ini, *.properties)",
                "txt", "text", "log", "ini", "properties", "csv");
        chooser.addChoosableFileFilter(source);
        chooser.addChoosableFileFilter(markdown);
        chooser.addChoosableFileFilter(plain);
        chooser.setAcceptAllFileFilterUsed(true);
        String name = defaultName != null ? defaultName : selected != null && selected.getFileName() != null
                ? selected.getFileName().toString() : "";
        switch (LanguageId.forFileName(name)) {
            case MARKDOWN: chooser.setFileFilter(markdown); break;
            case PLAIN: chooser.setFileFilter(plain); break;
            default: chooser.setFileFilter(source); break;
        }
        if (selected != null) chooser.setSelectedFile(selected.toFile());
        else if (defaultName != null) chooser.setSelectedFile(new File(defaultName));
        return chooser;
    }

    private void chooseOpen() {
        JFileChooser chooser = chooser(file, null);
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        openPath(chooser.getSelectedFile().toPath().toAbsolutePath());
    }

    /** 打开一条路径；拖放、最近文件与选择器共用。 */
    private void openPath(Path chosen) {
        if (busy) return;
        rememberPosition();
        setBusy(true);
        new SwingWorker<Loaded, Void>() {
            protected Loaded doInBackground() throws Exception {
                Loaded loaded = new Loaded();
                loaded.file = SafeFiles.readForDisplay(chosen, EditorStore.limit());
                // probeContentType 会问一次系统注册表/网络盘，别放在 EDT 上
                loaded.language = detectLanguage(chosen, loaded.file.text);
                return loaded;
            }
            protected void done() {
                boolean success = false;
                try {
                    Loaded loaded = get();
                    SafeFiles.Loaded file = loaded.file;
                    String text = file.text;
                    expandFold();
                    model.load(text);
                    binding.endGroup();
                    EditorWindow.this.file = chosen; readOnly = file.partial;
                    fileModified = EditorStore.modifiedTime(chosen); fileSize = file.size;
                    recentFiles.add(chosen); EditorStore.clearSession(); restored = false;
                    adoptLanguage(loaded.language);
                    if (previewMode) renderPreview();
                    Point position = recentFiles.position(chosen);
                    int caret = position == null ? 0 : model.clampOffset(position.x);
                    model.setSelection(caret, caret);
                    binding.refresh();
                    int top = position == null ? 0 : model.clampOffset(position.y);
                    SwingUtilities.invokeLater(() -> {
                        if (chosen.equals(EditorWindow.this.file)) scrollTo(area, scroll, model.clampOffset(top));
                    });
                    success = true;
                } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); showError("打开被中断；原内容保留。"); }
                catch (ExecutionException failed) { showError(fileError(failed.getCause())); }
                finally { setBusy(false); area.requestFocusInWindow(); }
                if (success && readOnly) {
                    // 徽标长期挂着“只读 · 仅开头”，这里再给一行即时说明
                    String notice = TextKeys.of(TextKeys.TOO_LARGE_PARTIAL, "16 MiB");
                    status.setText(notice);
                    searchPanel.result.setText(notice);
                }
            }
        }.execute();
    }

    /** 后台线程读出来的文件与语言：MIME 探测不在 EDT 上做。 */
    private static final class Loaded {
        SafeFiles.Loaded file;
        LanguageId language = LanguageId.PLAIN;
    }

    /** 后缀优先，MIME 与首行只作补充（设计 §5.1）。 */
    private static LanguageId detectLanguage(Path path, String text) {
        String name = path.getFileName() == null ? null : path.getFileName().toString();
        String mime = null;
        try { mime = Files.probeContentType(path); }
        catch (IOException | RuntimeException unavailable) { }
        String head = text.length() > 1024 ? text.substring(0, 1024) : text;
        return LanguageId.detect(name, mime, head);
    }

    private void newDocument(LanguageId type) {
        rememberPosition();
        expandFold();
        model.load(""); binding.endGroup();
        file = null; readOnly = false; restored = false; previewSource = null;
        adoptLanguage(type);
        setPreview(false);
        area.setEditable(!busy);
        EditorStore.clearSession(); binding.refresh(); area.requestFocusInWindow();
    }

    private void save(boolean saveAs, Runnable afterSuccess) {
        if (busy) return;
        binding.finishInput();
        // 超限文本能编辑但写不出去：先拦住，别让用户以为存成功了，下次打开又只能读开头。
        if (txteditor.core.TextCodec.exceedsUtf8Limit(model.getText(), txteditor.core.TextCodec.FILE_LIMIT_BYTES)) {
            showError(TextKeys.TOO_LARGE_TO_SAVE);
            return;
        }
        Path target = file;
        if (saveAs || target == null) {
            JFileChooser chooser = chooser(target, target == null ? language.defaultFileName() : null);
            if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
            target = chooser.getSelectedFile().toPath().toAbsolutePath();
            if (refusesOverwrite(target)) return;
            String penalty = readOnly ? "\n\n当前只显示文件开头部分，保存的内容只有这部分。" : "";
            if (Files.exists(target) && JOptionPane.showConfirmDialog(this, "覆盖已有文件？\n" + target + penalty,
                    "确认覆盖", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        } else if (EditorStore.externallyModified(target, fileModified, fileSize)) {
            Object[] options = {TextKeys.OVERWRITE, TextKeys.SAVE_AS, TextKeys.CANCEL};
            int answer = JOptionPane.showOptionDialog(this, TextKeys.of(TextKeys.EXTERNALLY_MODIFIED, target.toString()),
                    "文件已被修改", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[1]);
            if (answer == 1) { save(true, afterSuccess); return; }
            if (answer != 0) return;
        }
        if (refusesOverwrite(target)) return;
        final Path chosen = target;
        final String snapshot = model.getText();
        setBusy(true);
        new SwingWorker<Void, Void>() {
            protected Void doInBackground() throws Exception { SafeFiles.write(chosen, snapshot); return null; }
            protected void done() {
                boolean success = false;
                String failure = null;
                try {
                    get();
                    rememberPosition();
                    boolean renamed = file == null || !chosen.equals(file);
                    file = chosen; readOnly = false;
                    fileModified = EditorStore.modifiedTime(chosen); fileSize = EditorStore.size(chosen);
                    model.markSaved(snapshot); EditorStore.clearSession(); recentFiles.add(chosen); success = true;
                    if (renamed) adoptLanguage(LanguageId.forFileName(chosen.getFileName() == null ? null : chosen.getFileName().toString()));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt(); failure = "保存被中断；请检查目标文件后再次保存。";
                } catch (ExecutionException failed) { failure = fileError(failed.getCause()); }
                finally { setBusy(false); }
                if (success) afterSuccess.run();
                else if (failure != null) saveFailed(failure, afterSuccess);
            }
        }.execute();
    }

    /** 只读文档内存里只有开头部分，覆盖原文件等于删掉其余内容；选择器默认又停在这个文件上。 */
    private boolean refusesOverwrite(Path target) {
        if (!readOnly || !target.equals(file)) return false;
        showError("当前只显示文件开头部分，不能覆盖原文件。\n请另存到其他位置。");
        return true;
    }

    /** 与安卓端一致：保存失败给「另存为 / 继续编辑」两条路；另存成功后仍要接着做原来的关闭/打开。 */
    private void saveFailed(String message, Runnable afterSuccess) {
        Object[] options = {TextKeys.SAVE_AS, TextKeys.CONTINUE_EDITING};
        int answer = JOptionPane.showOptionDialog(this, message, TextKeys.SAVE_INCOMPLETE,
                JOptionPane.DEFAULT_OPTION, JOptionPane.ERROR_MESSAGE, null, options, options[1]);
        if (answer == 0) save(true, afterSuccess);
    }

    private String fileError(Throwable failure) {
        if (failure instanceof CharacterCodingException) return TextKeys.of(TextKeys.NOT_UTF8);
        return failure.getMessage() == null ? failure.toString() : failure.getMessage();
    }

    private void installDropTarget() {
        DropTargetListener listener = new DropTargetAdapter() {
            @Override public void drop(DropTargetDropEvent event) {
                if (!event.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) { event.rejectDrop(); return; }
                try {
                    event.acceptDrop(DnDConstants.ACTION_COPY);
                    @SuppressWarnings("unchecked")
                    List<File> files = (List<File>) event.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                    if (files == null || files.isEmpty()) { event.dropComplete(false); return; }
                    Path chosen = files.get(0).toPath().toAbsolutePath();
                    if (files.size() > 1) status.setText("一次只能打开一个文件；已选择 " + chosen.getFileName());
                    // 先结束这次拖放再弹模态确认，否则资源管理器的 OLE 拖放会一直挂着。
                    event.dropComplete(true);
                    SwingUtilities.invokeLater(() -> leave(() -> openPath(chosen)));
                } catch (Exception failed) {
                    event.dropComplete(false);
                    showError("无法读取拖入的文件：" + failed.getMessage());
                }
            }
        };
        new DropTarget(area, DnDConstants.ACTION_COPY, listener, true);
        new DropTarget(getRootPane(), DnDConstants.ACTION_COPY, listener, true);
    }

    private void rememberPosition() {
        if (file == null) return;
        int top = area.viewToModel(new Point(area.getInsets().left, scroll.getViewport().getViewPosition().y));
        recentFiles.remember(file, area.getCaretPosition(), model.clampOffset(top));
    }

    private SessionSnapshot snapshot() {
        int length = model.length();
        return new SessionSnapshot(model.getText(), model.getSavedText(), file == null ? null : file.toString(),
                Math.min(model.getSelectionStart(), length), Math.min(model.getSelectionEnd(), length),
                scroll.getVerticalScrollBar().getValue(), query.getText(), replacement.getText(), searchPanel.isVisible(),
                language.name(), previewMode ? 1 : 0);
    }

    /** 编辑后 700ms 防抖落盘；未修改的文档不写草稿。 */
    private void persistSession() {
        if (busy || !isDisplayable()) return;
        if (!model.isModified()) { EditorStore.clearSession(); return; }
        final SessionSnapshot draft = snapshot();
        draftWriter.execute(() -> {
            try { EditorStore.writeSession(draft); }
            catch (IOException failed) {
                SwingUtilities.invokeLater(() -> status.setText("会话暂存失败；请尽快手动保存。（" + failed.getMessage() + "）"));
            }
        });
    }

    private void restoreSession() {
        long exit = 0;
        try { exit = Long.parseLong(prefs.getProperty("lastExit", "0")); }
        catch (RuntimeException invalid) { }
        long session = EditorStore.sessionTime();
        if (session == 0 || session <= exit) return;
        SessionSnapshot snapshot = EditorStore.readSession();
        if (snapshot == null) return;
        model.load(snapshot.text);
        binding.endGroup();
        model.markSaved(snapshot.savedText == null ? "" : snapshot.savedText);
        int length = model.length();
        int start = Math.min(snapshot.selectionStart, length), end = Math.min(snapshot.selectionEnd, length);
        if (model.isBoundary(start) && model.isBoundary(end) && start <= end) model.setSelection(start, end);
        if (snapshot.fileName != null && !snapshot.fileName.isEmpty()) file = Paths.get(snapshot.fileName);
        query.setText(snapshot.pattern == null ? "" : snapshot.pattern);
        replacement.setText(snapshot.replacement == null ? "" : snapshot.replacement);
        if (snapshot.searchOpen) showSearch(!replacement.getText().isEmpty());
        adoptLanguage(LanguageId.parse(snapshot.language));
        binding.refresh();
        if (snapshot.viewMode == 1 && language == LanguageId.MARKDOWN) setPreview(true);
        restored = true;
        final int offset = snapshot.scroll;
        SwingUtilities.invokeLater(() -> scroll.getVerticalScrollBar().setValue(offset));
    }

    private void shutdown() {
        rememberPosition();
        sessionTimer.stop();
        persistSession();
        // 退出前等草稿写完，但要写的那份就是最后一次快照；写完不必再删，重启靠 lastExit 时间戳决定是否恢复。
        draftWriter.shutdown();
        try { draftWriter.awaitTermination(2, java.util.concurrent.TimeUnit.SECONDS); }
        catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
        Rectangle bounds = getBounds();
        prefs.setProperty("theme", themeMode);
        prefs.setProperty("bounds", bounds.x + "," + bounds.y + "," + bounds.width + "," + bounds.height);
        prefs.setProperty("zoom", String.valueOf(zoom));
        recentFiles.save(prefs);
        prefs.setProperty("lastExit", String.valueOf(System.currentTimeMillis()));
        EditorStore.savePrefs(prefs);
        dispose();
    }

    private void documentChanged() {
        restored = false;
        editVersion++;
        if (foldedHead > 0 && (model.lineAt(model.getSelectionStart()) > foldedHead
                && model.lineAt(model.getSelectionStart()) < foldedClose || model.lineAt(model.getSelectionEnd()) > foldedHead
                && model.lineAt(model.getSelectionEnd()) < foldedClose)) expandAfterEdit();
        if (showLineNumbers || foldedHead > 0) { gutter.revalidate(); gutter.repaint(); }
        updateState();
        sessionTimer.restart();
    }

    /** 光标/选区变化：只重排右下角行列号，不重算整篇统计、不重启草稿落盘。 */
    private void caretChanged() { updatePosition(); }

    private void setBusy(boolean value) {
        busy = value; area.setEditable(!value && !readOnly);
        for (Action action : actions) action.setEnabled(!value);
        for (JComponent control : searchControls) control.setEnabled(!value);
        setCursor(Cursor.getPredefinedCursor(value ? Cursor.WAIT_CURSOR : Cursor.DEFAULT_CURSOR));
        updateState();
    }

    private String displayName() {
        if (file == null) return language.defaultFileName();
        Path name = file.getFileName();
        return name == null ? file.toString() : name.toString();
    }

    private String documentStats() {
        return model.getCodePointCount() + " 个码点  |  " + model.getLineCount() + " 行  |  "
                + language.title + "  |  UTF-8 / LF";
    }

    private void showFileInfo() {
        JTextArea info = new JTextArea(displayName() + "\n"
                + (file == null ? "尚未保存到文件" : file.toString()) + "\n"
                + position.getText() + "\n" + documentStats());
        info.setEditable(false);
        info.setLineWrap(true);
        info.setWrapStyleWord(true);
        info.setColumns(44);
        info.getAccessibleContext().setAccessibleName("文件信息");
        JOptionPane.showMessageDialog(this, info, "文件信息", JOptionPane.INFORMATION_MESSAGE);
    }

    private void updateState() {
        String name = displayName();
        setTitle((model.isModified() ? "* " : "") + name + (model.isModified() ? " · 未保存" : "") + " — 文本编辑器");
        savedState.setText(readOnly ? "只读 · 仅开头" : "");
        savedState.setToolTipText(readOnly ? TextKeys.of(TextKeys.TOO_LARGE_PARTIAL, "16 MiB") : null);
        status.setText((restored ? "已恢复上次会话  |  " : "") + (busy ? "文件处理中…  " : "")
                + documentStats()
                + (Boolean.TRUE.equals(area.getClientProperty(SyntaxPainter.LIMITED)) ? "  |  " + TextKeys.STYLING_TOO_LARGE : ""));
        status.getAccessibleContext().setAccessibleName(status.getText());
        updatePosition();
        for (Action action : editCommands) action.setEnabled(!busy && !readOnly);
        for (Action action : markdownCommands) action.setEnabled(!busy && !readOnly && language == LanguageId.MARKDOWN);
        if (undoAction != null) undoAction.setEnabled(!busy && !readOnly && model.canUndo());
        if (redoAction != null) redoAction.setEnabled(!busy && !readOnly && model.canRedo());
        if (saveAction != null) saveAction.setEnabled(!busy && !readOnly);
        if (previewAction != null) previewAction.setEnabled(!busy && language == LanguageId.MARKDOWN);
        if (previewToggle != null) previewToggle.setEnabled(!busy && language == LanguageId.MARKDOWN);
        boolean withinBudget = !Boolean.TRUE.equals(area.getClientProperty(SyntaxPainter.LIMITED));
        outlineButton.setVisible(editorStyle == EditorTheme.Style.STICKY && language == LanguageId.MARKDOWN);
        if (outlineAction != null) outlineAction.setEnabled(!busy && withinBudget && language == LanguageId.MARKDOWN);
        if (foldAction != null) foldAction.setEnabled(!busy && !readOnly && withinBudget && (language == LanguageId.JAVA
                || language == LanguageId.C || language == LanguageId.CPP || language == LanguageId.JSON));
        for (JRadioButtonMenuItem item : languageItems.values()) item.setEnabled(!busy);
        if (nextAction != null) {
            nextAction.setEnabled(!busy && !query.getText().isEmpty());
            previousAction.setEnabled(nextAction.isEnabled());
            replaceAllAction.setEnabled(!busy && !readOnly && !query.getText().isEmpty());
            replaceAction.setEnabled(replaceAllAction.isEnabled());
            zoomInAction.setEnabled(!busy && zoom < 200); zoomOutAction.setEnabled(!busy && zoom > 70);
        }
    }

    /** 行列号；列按 UTF-16 单元计，与状态栏口径一致。 */
    private void updatePosition() {
        try {
            int caret = area.getCaretPosition();
            Element root = area.getDocument().getDefaultRootElement();
            int line = root.getElementIndex(caret);
            position.setText("第 " + (line + 1) + " 行 : " + (caret - root.getElement(line).getStartOffset() + 1) + " 列");
        } catch (RuntimeException invalid) { position.setText(" "); }
    }

    private void showError(String message) { JOptionPane.showMessageDialog(this, message, "文本编辑器", JOptionPane.ERROR_MESSAGE); }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            installSavedTheme();
            new EditorWindow().setVisible(true);
        });
    }
}
