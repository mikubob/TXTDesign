package txteditor.android;

import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.View;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.shape.ShapeAppearanceModel;
import txteditor.core.TextKeys;

/** 给已绑定的原生控件应用可逆的外观，切换时不重建编辑会话。 */
final class EditorAppearance {
    enum Style {
        CLASSIC(TextKeys.STYLE_CLASSIC, 0xfff1f5f9, 0xffffffff, 0xff101722, 0xff192231, 0xff2563eb, 0xff60a5fa, 10, 1),
        PAPER(TextKeys.STYLE_PAPER, 0xffefe4d2, 0xfffff9ec, 0xff252019, 0xff312820, 0xff805032, 0xffe6b38a, 18, 1),
        STUDIO(TextKeys.STYLE_STUDIO, 0xffddeaf8, 0xfff4f9ff, 0xff142337, 0xff1a2c43, 0xff215491, 0xffa7cfff, 2, 1),
        TACTILE(TextKeys.STYLE_TACTILE, 0xffe6e2d5, 0xfffbf7e9, 0xff252722, 0xff30332c, 0xff495b32, 0xffcfdda4, 5, 2),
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
    private final float density;
    private final boolean dark;
    private Style applied = Style.CLASSIC;

    EditorAppearance(View[] surfaces, MaterialButton[] buttons) {
        this.surfaces = surfaces;
        this.buttons = buttons;
        original = new Drawable[surfaces.length];
        for (int i = 0; i < surfaces.length; i++) original[i] = surfaces[i].getBackground();
        originalButtons = new ButtonStyle[buttons.length];
        for (int i = 0; i < buttons.length; i++) originalButtons[i] = new ButtonStyle(buttons[i]);
        density = surfaces[0].getResources().getDisplayMetrics().density;
        dark = (surfaces[0].getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    void apply(Style style) {
        if (style == applied) return;
        applied = style;
        if (style == Style.CLASSIC) {
            for (int i = 0; i < surfaces.length; i++) setSurface(surfaces[i], original[i]);
            for (int i = 0; i < buttons.length; i++) originalButtons[i].restore(buttons[i]);
            return;
        }
        int base = dark ? style.darkBase : style.lightBase;
        int surface = dark ? style.darkSurface : style.lightSurface;
        int accent = dark ? style.darkAccent : style.lightAccent;
        int border = mix(base, accent, 0.46f);
        int ink = dark ? 0xffe5ecf6 : 0xff172033;
        setSurface(surfaces[0], new ColorDrawable(base));
        setSurface(surfaces[1], panel(base, border, style, false));
        setSurface(surfaces[2], new ColorDrawable(border));
        setSurface(surfaces[3], panel(surface, border, style, true));
        setSurface(surfaces[4], new ColorDrawable(surface));
        setSurface(surfaces[5], panel(base, border, style, false));
        setSurface(surfaces[6], panel(style == Style.STICKY ? surface : base, border, style, false));
        setSurface(surfaces[7], panel(base, border, style, false));
        for (MaterialButton button : buttons) {
            boolean mode = button.getId() == R.id.mode_source || button.getId() == R.id.mode_preview;
            boolean track = mode && (style == Style.PAPER || style == Style.TACTILE || style == Style.RETRO);
            int normal = track ? Color.TRANSPARENT : surface;
            int selected = mix(surface, accent, dark ? 0.32f : 0.22f);
            if (mode && style == Style.PAPER && !dark) selected = surface;
            if (mode && style == Style.TACTILE) selected = mix(surface, accent, 0.38f);
            if (!mode) button.setCornerRadius(px(style.radius));
            button.setStrokeWidth(track && style == Style.PAPER ? 0 : px(style.line));
            button.setStrokeColor(ColorStateList.valueOf(border));
            button.setBackgroundTintList(states(mix(base, surface, 0.5f),
                    mix(surface, accent, 0.22f), selected, normal));
            button.setTextColor(states(mix(ink, base, 0.48f), ink, ink, ink));
            button.setIconTint(button.getTextColors());
            float elevation = style == Style.RETRO && !mode ? px(3) : 0;
            button.setElevation(elevation);
        }
        if (style == Style.PAPER || style == Style.TACTILE || style == Style.RETRO) {
            int track = mix(base, border, style == Style.RETRO ? 0.45f : 0.22f);
            setSurface(surfaces[8], shape(track, border, style == Style.RETRO ? 0 : 20,
                    style == Style.PAPER ? 1 : 2, false));
        } else setSurface(surfaces[8], original[8]);
    }

    private Drawable panel(int fill, int border, Style style, boolean page) {
        if (style == Style.PAPER || style == Style.NOTEBOOK || style == Style.RETRO) {
            int inset = px(style == Style.RETRO ? 3 : 1);
            GradientDrawable inner = shape(fill, border, 0, 1, false);
            boolean doubleBorder = style == Style.PAPER && !page;
            Drawable outer = doubleBorder ? shape(fill, border, 0, 1, false) : new ColorDrawable(border);
            LayerDrawable layers = new LayerDrawable(new Drawable[] {outer, inner});
            if (doubleBorder) {
                layers.setLayerInset(1, inset * 3, inset * 3, inset * 3, inset * 3);
            } else {
                int binding = style == Style.NOTEBOOK && page ? px(7) : inset;
                layers.setLayerInset(1, binding, inset, inset, inset);
            }
            return layers;
        }
        return shape(fill, border, style == Style.STICKY ? 5 : 0, style.line, style == Style.STICKY);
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
