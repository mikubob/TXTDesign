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
        Map<String, String> defaults = new HashMap<String, String>();
        defaults.put("@accentColor", dark ? "#60A5FA" : "#2563EB");
        defaults.put("@background", dark ? "#101722" : "#F1F5F9");
        defaults.put("@foreground", dark ? "#E5ECF6" : "#172033");
        defaults.put("@componentBackground", dark ? "#192231" : "#FFFFFF");
        defaults.put("Component.borderColor", dark ? "#334155" : "#DCE3ED");
        defaults.put("Label.disabledForeground", dark ? "#A3B1C6" : "#58677F");
        defaults.put("TextPane.background", "$TextField.background");
        // 只读预览也是文本面板：不用 FlatLaf 的 disabledBackground，免得和编辑区两块底色。
        defaults.put("TextPane.inactiveBackground", "$TextPane.background");
        defaults.put("TextPane.foreground", "@foreground");
        defaults.put("TextPane.selectionBackground", dark ? "#26486F" : "#DBEAFE");
        defaults.put("TextPane.selectionForeground", "$TextPane.foreground");
        defaults.put("Button.arc", "10");
        defaults.put("Component.arc", "10");
        defaults.put("TextComponent.arc", "10");
        defaults.put("Component.focusWidth", "1");
        defaults.put("Button.margin", "7,12,7,12");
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
