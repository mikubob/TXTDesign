package txteditor.windows;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;
import com.formdev.flatlaf.util.UIScale;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** One palette for the window, standard Swing controls and dialogs. */
final class EditorTheme {
    enum Style {
        CLASSIC(txteditor.core.TextKeys.STYLE_CLASSIC, "#F1F5F9", "#FFFFFF", "#101722", "#192231", "#2563EB", "#60A5FA", 10, 1),
        PAPER(txteditor.core.TextKeys.STYLE_PAPER, "#EFE4D2", "#FFF9EC", "#252019", "#312820", "#805032", "#E6B38A", 18, 1),
        STUDIO(txteditor.core.TextKeys.STYLE_STUDIO, "#DDEAF8", "#F4F9FF", "#142337", "#1A2C43", "#215491", "#A7CFFF", 2, 1),
        TACTILE(txteditor.core.TextKeys.STYLE_TACTILE, "#E6E2D5", "#FBF7E9", "#252722", "#30332C", "#495B32", "#CFDDA4", 5, 2),
        MICA(txteditor.core.TextKeys.STYLE_MICA, "#E0E6ED", "#E9EEF3", "#1C222C", "#242C38", "#465C76", "#B9CBE1", 8, 1),
        NOTEBOOK(txteditor.core.TextKeys.STYLE_NOTEBOOK, "#EAE1DA", "#FFF9F4", "#282126", "#342A30", "#824057", "#F0AECA", 4, 1),
        STICKY(txteditor.core.TextKeys.STYLE_STICKY, "#F3E6BC", "#FFF7D8", "#292318", "#372F1D", "#774D15", "#F0CB79", 12, 1),
        RETRO(txteditor.core.TextKeys.STYLE_RETRO, "#DAD7D0", "#F5F3EC", "#222326", "#2D2E31", "#823C32", "#FFB8AA", 0, 2);

        final String title, lightBase, lightSurface, darkBase, darkSurface, lightAccent, darkAccent;
        final int arc, line;

        Style(String title, String lightBase, String lightSurface, String darkBase, String darkSurface,
              String lightAccent, String darkAccent, int arc, int line) {
            this.title = title;
            this.lightBase = lightBase; this.lightSurface = lightSurface;
            this.darkBase = darkBase; this.darkSurface = darkSurface;
            this.lightAccent = lightAccent; this.darkAccent = darkAccent;
            this.arc = arc; this.line = line;
        }

        static Style read(String name) {
            for (Style style : values()) if (style.name().equals(name)) return style;
            return CLASSIC;
        }

        boolean serif() { return this == PAPER || this == NOTEBOOK; }
    }

    /** 获取 Windows 应用主题；读取失败时保留调用方当前的主题。 */
    static Boolean systemIsDark() {
        Process process = null;
        try {
            process = new ProcessBuilder("reg", "query",
                    "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize", "/v", "AppsUseLightTheme")
                    .redirectErrorStream(true).start();
            if (!process.waitFor(800, java.util.concurrent.TimeUnit.MILLISECONDS) || process.exitValue() != 0) return null;
            try (BufferedReader output = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                for (String line; (line = output.readLine()) != null; ) {
                    int at = line.indexOf("AppsUseLightTheme");
                    if (at >= 0) return line.substring(at).trim().endsWith("0x0");
                }
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return null;
        } catch (IOException unavailable) {
            return null;
        } finally {
            if (process != null) process.destroyForcibly();
        }
        return null;
    }

    static void install(boolean dark) {
        install(dark, Style.CLASSIC);
    }

    static void install(boolean dark, Style style) {
        Map<String, String> defaults = new HashMap<String, String>();
        String accent = dark ? style.darkAccent : style.lightAccent;
        defaults.put("@accentColor", accent);
        defaults.put("@background", dark ? style.darkBase : style.lightBase);
        defaults.put("@foreground", dark ? "#E5ECF6" : "#172033");
        defaults.put("@componentBackground", dark ? style.darkSurface : style.lightSurface);
        defaults.put("Component.borderColor", dark ? "#334155" : "#DCE3ED");
        defaults.put("Label.disabledForeground", dark ? "#A3B1C6" : "#58677F");
        defaults.put("TextPane.background", "$TextField.background");
        // 只读预览也是文本面板：不用 FlatLaf 的 disabledBackground，免得和编辑区两块底色。
        defaults.put("TextPane.inactiveBackground", "$TextPane.background");
        defaults.put("TextPane.foreground", "@foreground");
        defaults.put("TextPane.selectionBackground", dark ? "#26486F" : "#DBEAFE");
        defaults.put("TextPane.selectionForeground", "$TextPane.foreground");
        defaults.put("Button.arc", String.valueOf(style.arc));
        defaults.put("Component.arc", String.valueOf(style.arc));
        defaults.put("TextComponent.arc", String.valueOf(style.arc));
        if (style != Style.CLASSIC) {
            defaults.put("Component.borderColor", "mix(" + accent + ",@background,45%)");
            defaults.put("Component.borderWidth", String.valueOf(style.line));
            defaults.put("Button.pressedBackground", "mix(" + accent + ",@componentBackground,35%)");
            defaults.put("ToggleButton.selectedBackground", "mix(" + accent + ",@componentBackground,26%)");
            if (style == Style.STUDIO || style == Style.MICA) {
                defaults.put("Button.margin", "5,9,5,9");
            }
        }
        defaults.put("Component.focusWidth", "1");
        defaults.putIfAbsent("Button.margin", "7,12,7,12");
        defaults.put("TextField.margin", "7,10,7,10");
        defaults.put("ScrollBar.width", "10");
        defaults.put("ScrollBar.thumbArc", "999");
        defaults.put("ScrollBar.thumbInsets", "2,2,2,2");
        defaults.put("ScrollBar.showButtons", "false");
        defaults.put("TitlePane.menuBarEmbedded", "false");
        defaults.put("[style]Panel.surface", "background: $TextField.background");
        defaults.put("[style]Label.muted", "foreground: $Label.disabledForeground");
        defaults.put("[style]Label.badge", "foreground: $Component.accentColor");
        defaults.put("[style]Button.primary", "background: #2563EB; foreground: #FFFFFF; borderColor: #2563EB; focusedBorderColor: #2563EB; hoverBackground: #1D4ED8; pressedBackground: #1E40AF");
        if (style != Style.CLASSIC) {
            String ink = dark ? "#172033" : "#FFFFFF";
            defaults.put("[style]Button.primary", "background: " + accent + "; foreground: " + ink
                    + "; borderColor: " + accent + "; hoverBackground: " + accent
                    + "; pressedBackground: mix(" + accent + "," + (dark ? "#FFFFFF" : "#000000") + ",82%)");
        }
        FlatLaf.setGlobalExtraDefaults(defaults);
        FlatLaf.setUseNativeWindowDecorations(true);
        if (!(dark ? FlatDarkLaf.setup() : FlatLightLaf.setup())) {
            throw new IllegalStateException("无法初始化 FlatLaf 主题");
        }
        // 每次从逻辑字号计算用户比例，避免切主题时把缩放过的字号再次当作基准。
        java.awt.Font font = javax.swing.text.StyleContext.getDefaultStyleContext()
                .getFont("Microsoft YaHei UI", java.awt.Font.PLAIN, 14);
        javax.swing.UIManager.put("defaultFont", UIScale.applyCustomScaleFactor(new javax.swing.plaf.FontUIResource(font)));
    }

    private EditorTheme() { }
}
