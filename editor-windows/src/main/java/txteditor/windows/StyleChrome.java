package txteditor.windows;

import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.util.UIScale;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;
import javax.swing.*;
import javax.swing.border.AbstractBorder;

/**
 * 原生多风格按钮组件库与 60fps 微交互动效层。
 * 融合 Ant Design Pro / Element Plus / Fluent 2 的精致组合控件与 Uiverse Galaxy 的实体键帽质感：
 * 支持组合拆分按钮（LEFT / MIDDLE / RIGHT）、水波纹扩散、主按钮微流光、物理拨动开关与八款风格专属造型。
 */
final class StyleChrome {
    enum Role { GHOST, PRIMARY, ICON, PILL, SEGMENT, COMPACT }
    enum Position { STANDALONE, LEFT, MIDDLE, RIGHT }

    private StyleChrome() { }

    /** 全局共享 60fps 缓动引擎：无活跃动画时自动停止，空闲零占用。 */
    private static final class Motion {
        private static final Set<Animatable> ACTIVE = new LinkedHashSet<Animatable>();
        private static long lastNanos;
        private static final Timer TIMER = new Timer(16, e -> tick());

        static { TIMER.setCoalesce(true); }

        static void wake(Animatable item) {
            if (ACTIVE.isEmpty()) lastNanos = System.nanoTime();
            ACTIVE.add(item);
            if (!TIMER.isRunning()) TIMER.start();
        }

        private static void tick() {
            long now = System.nanoTime();
            float dt = Math.min(0.05f, Math.max(0.004f, (now - lastNanos) / 1_000_000_000f));
            lastNanos = now;
            Iterator<Animatable> it = ACTIVE.iterator();
            while (it.hasNext()) {
                Animatable item = it.next();
                if (!item.step(dt)) it.remove();
            }
            if (ACTIVE.isEmpty()) TIMER.stop();
        }
    }

    private interface Animatable { boolean step(float dt); }

    static Color mix(Color a, Color b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        return new Color(
                Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t),
                Math.round(a.getAlpha() + (b.getAlpha() - a.getAlpha()) * t));
    }

    static Color withAlpha(Color c, int alpha) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, alpha)));
    }

    /** 供风格选择器使用的双色色卡小圆点图标。 */
    static Icon swatchIcon(EditorTheme.Style style, boolean dark) {
        return new Icon() {
            @Override public int getIconWidth() { return UIScale.scale(13); }
            @Override public int getIconHeight() { return UIScale.scale(13); }
            @Override public void paintIcon(Component c, Graphics g0, int x, int y) {
                Graphics2D g = (Graphics2D) g0.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int s = UIScale.scale(11);
                    int ox = x + UIScale.scale(1), oy = y + UIScale.scale(1);
                    Color base = Color.decode(dark ? style.darkSurface : style.lightSurface);
                    Color accent = Color.decode(dark ? style.darkAccent : style.lightAccent);
                    g.setColor(base);
                    g.fillOval(ox, oy, s, s);
                    g.setColor(accent);
                    g.fillArc(ox, oy, s, s, -45, 180);
                    g.setStroke(new BasicStroke(UIScale.scale(1f)));
                    g.setColor(withAlpha(accent, 190));
                    g.drawOval(ox, oy, s, s);
                } finally { g.dispose(); }
            }
        };
    }

    /** 90° 圆弧的三次贝塞尔控制点系数 4*(sqrt(2)-1)/3，避免 quadTo 大圆角时外鼓歪曲。 */
    private static final float ARC_KAPPA = 0.55228475f;

    /** 根据组合位置生成四角独立圆角路径（支持拆分按钮 / 按钮组无缝衔接）。 */
    private static Path2D roundedShape(float x, float y, float w, float h, float arc, Position pos) {
        float r = Math.min(arc / 2f, Math.min(w, h) / 2f);
        float tl = (pos == Position.STANDALONE || pos == Position.LEFT) ? r : 0f;
        float bl = tl;
        float tr = (pos == Position.STANDALONE || pos == Position.RIGHT) ? r : 0f;
        float br = tr;
        Path2D p = new Path2D.Float();
        p.moveTo(x + tl, y);
        p.lineTo(x + w - tr, y);
        if (tr > 0) {
            float k = tr * ARC_KAPPA;
            p.curveTo(x + w - tr + k, y, x + w, y + tr - k, x + w, y + tr);
        }
        p.lineTo(x + w, y + h - br);
        if (br > 0) {
            float k = br * ARC_KAPPA;
            p.curveTo(x + w, y + h - br + k, x + w - br + k, y + h, x + w - br, y + h);
        }
        p.lineTo(x + bl, y + h);
        if (bl > 0) {
            float k = bl * ARC_KAPPA;
            p.curveTo(x + bl - k, y + h, x, y + h - bl + k, x, y + h - bl);
        }
        p.lineTo(x, y + tl);
        if (tl > 0) {
            float k = tl * ARC_KAPPA;
            p.curveTo(x, y + tl - k, x + tl - k, y, x + tl, y);
        }
        p.closePath();
        return p;
    }

    private static int extraBottomLogical(EditorTheme.Style style) {
        return style == EditorTheme.Style.TACTILE ? 3 : 0;
    }

    /** 统一同一排按钮的目标高度，消除工具栏、查找栏和状态栏内的参差不齐。 */
    private static int targetHeight(Role role, Position pos, EditorTheme.Style style) {
        int extra = extraBottomLogical(style);
        if (role == Role.PILL && pos != Position.STANDALONE) {
            return UIScale.scale(24 + extra);
        }
        if (role == Role.COMPACT) {
            return UIScale.scale(28 + extra);
        }
        int base = (style == EditorTheme.Style.STUDIO || style == EditorTheme.Style.MICA) ? 30 : 32;
        return UIScale.scale(base + extra);
    }

    /** 带平滑 hover / press / ripple / shimmer 动效的多风格原生按钮。 */
    static final class StyledButton extends JButton implements Animatable {
        private final Role role;
        private Position position = Position.STANDALONE;
        private EditorTheme.Style style = EditorTheme.Style.CLASSIC;
        private float hover, press, ripple = 1f;
        private int rippleX, rippleY;
        private boolean hovered, pressed;

        StyledButton(Action action, Role role) {
            super(action);
            this.role = role;
            initMotion();
        }

        StyledButton(String text, Role role) {
            super(text);
            this.role = role;
            initMotion();
        }

        StyledButton position(Position pos) {
            this.position = pos == null ? Position.STANDALONE : pos;
            updatePadding();
            repaint();
            return this;
        }

        private void initMotion() {
            setAlignmentY(Component.CENTER_ALIGNMENT);
            applyChromeDefaults();
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hovered = true; Motion.wake(StyledButton.this); }
                @Override public void mouseExited(MouseEvent e) { hovered = false; pressed = false; Motion.wake(StyledButton.this); }
                @Override public void mousePressed(MouseEvent e) {
                    if (isEnabled()) {
                        pressed = true;
                        ripple = 0f;
                        rippleX = e.getX();
                        rippleY = e.getY();
                        Motion.wake(StyledButton.this);
                    }
                }
                @Override public void mouseReleased(MouseEvent e) { pressed = false; Motion.wake(StyledButton.this); }
            });
        }

        private void applyChromeDefaults() {
            setContentAreaFilled(false);
            setFocusPainted(false);
            setBorderPainted(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setIconTextGap(UIScale.scale(6));
            updatePadding();
        }

        @Override public void updateUI() {
            super.updateUI();
            if (role != null) applyChromeDefaults();
        }

        void setEditorStyle(EditorTheme.Style style) {
            this.style = style == null ? EditorTheme.Style.CLASSIC : style;
            updatePadding();
            revalidate();
            repaint();
        }

        private boolean isNarrowDropdown() {
            return role == Role.ICON && position == Position.RIGHT
                    && getIcon() != null && getIcon().getIconWidth() <= UIScale.scale(14)
                    && (getText() == null || getText().isEmpty());
        }

        private void updatePadding() {
            int v = (role == Role.PILL && position != Position.STANDALONE) ? 2 : role == Role.COMPACT ? 4 : 5;
            int h = role == Role.ICON ? 8 : role == Role.PILL ? 11 : role == Role.COMPACT ? 9 : 11;
            if (isNarrowDropdown()) h = 5;
            if (position == Position.LEFT && role == Role.GHOST) h = 10;
            if (style == EditorTheme.Style.STUDIO || style == EditorTheme.Style.MICA) {
                v = Math.max(2, v - 1);
                h = Math.max(5, h - 1);
            }
            int extraBottom = extraBottomLogical(style);
            int extraLeft = (style == EditorTheme.Style.NOTEBOOK && position == Position.STANDALONE && role != Role.ICON && role != Role.PILL) ? 3 : 0;
            setBorder(BorderFactory.createEmptyBorder(
                    UIScale.scale(v), UIScale.scale(h + extraLeft),
                    UIScale.scale(v + extraBottom), UIScale.scale(h)));
        }

        @Override public Dimension getPreferredSize() {
            Dimension d = super.getPreferredSize();
            int targetH = targetHeight(role, position, style);
            int h = Math.max(d.height, targetH);
            int w = d.width;
            boolean iconOnly = getText() == null || getText().isEmpty();
            if (iconOnly && (role == Role.ICON || role == Role.COMPACT
                    || (role == Role.PILL && position == Position.STANDALONE))) {
                int iconW = getIcon() == null ? 0 : getIcon().getIconWidth();
                if (isNarrowDropdown()) {
                    w = Math.max(iconW + UIScale.scale(8), UIScale.scale(22));
                } else {
                    // 图标按钮与窄窗无文字胶囊按钮保持等宽高，避免拉扁或呈椭圆。
                    int square = h - UIScale.scale(extraBottomLogical(style));
                    w = Math.max(iconW + UIScale.scale(8), square);
                }
            }
            return new Dimension(w, h);
        }

        @Override public Dimension getMinimumSize() {
            return getPreferredSize();
        }

        @Override public Dimension getMaximumSize() {
            return getPreferredSize();
        }

        @Override public boolean step(float dt) {
            float targetH = (hovered && isEnabled()) ? 1f : 0f;
            float targetP = ((pressed || getModel().isArmed()) && isEnabled()) ? 1f : 0f;
            hover = approach(hover, targetH, dt * 8.5f);
            press = approach(press, targetP, dt * 16f);
            if (ripple < 1f) ripple = Math.min(1f, ripple + dt * 3.4f);
            repaint();
            return Math.abs(hover - targetH) > 0.005f
                    || Math.abs(press - targetP) > 0.005f
                    || ripple < 0.995f;
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                paintButtonSurface(g, this, style, role, position, hover, press, false, 0f, ripple, rippleX, rippleY);
                float dx = 0f, dy = 0f;
                if (style == EditorTheme.Style.TACTILE) {
                    dy = UIScale.scale(2.4f) * press;
                } else if (style == EditorTheme.Style.RETRO) {
                    dx = UIScale.scale(1.1f) * press;
                    dy = UIScale.scale(1.1f) * press;
                } else if (role == Role.PRIMARY) {
                    dy = UIScale.scale(0.8f) * press;
                }
                g.translate(dx, dy);
                Color origFg = getForeground();
                if (role == Role.PRIMARY) setForeground(primaryInk(FlatLaf.isLafDark()));
                super.paintComponent(g);
                if (role == Role.PRIMARY) setForeground(origFg);
            } finally { g.dispose(); }
        }
    }

    /** 带平滑拨动/分段滑块动效的预览切换控件。 */
    static final class StyledToggleButton extends JToggleButton implements Animatable {
        private EditorTheme.Style style = EditorTheme.Style.CLASSIC;
        private float hover, press, slide, ripple = 1f;
        private int rippleX, rippleY;
        private boolean hovered, pressed;

        StyledToggleButton(Action action) {
            super(action);
            setAlignmentY(Component.CENTER_ALIGNMENT);
            applyChromeDefaults();
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addChangeListener(e -> Motion.wake(StyledToggleButton.this));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hovered = true; Motion.wake(StyledToggleButton.this); }
                @Override public void mouseExited(MouseEvent e) { hovered = false; pressed = false; Motion.wake(StyledToggleButton.this); }
                @Override public void mousePressed(MouseEvent e) {
                    if (isEnabled()) {
                        pressed = true;
                        ripple = 0f;
                        rippleX = e.getX();
                        rippleY = e.getY();
                        Motion.wake(StyledToggleButton.this);
                    }
                }
                @Override public void mouseReleased(MouseEvent e) { pressed = false; Motion.wake(StyledToggleButton.this); }
            });
        }

        private void applyChromeDefaults() {
            setContentAreaFilled(false);
            setFocusPainted(false);
            setBorderPainted(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setIconTextGap(UIScale.scale(6));
            updatePadding();
        }

        @Override public void updateUI() {
            super.updateUI();
            if (style != null) applyChromeDefaults();
        }

        void setEditorStyle(EditorTheme.Style style) {
            this.style = style == null ? EditorTheme.Style.CLASSIC : style;
            updatePadding();
            revalidate();
            repaint();
        }

        @Override public void setSelected(boolean b) {
            super.setSelected(b);
            if (!isShowing()) slide = b ? 1f : 0f;
            else Motion.wake(this);
        }

        private void updatePadding() {
            int v = (style == EditorTheme.Style.STUDIO || style == EditorTheme.Style.MICA) ? 4 : 5;
            int left = (style == EditorTheme.Style.TACTILE || style == EditorTheme.Style.PAPER) ? 34 : 25;
            int right = 12;
            int bottom = v + extraBottomLogical(style);
            setBorder(BorderFactory.createEmptyBorder(UIScale.scale(v), UIScale.scale(left), UIScale.scale(bottom), UIScale.scale(right)));
        }

        @Override public Dimension getPreferredSize() {
            Dimension d = super.getPreferredSize();
            int h = Math.max(d.height, targetHeight(Role.SEGMENT, Position.STANDALONE, style));
            return new Dimension(d.width, h);
        }

        @Override public Dimension getMinimumSize() {
            return getPreferredSize();
        }

        @Override public Dimension getMaximumSize() {
            return getPreferredSize();
        }

        @Override public boolean step(float dt) {
            float targetH = (hovered && isEnabled()) ? 1f : 0f;
            float targetP = ((pressed || getModel().isArmed()) && isEnabled()) ? 1f : 0f;
            float targetS = isSelected() ? 1f : 0f;
            hover = approach(hover, targetH, dt * 8.5f);
            press = approach(press, targetP, dt * 16f);
            slide = approach(slide, targetS, dt * 7.5f);
            if (ripple < 1f) ripple = Math.min(1f, ripple + dt * 3.4f);
            repaint();
            return Math.abs(hover - targetH) > 0.005f
                    || Math.abs(press - targetP) > 0.005f
                    || Math.abs(slide - targetS) > 0.005f
                    || ripple < 0.995f;
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                paintButtonSurface(g, this, style, Role.SEGMENT, Position.STANDALONE, hover, press, isSelected(), slide, ripple, rippleX, rippleY);
                float dx = style == EditorTheme.Style.RETRO ? UIScale.scale(1.0f) * press : 0f;
                float dy = style == EditorTheme.Style.TACTILE ? UIScale.scale(2.2f) * press : dx;
                g.translate(dx, dy);
                paintToggleIndicator(g, this, style, slide);
                super.paintComponent(g);
            } finally { g.dispose(); }
        }
    }

    private static void paintToggleIndicator(Graphics2D g, AbstractButton c, EditorTheme.Style style, float slide) {
        boolean dark = FlatLaf.isLafDark();
        Color accent = UIManager.getColor("Component.accentColor");
        Color border = UIManager.getColor("Component.borderColor");
        Color surface = UIManager.getColor("TextPane.background");
        int h = c.getHeight() - UIScale.scale(extraBottomLogical(style));
        if (style == EditorTheme.Style.TACTILE || style == EditorTheme.Style.PAPER) {
            float tw = UIScale.scale(22f), th = UIScale.scale(12.5f);
            float tx = UIScale.scale(8f), ty = (h - th) / 2f;
            Color trackOff = mix(border, surface, 0.42f);
            Color track = mix(trackOff, accent, slide);
            g.setColor(track);
            g.fill(new RoundRectangle2D.Float(tx, ty, tw, th, th, th));
            if (style == EditorTheme.Style.TACTILE) {
                g.setStroke(new BasicStroke(UIScale.scale(1.3f)));
                g.setColor(dark ? new Color(0x0E100C) : new Color(0x23271E));
                g.draw(new RoundRectangle2D.Float(tx, ty, tw, th, th, th));
            }
            float knob = th - UIScale.scale(3.4f);
            float kx = tx + UIScale.scale(1.7f) + (tw - knob - UIScale.scale(3.4f)) * slide;
            float ky = ty + UIScale.scale(1.7f);
            g.setColor(withAlpha(Color.BLACK, 45));
            g.fill(new Ellipse2D.Float(kx, ky + UIScale.scale(0.8f), knob, knob));
            g.setColor(Color.WHITE);
            g.fill(new Ellipse2D.Float(kx, ky, knob, knob));
        } else if (style == EditorTheme.Style.RETRO) {
            float d = UIScale.scale(7.5f);
            float lx = UIScale.scale(9.5f), ly = (h - d) / 2f;
            Color ledOff = dark ? new Color(0x4B4E54) : new Color(0x9E9B92);
            Color ledOn = dark ? new Color(0x4ADE80) : new Color(0x16A34A);
            if (slide > 0.1f) {
                g.setColor(withAlpha(ledOn, Math.round(90 * slide)));
                g.fill(new Ellipse2D.Float(lx - UIScale.scale(1.5f), ly - UIScale.scale(1.5f), d + UIScale.scale(3f), d + UIScale.scale(3f)));
            }
            g.setColor(mix(ledOff, ledOn, slide));
            g.fill(new Ellipse2D.Float(lx, ly, d, d));
            g.setColor(withAlpha(Color.WHITE, 140));
            g.fill(new Ellipse2D.Float(lx + UIScale.scale(1.6f), ly + UIScale.scale(1.4f), UIScale.scale(2f), UIScale.scale(2f)));
            g.setStroke(new BasicStroke(UIScale.scale(0.9f)));
            g.setColor(withAlpha(Color.BLACK, 130));
            g.draw(new Ellipse2D.Float(lx, ly, d, d));
        } else {
            float d = UIScale.scale(7f);
            float lx = UIScale.scale(10f), ly = (h - d) / 2f;
            if (slide > 0.1f) {
                g.setColor(withAlpha(accent, Math.round(65 * slide)));
                g.fill(new Ellipse2D.Float(lx - UIScale.scale(2f), ly - UIScale.scale(2f), d + UIScale.scale(4f), d + UIScale.scale(4f)));
            }
            g.setColor(mix(withAlpha(border, 220), accent, slide));
            g.fill(new Ellipse2D.Float(lx, ly, d, d));
        }
    }

    private static void paintButtonSurface(Graphics2D g, AbstractButton c, EditorTheme.Style style, Role role,
                                           Position pos, float hover, float press, boolean selected, float slide,
                                           float ripple, int rx, int ry) {
        boolean dark = FlatLaf.isLafDark();
        Color base = UIManager.getColor("Panel.background");
        Color surface = UIManager.getColor("TextPane.background");
        Color accent = UIManager.getColor("Component.accentColor");
        Color border = UIManager.getColor("Component.borderColor");
        int w = c.getWidth(), h = c.getHeight();
        if (w <= 2 || h <= 2) return;

        // 1. 复古按键编辑器（Uiverse Neobrutalism 双色立体机械键帽）
        if (style == EditorTheme.Style.TACTILE) {
            float lip = UIScale.scale(3.0f);
            float pad = UIScale.scale(0.8f);
            float bleed = UIScale.scale(2.4f);
            float sx = (pos == Position.MIDDLE || pos == Position.RIGHT) ? -bleed : pad;
            float sr = (pos == Position.LEFT || pos == Position.MIDDLE) ? w + bleed : w - pad;
            float bw = sr - sx;
            float bh = h - lip - pad * 2;
            float arc = UIScale.scale(10f);
            Color ink = dark ? new Color(0x0C0E0A) : new Color(0x23271E);
            Color lipColor = role == Role.PRIMARY
                    ? mix(accent, Color.BLACK, 0.35f)
                    : (dark ? new Color(0x141711) : mix(border, ink, 0.45f));
            // 底部厚实键帽底座（始终固定在底，按压时顶面下沉盖住底座）
            Path2D baseShape = roundedShape(sx, pad + lip, bw, bh, arc, pos);
            g.setColor(c.isEnabled() ? lipColor : withAlpha(lipColor, 90));
            g.fill(baseShape);
            g.setStroke(new BasicStroke(UIScale.scale(1.6f)));
            g.setColor(c.isEnabled() ? ink : withAlpha(ink, 90));
            g.draw(baseShape);

            float dy = lip * press * 0.85f;
            Color fill;
            if (role == Role.PRIMARY) {
                fill = mix(accent, dark ? Color.WHITE : Color.BLACK, hover * 0.08f + press * 0.12f);
            } else if (role == Role.SEGMENT) {
                fill = mix(surface, mix(surface, accent, 0.24f), Math.max(slide, hover * 0.45f));
            } else {
                fill = mix(surface, mix(surface, accent, 0.14f), hover);
            }
            if (!c.isEnabled()) fill = mix(base, surface, 0.45f);
            Path2D cap = roundedShape(sx, pad + dy, bw, bh, arc, pos);
            g.setColor(fill);
            g.fill(cap);
            // 键帽顶部微高光
            if (c.isEnabled() && !dark) {
                float hl = (pos == Position.MIDDLE || pos == Position.RIGHT) ? 0f : pad + UIScale.scale(4);
                float hr = (pos == Position.LEFT || pos == Position.MIDDLE) ? w : w - pad - UIScale.scale(4);
                g.setColor(new Color(255, 255, 255, role == Role.PRIMARY ? 60 : 140));
                g.draw(new Line2D.Float(hl, pad + dy + UIScale.scale(1.2f), hr, pad + dy + UIScale.scale(1.2f)));
            }
            g.setStroke(new BasicStroke(UIScale.scale(1.6f)));
            g.setColor(c.isEnabled() ? ink : withAlpha(ink, 90));
            g.draw(cap);
            if (pos == Position.MIDDLE || pos == Position.RIGHT) {
                g.setColor(c.isEnabled() ? withAlpha(ink, 170) : withAlpha(ink, 80));
                g.fillRect(0, Math.round(pad + dy), Math.max(1, UIScale.scale(1)), Math.round(bh + lip - dy));
            }
            return;
        }

        // 2. 复古机械台（经典合成器 / Win95 双层 3D Bevel 机械按键）
        if (style == EditorTheme.Style.RETRO) {
            boolean joinLeft = pos == Position.MIDDLE || pos == Position.RIGHT;
            boolean joinRight = pos == Position.LEFT || pos == Position.MIDDLE;
            int bw = joinRight ? w : w - 1;
            int bh = h - 1;
            boolean sunken = press > 0.45f || (role == Role.SEGMENT && selected && press < 0.2f);
            Color fill = role == Role.PRIMARY
                    ? mix(accent, dark ? Color.WHITE : Color.BLACK, hover * 0.08f + press * 0.12f)
                    : mix(mix(base, surface, 0.62f), surface, hover * 0.65f);
            if (!c.isEnabled()) fill = mix(base, surface, 0.25f);
            g.setColor(fill);
            g.fillRect(0, 0, bw, bh);
            Color hi = dark ? new Color(0x565963) : Color.WHITE;
            Color lo = dark ? new Color(0x101114) : new Color(0x69665E);
            Color tl = sunken ? lo : hi;
            Color br = sunken ? hi : lo;
            int s2 = Math.max(2, UIScale.scale(2));
            g.setColor(tl);
            g.fillRect(0, 0, bw, s2);
            if (!joinLeft) g.fillRect(0, 0, s2, bh);
            g.setColor(br);
            g.fillRect(0, bh - s2, bw, s2);
            if (!joinRight) g.fillRect(bw - s2, 0, s2, bh);
            // 内层微光面
            if (!sunken && role != Role.PRIMARY) {
                g.setColor(withAlpha(hi, dark ? 40 : 110));
                int ix = joinLeft ? 0 : s2;
                int iw = bw - ix - (joinRight ? 0 : s2);
                g.drawRect(ix, s2, Math.max(0, iw - 1), bh - s2 * 2 - 1);
            }
            // 主按钮右上角迷你机械指示点
            if (role == Role.PRIMARY && c.isEnabled()) {
                float d = UIScale.scale(4f);
                g.setColor(dark ? new Color(0xFEF08A) : new Color(0xFDE047));
                g.fill(new Ellipse2D.Float(bw - UIScale.scale(8f), UIScale.scale(4.5f), d, d));
            }
            g.setColor(withAlpha(Color.BLACK, dark ? 150 : 80));
            g.drawLine(0, 0, bw - 1, 0);
            g.drawLine(0, bh - 1, bw - 1, bh - 1);
            if (!joinLeft) g.drawLine(0, 0, 0, bh - 1);
            if (!joinRight) g.drawLine(bw - 1, 0, bw - 1, bh - 1);
            if (joinLeft) {
                g.setColor(withAlpha(Color.BLACK, dark ? 120 : 65));
                g.fillRect(0, s2, Math.max(1, UIScale.scale(1)), bh - s2 * 2);
            }
            return;
        }

        // 3. 现代与特色风格（CLASSIC / PAPER / STUDIO / MICA / NOTEBOOK / STICKY）
        float pad = UIScale.scale(1f);
        float bleed = UIScale.scale(2.5f);
        float sx = (pos == Position.MIDDLE || pos == Position.RIGHT) ? -bleed : pad;
        float sr = (pos == Position.LEFT || pos == Position.MIDDLE) ? w + bleed : w - pad;
        float bw = sr - sx;
        float bh = h - pad * 2f;
        float arc = (role == Role.PILL || (role == Role.SEGMENT && style == EditorTheme.Style.PAPER))
                ? bh
                : (style == EditorTheme.Style.STUDIO ? UIScale.scale(4f) : UIScale.scale(Math.max(4f, style.arc * 1.2f)));
        Path2D shape = roundedShape(sx, pad, bw, bh, arc, pos);

        // 主保存按钮（渐变 + 顶部内高光 + 悬停微流光 + 点击水波纹）
        if (role == Role.PRIMARY) {
            Color top = mix(accent, Color.WHITE, dark ? 0.12f : 0.14f);
            Color bot = mix(accent, Color.BLACK, 0.10f);
            if (hover > 0.01f) {
                top = mix(top, Color.WHITE, hover * 0.12f);
                bot = mix(bot, Color.WHITE, hover * 0.06f);
            }
            if (press > 0.01f) {
                top = mix(top, Color.BLACK, press * 0.15f);
                bot = mix(bot, Color.BLACK, press * 0.15f);
            }
            if (!c.isEnabled()) {
                top = mix(base, border, 0.55f);
                bot = top;
            }
            g.setPaint(new GradientPaint(0, pad, top, 0, pad + bh, bot));
            g.fill(shape);
            // 顶部内高光边（Apple / Linear 精致感，严格裁剪在按钮轮廓内）
            if (c.isEnabled()) {
                Shape oldClip = g.getClip();
                g.clip(shape);
                g.setStroke(new BasicStroke(UIScale.scale(1f)));
                g.setColor(new Color(255, 255, 255, dark ? 48 : 80));
                g.draw(roundedShape(sx + 0.5f, pad + 0.5f, bw - 1f, bh - 1f, Math.max(2f, arc - 1f), pos));
                // 悬停斜向微流光
                if (hover > 0.05f && hover < 0.99f) {
                    float flx = -bw * 0.4f + (bw * 1.8f) * hover;
                    g.setPaint(new GradientPaint(flx, 0, new Color(255, 255, 255, 0),
                            flx + bw * 0.35f, bh, new Color(255, 255, 255, 55), true));
                    g.fillRect(0, 0, w, h);
                }
                paintRipple(g, Color.WHITE, ripple, rx, ry, Math.max(w, h));
                g.setClip(oldClip);
            }
            return;
        }

        // 组合按钮、分段按钮、胶囊按钮或特定风格始终带轻盈底座
        boolean grouped = pos != Position.STANDALONE;
        boolean alwaysBoxed = grouped || role == Role.SEGMENT || role == Role.PILL || role == Role.COMPACT
                || style == EditorTheme.Style.STUDIO || style == EditorTheme.Style.STICKY
                || style == EditorTheme.Style.MICA;
        float fillAlpha = alwaysBoxed ? 1f : Math.max(hover, press);

        if (fillAlpha > 0.01f || slide > 0.01f || ripple < 0.99f) {
            Color restFill = (style == EditorTheme.Style.MICA)
                    ? mix(base, surface, dark ? 0.55f : 0.78f)
                    : (style == EditorTheme.Style.CLASSIC ? mix(base, surface, 0.72f) : surface);
            Color hoverFill = mix(surface, accent, dark ? 0.20f : 0.11f);
            Color pressFill = mix(surface, accent, dark ? 0.30f : 0.18f);
            Color activeFill = mix(surface, accent, dark ? 0.25f : 0.14f);
            Color fill = role == Role.SEGMENT ? mix(restFill, activeFill, slide) : restFill;
            fill = mix(fill, hoverFill, hover * (1f - press * 0.5f));
            fill = mix(fill, pressFill, press);
            if (!alwaysBoxed) fill = withAlpha(fill, Math.round(255 * Math.min(1f, Math.max(fillAlpha, 1f - ripple))));

            g.setColor(fill);
            g.fill(shape);

            // 点击水波纹（裁剪在按钮轮廓内）
            if (ripple < 0.99f && c.isEnabled()) {
                Shape oldClip = g.getClip();
                g.clip(shape);
                paintRipple(g, accent, ripple, rx, ry, Math.max(w, h));
                g.setClip(oldClip);
            }

            // 风格专属细节装饰
            if (style == EditorTheme.Style.STICKY) {
                float dash = UIScale.scale(3.4f);
                g.setStroke(new BasicStroke(UIScale.scale(1f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND,
                        10f, new float[] {dash, dash * 0.75f}, 0f));
                g.setColor(mix(border, accent, Math.max(hover, slide) * 0.65f));
                g.draw(shape);
                // 迷你便签右上角折角细节
                if (pos == Position.STANDALONE || pos == Position.RIGHT) {
                    float f = UIScale.scale(5f);
                    float rxEdge = w - pad;
                    Path2D dogEar = new Path2D.Float();
                    dogEar.moveTo(rxEdge - f, pad);
                    dogEar.lineTo(rxEdge, pad + f);
                    dogEar.lineTo(rxEdge - f, pad + f);
                    dogEar.closePath();
                    g.setColor(withAlpha(accent, dark ? 75 : 55));
                    g.fill(dogEar);
                }
            } else if (style == EditorTheme.Style.MICA) {
                // Fluent 2 顶光渐变描边（顶部亮、底部稳）
                Color topBorder = dark ? new Color(255, 255, 255, 36) : new Color(255, 255, 255, 210);
                Color botBorder = mix(border, accent, Math.max(hover, slide) * 0.55f);
                g.setStroke(new BasicStroke(UIScale.scale(1f)));
                g.setPaint(new GradientPaint(0, pad, topBorder, 0, pad + bh, botBorder));
                g.draw(shape);
            } else if (style == EditorTheme.Style.STUDIO) {
                g.setStroke(new BasicStroke(UIScale.scale(1f)));
                g.setColor(mix(border, accent, Math.max(hover, slide) * 0.75f));
                g.draw(shape);
                // 工程四角准星角标（hover/选中时平滑展开，仅画在外侧角）
                float amt = Math.max(hover, slide);
                if (amt > 0.05f) {
                    float len = UIScale.scale(4.5f) * amt;
                    g.setColor(withAlpha(accent, Math.round(230 * amt)));
                    if (pos == Position.STANDALONE || pos == Position.LEFT) {
                        g.draw(new Line2D.Float(pad, pad, pad + len, pad));
                        g.draw(new Line2D.Float(pad, pad, pad, pad + len));
                    }
                    if (pos == Position.STANDALONE || pos == Position.RIGHT) {
                        float rxEdge = w - pad;
                        g.draw(new Line2D.Float(rxEdge, pad + bh, rxEdge - len, pad + bh));
                        g.draw(new Line2D.Float(rxEdge, pad + bh, rxEdge, pad + bh - len));
                    }
                }
            } else if (style == EditorTheme.Style.NOTEBOOK) {
                g.setStroke(new BasicStroke(UIScale.scale(1f)));
                g.setColor(withAlpha(mix(border, accent, Math.max(hover, slide) * 0.5f),
                        alwaysBoxed ? 200 : Math.round(160 * hover)));
                g.draw(shape);
                // 左侧优雅书签竖条（hover 平滑伸展）
                if (pos == Position.STANDALONE && role != Role.ICON && role != Role.PILL) {
                    float barH = bh * (0.38f + 0.34f * Math.max(hover, slide));
                    float by = pad + (bh - barH) / 2f;
                    g.setColor(withAlpha(accent, Math.round(150 + 95 * Math.max(hover, slide))));
                    g.fill(new RoundRectangle2D.Float(pad + UIScale.scale(3f), by, UIScale.scale(2.4f), barH, UIScale.scale(2f), UIScale.scale(2f)));
                }
            } else if (style == EditorTheme.Style.PAPER) {
                g.setStroke(new BasicStroke(UIScale.scale(1f)));
                g.setColor(withAlpha(mix(border, accent, Math.max(hover, slide) * 0.55f),
                        alwaysBoxed ? 210 : Math.round(150 * hover)));
                g.draw(shape);
                // 纸本文字按钮悬停时底部焦糖金细线（限定在平直底边内，图标/圆钮不画，避免戳出圆角）
                if (hover > 0.05f && role == Role.GHOST) {
                    float flatSpan = Math.max(0f, (w - pad * 2f) - Math.min(arc, bh));
                    if (flatSpan > UIScale.scale(6f)) {
                        float half = (flatSpan * 0.44f) * hover;
                        float cx = w / 2f;
                        Shape oldClip = g.getClip();
                        g.clip(shape);
                        g.setStroke(new BasicStroke(UIScale.scale(1.4f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        g.setColor(withAlpha(accent, Math.round(205 * hover)));
                        g.draw(new Line2D.Float(cx - half, pad + bh - UIScale.scale(1.2f), cx + half, pad + bh - UIScale.scale(1.2f)));
                        g.setClip(oldClip);
                    }
                }
            } else {
                // CLASSIC 现代极简边框
                g.setStroke(new BasicStroke(UIScale.scale(1f)));
                int alpha = alwaysBoxed ? 215 : Math.round(170 * hover);
                g.setColor(withAlpha(mix(border, accent, Math.max(hover, slide) * 0.55f), alpha));
                g.draw(shape);
            }
        }

        // 组合按钮内部单条柔和分割线（相邻按钮零缝隙，仅右侧/中间在左边缘画 1px 分隔）
        if (pos == Position.MIDDLE || pos == Position.RIGHT) {
            g.setColor(withAlpha(border, 175));
            g.fillRect(0, Math.round(pad + UIScale.scale(3f)), Math.max(1, UIScale.scale(1)),
                    Math.max(1, Math.round(bh - UIScale.scale(6f))));
        }

        if (c.hasFocus() && c.isFocusOwner()) {
            g.setStroke(new BasicStroke(UIScale.scale(1.4f)));
            g.setColor(withAlpha(accent, 185));
            g.draw(shape);
        }
    }

    private static void paintRipple(Graphics2D g, Color tint, float progress, int x, int y, int maxDim) {
        if (progress >= 0.99f) return;
        float radius = maxDim * (0.15f + 0.95f * progress);
        int alpha = Math.round(68 * (1f - progress) * (1f - progress));
        if (alpha <= 1) return;
        g.setColor(withAlpha(tint, alpha));
        g.fill(new Ellipse2D.Float(x - radius, y - radius, radius * 2f, radius * 2f));
    }

    static Color primaryInk(boolean dark) {
        return dark ? new Color(0x0F172A) : Color.WHITE;
    }

    /** 风格化工具栏面板：绘制蓝图网格、纸本双线眉线、机械台 3D 凸起、便签虚线等。 */
    static final class ToolbarPanel extends JPanel {
        private EditorTheme.Style style = EditorTheme.Style.CLASSIC;

        ToolbarPanel() {
            setLayout(new BoxLayout(this, BoxLayout.X_AXIS));
            setOpaque(false);
        }

        void setEditorStyle(EditorTheme.Style style) {
            this.style = style == null ? EditorTheme.Style.CLASSIC : style;
            int padTop = style == EditorTheme.Style.PAPER ? 4 : 5;
            int padBot = style == EditorTheme.Style.PAPER ? 9 : 6;
            setBorder(BorderFactory.createEmptyBorder(UIScale.scale(padTop), UIScale.scale(6),
                    UIScale.scale(padBot), UIScale.scale(6)));
            revalidate();
            repaint();
        }

        @Override protected void paintComponent(Graphics g0) {
            super.paintComponent(g0);
            Graphics2D g = (Graphics2D) g0.create();
            try {
                boolean dark = FlatLaf.isLafDark();
                Color base = UIManager.getColor("Panel.background");
                Color surface = UIManager.getColor("TextPane.background");
                Color line = UIManager.getColor("Component.borderColor");
                Color accent = UIManager.getColor("Component.accentColor");
                int w = getWidth(), h = getHeight();
                if (style == EditorTheme.Style.STUDIO) {
                    g.setColor(withAlpha(accent, dark ? 20 : 14));
                    int step = UIScale.scale(14);
                    for (int x = 0; x < w; x += step) g.drawLine(x, 0, x, h);
                    for (int y = 0; y < h; y += step) g.drawLine(0, y, w, y);
                    g.setColor(line);
                    g.fillRect(0, h - UIScale.scale(1), w, UIScale.scale(1));
                } else if (style == EditorTheme.Style.PAPER) {
                    int s1 = Math.max(1, UIScale.scale(1));
                    int gap = UIScale.scale(3);
                    g.setColor(mix(line, accent, 0.35f));
                    g.fillRect(0, h - s1 - gap - s1, w, s1);
                    g.setColor(withAlpha(line, 180));
                    g.fillRect(0, h - s1, w, s1);
                } else if (style == EditorTheme.Style.TACTILE) {
                    g.setColor(dark ? new Color(0x0E100C) : new Color(0x272B22));
                    g.fillRect(0, h - UIScale.scale(2), w, UIScale.scale(2));
                } else if (style == EditorTheme.Style.RETRO) {
                    g.setColor(mix(base, surface, 0.35f));
                    g.fillRect(0, 0, w, h);
                    int s = Math.max(1, UIScale.scale(2));
                    g.setColor(dark ? new Color(0x52555D) : Color.WHITE);
                    g.fillRect(0, 0, w, s);
                    g.fillRect(0, 0, s, h);
                    g.setColor(dark ? new Color(0x111215) : new Color(0x7A7770));
                    g.fillRect(0, h - s, w, s);
                    g.fillRect(w - s, 0, s, h);
                } else if (style == EditorTheme.Style.STICKY) {
                    g.setStroke(new BasicStroke(UIScale.scale(1.2f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND,
                            10f, new float[] {UIScale.scale(5f), UIScale.scale(4f)}, 0f));
                    g.setColor(withAlpha(accent, 140));
                    g.drawLine(0, h - 1, w, h - 1);
                } else if (style == EditorTheme.Style.NOTEBOOK) {
                    g.setColor(mix(line, accent, 0.28f));
                    g.fillRect(0, h - UIScale.scale(1), w, UIScale.scale(1));
                }
            } finally { g.dispose(); }
        }
    }

    /** 风格化文档容器边框：装订孔、胶带便签、硬质偏移投影、3D 凹槽、云母卡片。 */
    static final class DocumentChromeBorder extends AbstractBorder {
        private final EditorTheme.Style style;

        DocumentChromeBorder(EditorTheme.Style style) {
            this.style = style == null ? EditorTheme.Style.CLASSIC : style;
        }

        @Override public Insets getBorderInsets(Component c) {
            int s1 = Math.max(1, UIScale.scale(1));
            switch (style) {
                case NOTEBOOK: return new Insets(s1, UIScale.scale(22), s1, s1);
                case STICKY: return new Insets(UIScale.scale(12), s1, UIScale.scale(3), UIScale.scale(3));
                case TACTILE: return new Insets(UIScale.scale(2), UIScale.scale(2), UIScale.scale(6), UIScale.scale(6));
                case RETRO: return new Insets(UIScale.scale(3), UIScale.scale(3), UIScale.scale(3), UIScale.scale(3));
                case PAPER: return new Insets(UIScale.scale(2), UIScale.scale(2), UIScale.scale(3), UIScale.scale(2));
                default: return new Insets(s1, s1, s1, s1);
            }
        }

        @Override public void paintBorder(Component c, Graphics g0, int x, int y, int w, int h) {
            Graphics2D g = (Graphics2D) g0.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                boolean dark = FlatLaf.isLafDark();
                Color base = UIManager.getColor("Panel.background");
                Color surface = UIManager.getColor("TextPane.background");
                Color line = UIManager.getColor("Component.borderColor");
                Color accent = UIManager.getColor("Component.accentColor");

                switch (style) {
                    case NOTEBOOK: {
                        int spine = UIScale.scale(22);
                        g.setColor(mix(base, surface, 0.35f));
                        g.fillRect(x, y, spine, h);
                        g.setColor(withAlpha(accent, dark ? 150 : 120));
                        g.fillRect(x + spine - UIScale.scale(3), y, UIScale.scale(1), h);
                        g.setColor(withAlpha(accent, dark ? 75 : 55));
                        g.fillRect(x + spine - UIScale.scale(6), y, UIScale.scale(1), h);
                        int hole = UIScale.scale(7);
                        int step = UIScale.scale(48);
                        for (int hy = y + UIScale.scale(28); hy < y + h - UIScale.scale(20); hy += step) {
                            int hx = x + UIScale.scale(5);
                            g.setColor(base);
                            g.fillOval(hx, hy, hole, hole);
                            g.setColor(withAlpha(line, 210));
                            g.drawOval(hx, hy, hole, hole);
                        }
                        g.setColor(line);
                        g.drawRect(x, y, w - 1, h - 1);
                        break;
                    }
                    case STICKY: {
                        int top = UIScale.scale(12);
                        int sh = UIScale.scale(3);
                        g.setColor(base);
                        g.fillRect(x, y, w, top);
                        g.setColor(withAlpha(Color.BLACK, dark ? 70 : 28));
                        g.fillRect(x + sh, y + top + sh, w - sh, h - top - sh);
                        g.setColor(mix(line, accent, 0.35f));
                        g.drawRect(x, y + top, w - sh - 1, h - top - sh - 1);
                        int tw = UIScale.scale(96), th = UIScale.scale(16);
                        int tx = x + (w - tw) / 2, ty = y + UIScale.scale(1);
                        Path2D tape = new Path2D.Float();
                        int slant = UIScale.scale(4);
                        tape.moveTo(tx + slant, ty);
                        tape.lineTo(tx + tw, ty);
                        tape.lineTo(tx + tw - slant, ty + th);
                        tape.lineTo(tx, ty + th);
                        tape.closePath();
                        Color tapeColor = dark ? new Color(240, 203, 121, 90) : new Color(245, 200, 92, 145);
                        g.setColor(tapeColor);
                        g.fill(tape);
                        g.setColor(withAlpha(accent, dark ? 110 : 85));
                        g.draw(tape);
                        break;
                    }
                    case TACTILE: {
                        int off = UIScale.scale(4);
                        Color ink = dark ? new Color(0x0E100C) : new Color(0x272B22);
                        g.setColor(base);
                        g.fillRect(x, y + h - off, w, off);
                        g.fillRect(x + w - off, y, off, h);
                        g.setColor(ink);
                        g.fillRect(x + off, y + h - off, w - off, off);
                        g.fillRect(x + w - off, y + off, off, h - off);
                        g.setStroke(new BasicStroke(UIScale.scale(2f)));
                        g.drawRect(x + 1, y + 1, w - off - 2, h - off - 2);
                        break;
                    }
                    case RETRO: {
                        Color hi = dark ? new Color(0x52555D) : Color.WHITE;
                        Color lo = dark ? new Color(0x111215) : new Color(0x6D6A63);
                        Color mid = dark ? new Color(0x222326) : new Color(0xB5B2A8);
                        int s = Math.max(1, UIScale.scale(1));
                        g.setColor(lo);
                        g.fillRect(x, y, w, s * 2);
                        g.fillRect(x, y, s * 2, h);
                        g.setColor(hi);
                        g.fillRect(x, y + h - s * 2, w, s * 2);
                        g.fillRect(x + w - s * 2, y, s * 2, h);
                        g.setColor(mid);
                        g.drawRect(x + s * 2, y + s * 2, w - s * 4 - 1, h - s * 4 - 1);
                        break;
                    }
                    case PAPER: {
                        g.setColor(withAlpha(Color.BLACK, dark ? 60 : 20));
                        g.fillRect(x + 1, y + h - UIScale.scale(2), w - 2, UIScale.scale(2));
                        g.setColor(mix(line, accent, 0.25f));
                        g.drawRect(x, y, w - 1, h - UIScale.scale(2));
                        break;
                    }
                    default: {
                        g.setColor(line);
                        g.drawRect(x, y, w - 1, h - 1);
                        if (style == EditorTheme.Style.MICA && !dark) {
                            g.setColor(new Color(255, 255, 255, 160));
                            g.drawLine(x + 1, y + 1, x + w - 2, y + 1);
                        }
                        break;
                    }
                }
            } finally { g.dispose(); }
        }
    }

    private static float approach(float current, float target, float delta) {
        if (current < target) return Math.min(target, current + delta);
        return Math.max(target, current - delta);
    }
}
