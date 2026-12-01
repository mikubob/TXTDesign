package txteditor.android;

import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.shape.ShapeAppearanceModel;
import com.google.android.material.textfield.TextInputLayout;
import txteditor.core.TextKeys;

/**
 * 给已绑定的原生控件应用可逆的多风格外观与触感微动效，切换时不重建编辑会话。
 * 同步 Windows 端的八款风格视觉特征：装订孔、和纸胶带、蓝图微网格、纸本双线、实体按压与 3D 机械浮雕。
 */
final class EditorAppearance {
    enum Style {
        CLASSIC(TextKeys.STYLE_CLASSIC, 0xfff1f5f9, 0xffffffff, 0xff101722, 0xff192231, 0xff2563eb, 0xff60a5fa, 10, 1),
        PAPER(TextKeys.STYLE_PAPER, 0xffefe4d2, 0xfffff9ec, 0xff252019, 0xff312820, 0xff805032, 0xffe6b38a, 18, 1),
        STUDIO(TextKeys.STYLE_STUDIO, 0xffddeaf8, 0xfff4f9ff, 0xff142337, 0xff1a2c43, 0xff215491, 0xffa7cfff, 2, 1),
        TACTILE(TextKeys.STYLE_TACTILE, 0xffe6e2d5, 0xfffbf7e9, 0xff252722, 0xff30332c, 0xff495b32, 0xffcfdda4, 6, 2),
        MICA(TextKeys.STYLE_MICA, 0xffe0e6ed, 0xffe9eef3, 0xff1c222c, 0xff242c38, 0xff465c76, 0xffb9cbe1, 8, 1),
        NOTEBOOK(TextKeys.STYLE_NOTEBOOK, 0xffeae1da, 0xfffff9f4, 0xff282126, 0xff342a30, 0xff824057, 0xfff0aeca, 4, 1),
        STICKY(TextKeys.STYLE_STICKY, 0xfff3e6bc, 0xfffff7d8, 0xff292318, 0xff372f1d, 0xff774d15, 0xfff0cb79, 12, 1),
        RETRO(TextKeys.STYLE_RETRO, 0xffdad7d0, 0xfff5f3ec, 0xff222326, 0xff2d2e31, 0xff823c32, 0xffffb8aa, 0, 2);

        final String title;
        final int lightBase, lightSurface, darkBase, darkSurface, lightAccent, darkAccent, radius, line;

        Style(String title, int lightBase, int lightSurface, int darkBase, int darkSurface,
              int lightAccent, int darkAccent, int radius, int line) {
            this.title = title;
            this.lightBase = lightBase; this.lightSurface = lightSurface;
            this.darkBase = darkBase; this.darkSurface = darkSurface;
            this.lightAccent = lightAccent; this.darkAccent = darkAccent;
            this.radius = radius; this.line = line;
        }

        static Style read(String value) {
            for (Style style : values()) if (style.name().equals(value)) return style;
            return CLASSIC;
        }

        boolean serif() { return this == PAPER || this == NOTEBOOK; }
    }

    private final View[] surfaces;
    private final Drawable[] original;
    private final MaterialButton[] buttons;
    private final ButtonStyle[] originalButtons;
    private final TextInputLayout[] inputs;
    private final InputStyle[] originalInputs;
    private final float density;
    private final boolean dark;
    private Style applied = Style.CLASSIC;

    EditorAppearance(View[] surfaces, MaterialButton[] buttons, TextInputLayout[] inputs) {
        this.surfaces = surfaces;
        this.buttons = buttons;
        this.inputs = inputs;
        original = new Drawable[surfaces.length];
        for (int i = 0; i < surfaces.length; i++) original[i] = surfaces[i].getBackground();
        originalButtons = new ButtonStyle[buttons.length];
        for (int i = 0; i < buttons.length; i++) {
            originalButtons[i] = new ButtonStyle(buttons[i]);
            installPressMotion(buttons[i]);
        }
        originalInputs = new InputStyle[inputs.length];
        for (int i = 0; i < inputs.length; i++) {
            originalInputs[i] = new InputStyle(inputs[i]);
        }
        density = surfaces[0].getResources().getDisplayMetrics().density;
        dark = (surfaces[0].getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    /** 触感微动效：按压时根据当前风格执行实体位移（TACTILE/RETRO）或柔和回弹缩放（现代风格）。 */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private void installPressMotion(MaterialButton button) {
        final OvershootInterpolator spring = new OvershootInterpolator(1.6f);
        button.setOnTouchListener((v, event) -> {
            if (!v.isEnabled()) return false;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                if (applied == Style.TACTILE) {
                    v.animate().translationX(px(2)).translationY(px(2)).setDuration(70).start();
                } else if (applied == Style.RETRO) {
                    v.animate().translationX(px(1)).translationY(px(1)).setDuration(60).start();
                } else {
                    v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(80).start();
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f)
                        .setDuration(140).setInterpolator(spring).start();
            }
            return false;
        });
    }

    void apply(Style style) {
        if (style == applied) return;
        applied = style;
        if (style == Style.CLASSIC) {
            for (int i = 0; i < surfaces.length; i++) setSurface(surfaces[i], original[i]);
            for (int i = 0; i < buttons.length; i++) originalButtons[i].restore(buttons[i]);
            for (int i = 0; i < inputs.length; i++) originalInputs[i].restore(inputs[i]);
            return;
        }
        int base = dark ? style.darkBase : style.lightBase;
        int surface = dark ? style.darkSurface : style.lightSurface;
        int accent = dark ? style.darkAccent : style.lightAccent;
        int border = mix(base, accent, 0.46f);
        int ink = dark ? 0xffe5ecf6 : 0xff172033;
        int mutedInk = mix(ink, base, 0.42f);
        setSurface(surfaces[0], new ColorDrawable(base));
        setSurface(surfaces[1], new ChromeDrawable(style, false, base, surface, border, accent, dark, density));
        setSurface(surfaces[2], new ColorDrawable(base));
        setSurface(surfaces[3], new ChromeDrawable(style, true, base, surface, border, accent, dark, density));
        setSurface(surfaces[4], new ColorDrawable(surface));
        setSurface(surfaces[5], new ChromeDrawable(style, false, base, surface, border, accent, dark, density));
        setSurface(surfaces[6], new ChromeDrawable(style, false, style == Style.STICKY ? surface : base, surface, border, accent, dark, density));
        // 状态栏仅保留轻盈顶边分割线，避免复古 3D 凸边或粗黑框挤压单行统计文字。
        setSurface(surfaces[7], new TopLineDrawable(base, style == Style.TACTILE ? (dark ? 0xff0e100c : 0xff272b22) : border, density));
        int inputStrokeRest = style == Style.TACTILE ? (dark ? 0xff0e100c : 0xff272b22) : border;
        ColorStateList inputStroke = new ColorStateList(
                new int[][] {{android.R.attr.state_focused}, {-android.R.attr.state_enabled}, {}},
                new int[] {accent, withAlpha(inputStrokeRest, 120), inputStrokeRest});
        float inputRadius = px(style.radius);
        for (TextInputLayout input : inputs) {
            input.setBoxCornerRadii(inputRadius, inputRadius, inputRadius, inputRadius);
            input.setBoxBackgroundColor(surface);
            input.setBoxStrokeColorStateList(inputStroke);
            input.setBoxStrokeWidth(px(style.line));
            input.setBoxStrokeWidthFocused(px(Math.max(2, style.line)));
            input.setEndIconTintList(ColorStateList.valueOf(mutedInk));
            input.setDefaultHintTextColor(ColorStateList.valueOf(mutedInk));
            if (input.getEditText() != null) {
                input.getEditText().setTextColor(ink);
                input.getEditText().setHintTextColor(mutedInk);
            }
        }
        for (MaterialButton button : buttons) {
            boolean mode = button.getId() == R.id.mode_source || button.getId() == R.id.mode_preview;
            boolean primary = button.getId() == R.id.save;
            boolean track = mode && (style == Style.PAPER || style == Style.TACTILE || style == Style.RETRO);
            int normal = primary ? accent : (track ? Color.TRANSPARENT : surface);
            int selected = mix(surface, accent, dark ? 0.32f : 0.22f);
            if (mode && style == Style.PAPER && !dark) selected = surface;
            if (mode && style == Style.TACTILE) selected = mix(surface, accent, 0.38f);
            if (!mode) button.setCornerRadius(px(primary && style == Style.PAPER ? 24 : style.radius));
            int strokeColor = style == Style.TACTILE ? (dark ? 0xff0e100c : 0xff272b22) : border;
            button.setStrokeWidth(primary && style != Style.TACTILE ? 0 : (track && style == Style.PAPER ? 0 : px(style.line)));
            button.setStrokeColor(ColorStateList.valueOf(strokeColor));
            int pressedColor = primary ? mix(accent, dark ? Color.WHITE : Color.BLACK, 0.16f) : mix(surface, accent, 0.24f);
            button.setBackgroundTintList(states(mix(base, surface, 0.5f), pressedColor, selected, normal));
            button.setRippleColor(ColorStateList.valueOf(withAlpha(primary ? Color.WHITE : accent, primary ? 68 : 48)));
            int fg = primary ? (dark ? 0xff0f172a : Color.WHITE) : ink;
            button.setTextColor(states(mix(fg, base, 0.48f), fg, fg, fg));
            button.setIconTint(button.getTextColors());
            float elevation = (style == Style.RETRO || style == Style.TACTILE) && !mode ? px(3)
                    : (primary ? px(3) : (style == Style.MICA ? px(1) : 0));
            button.setElevation(elevation);
        }
        if (style == Style.PAPER || style == Style.TACTILE || style == Style.RETRO) {
            int track = mix(base, border, style == Style.RETRO ? 0.45f : 0.22f);
            int stroke = style == Style.TACTILE ? (dark ? 0xff0e100c : 0xff272b22) : border;
            setSurface(surfaces[8], shape(track, stroke, style == Style.RETRO ? 0 : 20,
                    style == Style.PAPER ? 1 : 2, false));
        } else setSurface(surfaces[8], original[8]);
    }

    /** 原生 Canvas 多风格容器装饰绘制（装订孔、和纸胶带、蓝图微网格、3D 斜面浮雕、双线眉线）。 */
    private static final class ChromeDrawable extends Drawable {
        private final Style style;
        private final boolean page;
        private final int base, fill, border, accent;
        private final boolean dark;
        private final float d;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        ChromeDrawable(Style style, boolean page, int base, int fill, int border, int accent, boolean dark, float density) {
            this.style = style;
            this.page = page;
            this.base = base;
            this.fill = fill;
            this.border = border;
            this.accent = accent;
            this.dark = dark;
            this.d = density;
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            paint.reset();
            paint.setAntiAlias(true);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(page ? fill : base);
            canvas.drawRect(b, paint);

            switch (style) {
                case NOTEBOOK:
                    if (page) {
                        float spine = 16 * d;
                        paint.setColor(mix(base, fill, 0.35f));
                        canvas.drawRect(b.left, b.top, b.left + spine, b.bottom, paint);
                        paint.setColor(withAlpha(accent, dark ? 150 : 120));
                        canvas.drawRect(b.left + spine - 2 * d, b.top, b.left + spine - d, b.bottom, paint);
                        paint.setColor(withAlpha(accent, dark ? 70 : 50));
                        canvas.drawRect(b.left + spine - 4.5f * d, b.top, b.left + spine - 3.5f * d, b.bottom, paint);
                        float r = 2.8f * d;
                        for (float y = b.top + 24 * d; y < b.bottom - 16 * d; y += 36 * d) {
                            float cx = b.left + 6 * d;
                            paint.setStyle(Paint.Style.FILL);
                            paint.setColor(base);
                            canvas.drawCircle(cx, y, r, paint);
                            paint.setStyle(Paint.Style.STROKE);
                            paint.setStrokeWidth(d);
                            paint.setColor(border);
                            canvas.drawCircle(cx, y, r, paint);
                        }
                    } else {
                        paint.setColor(mix(border, accent, 0.25f));
                        canvas.drawRect(b.left, b.bottom - d, b.right, b.bottom, paint);
                    }
                    break;

                case STICKY:
                    if (page) {
                        // 顶部斜切半透明和纸胶带
                        float tw = 72 * d, th = 12 * d, slant = 3 * d;
                        float tx = b.centerX() - tw / 2f, ty = b.top + d;
                        Path tape = new Path();
                        tape.moveTo(tx + slant, ty);
                        tape.lineTo(tx + tw, ty);
                        tape.lineTo(tx + tw - slant, ty + th);
                        tape.lineTo(tx, ty + th);
                        tape.close();
                        paint.setColor(dark ? 0x58F0CB79 : 0x90F5C85C);
                        canvas.drawPath(tape, paint);
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth(d);
                        paint.setColor(withAlpha(accent, 95));
                        canvas.drawPath(tape, paint);
                    } else {
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth(1.2f * d);
                        paint.setPathEffect(new DashPathEffect(new float[] {5 * d, 4 * d}, 0));
                        paint.setColor(withAlpha(accent, 145));
                        canvas.drawLine(b.left, b.bottom - d, b.right, b.bottom - d, paint);
                    }
                    break;

                case STUDIO:
                    if (!page) {
                        paint.setColor(withAlpha(accent, dark ? 22 : 16));
                        paint.setStrokeWidth(d);
                        float step = 14 * d;
                        for (float x = b.left; x < b.right; x += step) canvas.drawLine(x, b.top, x, b.bottom, paint);
                        for (float y = b.top; y < b.bottom; y += step) canvas.drawLine(b.left, y, b.right, y, paint);
                    }
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(d);
                    paint.setColor(border);
                    canvas.drawRect(b.left + 0.5f, b.top + 0.5f, b.right - 0.5f, b.bottom - 0.5f, paint);
                    break;

                case PAPER:
                    if (!page) {
                        paint.setColor(mix(border, accent, 0.35f));
                        canvas.drawRect(b.left, b.bottom - 4 * d, b.right, b.bottom - 3 * d, paint);
                        paint.setColor(withAlpha(border, 180));
                        canvas.drawRect(b.left, b.bottom - d, b.right, b.bottom, paint);
                    } else {
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth(d);
                        paint.setColor(mix(border, accent, 0.25f));
                        canvas.drawRect(b.left + 0.5f, b.top + 0.5f, b.right - 0.5f, b.bottom - 0.5f, paint);
                    }
                    break;

                case TACTILE:
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(2 * d);
                    paint.setColor(dark ? 0xff0e100c : 0xff272b22);
                    canvas.drawRect(b.left + d, b.top + d, b.right - d, b.bottom - d, paint);
                    break;

                case RETRO: {
                    int hi = dark ? 0xff52555d : Color.WHITE;
                    int lo = dark ? 0xff111215 : 0xff6d6a63;
                    int tl = page ? lo : hi;
                    int br = page ? hi : lo;
                    float s = 2 * d;
                    paint.setColor(tl);
                    canvas.drawRect(b.left, b.top, b.right, b.top + s, paint);
                    canvas.drawRect(b.left, b.top, b.left + s, b.bottom, paint);
                    paint.setColor(br);
                    canvas.drawRect(b.left, b.bottom - s, b.right, b.bottom, paint);
                    canvas.drawRect(b.right - s, b.top, b.right, b.bottom, paint);
                    break;
                }

                default: // MICA
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(d);
                    paint.setColor(border);
                    canvas.drawRect(b.left + 0.5f, b.top + 0.5f, b.right - 0.5f, b.bottom - 0.5f, paint);
                    if (!dark && page) {
                        paint.setColor(0x99FFFFFF);
                        canvas.drawLine(b.left + d, b.top + d, b.right - d, b.top + d, paint);
                    }
                    break;
            }
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter colorFilter) { }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    private GradientDrawable shape(int fill, int border, int radius, int width, boolean dashed) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(px(radius));
        if (dashed) drawable.setStroke(px(width), border, px(5), px(3));
        else drawable.setStroke(px(width), border);
        return drawable;
    }

    private static void setSurface(View view, Drawable background) {
        boolean relative = view.isPaddingRelative();
        int start = relative ? view.getPaddingStart() : view.getPaddingLeft();
        int end = relative ? view.getPaddingEnd() : view.getPaddingRight();
        int top = view.getPaddingTop(), bottom = view.getPaddingBottom();
        view.setBackground(background);
        if (relative) view.setPaddingRelative(start, top, end, bottom);
        else view.setPadding(start, top, end, bottom);
    }

    private int px(int dp) { return Math.round(dp * density); }

    private static ColorStateList states(int disabled, int pressed, int checked, int normal) {
        return new ColorStateList(new int[][] {{-android.R.attr.state_enabled}, {android.R.attr.state_pressed},
                {android.R.attr.state_checked}, {}}, new int[] {disabled, pressed, checked, normal});
    }

    private static int mix(int from, int to, float amount) {
        return Color.rgb(Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * amount),
                Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * amount),
                Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * amount));
    }

    private static int withAlpha(int color, int alpha) {
        return Color.argb(Math.max(0, Math.min(255, alpha)), Color.red(color), Color.green(color), Color.blue(color));
    }

    private static final class TopLineDrawable extends Drawable {
        private final int fill, line;
        private final float d;
        private final Paint paint = new Paint();

        TopLineDrawable(int fill, int line, float density) {
            this.fill = fill;
            this.line = line;
            this.d = density;
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            paint.setColor(fill);
            canvas.drawRect(b, paint);
            paint.setColor(line);
            canvas.drawRect(b.left, b.top, b.right, b.top + Math.max(1f, d), paint);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter colorFilter) { }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    private static final class InputStyle {
        private final float tl, tr, br, bl;
        private final int bg, strokeWidth, strokeWidthFocused, boxStrokeColor;
        private final ColorStateList hint, textColors, hintColors;

        InputStyle(TextInputLayout input) {
            tl = input.getBoxCornerRadiusTopStart();
            tr = input.getBoxCornerRadiusTopEnd();
            br = input.getBoxCornerRadiusBottomEnd();
            bl = input.getBoxCornerRadiusBottomStart();
            bg = input.getBoxBackgroundColor();
            boxStrokeColor = input.getBoxStrokeColor();
            strokeWidth = input.getBoxStrokeWidth();
            strokeWidthFocused = input.getBoxStrokeWidthFocused();
            hint = input.getDefaultHintTextColor();
            textColors = input.getEditText() != null ? input.getEditText().getTextColors() : null;
            hintColors = input.getEditText() != null ? input.getEditText().getHintTextColors() : null;
        }

        void restore(TextInputLayout input) {
            input.setBoxCornerRadii(tl, tr, br, bl);
            input.setBoxBackgroundColor(bg);
            input.setBoxStrokeColor(boxStrokeColor);
            input.setBoxStrokeWidth(strokeWidth);
            input.setBoxStrokeWidthFocused(strokeWidthFocused);
            if (hint != null) input.setDefaultHintTextColor(hint);
            if (input.getEditText() != null) {
                if (textColors != null) input.getEditText().setTextColor(textColors);
                if (hintColors != null) input.getEditText().setHintTextColor(hintColors);
            }
        }
    }

    private static final class ButtonStyle {
        private final ShapeAppearanceModel shape;
        private final ColorStateList fill, text, icons, stroke;
        private final int width;
        private final float elevation;

        ButtonStyle(MaterialButton button) {
            shape = button.getShapeAppearanceModel();
            fill = button.getBackgroundTintList(); text = button.getTextColors();
            icons = button.getIconTint(); stroke = button.getStrokeColor();
            width = button.getStrokeWidth(); elevation = button.getElevation();
        }

        void restore(MaterialButton button) {
            button.setShapeAppearanceModel(shape);
            button.setBackgroundTintList(fill); button.setTextColor(text);
            button.setIconTint(icons); button.setStrokeColor(stroke);
            button.setStrokeWidth(width); button.setElevation(elevation);
        }
    }
}
