package txteditor.windows;

import com.formdev.flatlaf.util.UIScale;
import java.awt.FlowLayout;
import java.awt.Point;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import javax.swing.*;
import txteditor.core.TextKeys;

/** 最近文件及源码位置，供文件菜单与标签条共用。 */
final class RecentFiles {
    private static final int RECENT_LIMIT = 8;
    final JMenu menu = new JMenu(TextKeys.RECENT_FILES);
    final JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEADING, UIScale.scale(4), 0));
    private final Map<Path, Point> recentPositions = new HashMap<Path, Point>();
    private final List<Path> recent = new ArrayList<Path>();
    private final Consumer<Path> open;

    RecentFiles(Consumer<Path> open) {
        this.open = open;
        bar.setBorder(BorderFactory.createEmptyBorder(UIScale.scale(2), 0, 0, 0));
    }

    Point position(Path path) { return recentPositions.get(path); }

    void remember(Path path, int caret, int top) { recentPositions.put(path, new Point(caret, top)); }

    void load(Properties prefs) {
        for (int i = 0; i < RECENT_LIMIT; i++) {
            String value = prefs.getProperty("recent." + i);
            if (value == null || value.isEmpty()) continue;
            Path path = Paths.get(value);
            if (recent.contains(path)) continue;
            recent.add(path);
            try {
                int caret = Integer.parseInt(prefs.getProperty("recent.caret." + i, "0"));
                int top = Integer.parseInt(prefs.getProperty("recent.top." + i, "0"));
                recentPositions.put(path, new Point(caret, Math.max(0, top)));
            } catch (NumberFormatException invalid) { /* 旧记录与损坏位置均从开头打开。 */ }
        }
        while (recent.size() > RECENT_LIMIT) recent.remove(recent.size() - 1);
        rebuildRecent();
    }

    void add(Path path) {
        recent.remove(path); recent.add(0, path);
        while (recent.size() > RECENT_LIMIT) recentPositions.remove(recent.remove(recent.size() - 1));
        rebuildRecent();
    }

    /** 菜单与顶部标签条共用同一份最近文件列表；存在性在后台查，断开的网络盘不会冻住界面。 */
    private void rebuildRecent() {
        menu.removeAll(); bar.removeAll();
        final List<Path> shown = new ArrayList<Path>(recent);
        final List<JMenuItem> items = new ArrayList<JMenuItem>();
        final List<JButton> chips = new ArrayList<JButton>();
        for (final Path path : shown) {
            String name = path.getFileName() == null ? path.toString() : path.getFileName().toString();
            JMenuItem item = new JMenuItem(name);
            item.setToolTipText(path.toString());
            item.addActionListener(event -> open.accept(path));
            menu.add(item);
            JButton chip = new JButton(ellipsis(name));
            chip.putClientProperty("JButton.buttonType", "toolbar");
            chip.getAccessibleContext().setAccessibleName(name);
            chip.getAccessibleContext().setAccessibleDescription("打开最近文件 " + name);
            chip.addActionListener(event -> open.accept(path));
            bar.add(chip);
            items.add(item);
            chips.add(chip);
        }
        menu.setEnabled(!recent.isEmpty());
        bar.setVisible(!recent.isEmpty());
        bar.revalidate(); bar.repaint();
        if (shown.isEmpty()) return;
        CompletableFuture.supplyAsync(() -> {
            boolean[] exists = new boolean[shown.size()];
            for (int i = 0; i < exists.length; i++) exists[i] = Files.exists(shown.get(i));
            return exists;
        }).thenAccept(exists -> SwingUtilities.invokeLater(() -> {
            if (!recent.equals(shown) || items.size() != exists.length) return; // 列表已换新，等下一轮重排
            for (int i = 0; i < exists.length; i++) {
                items.get(i).setEnabled(exists[i]);
                String tooltip = exists[i] ? shown.get(i).toString() : shown.get(i) + "（文件已移动或删除）";
                items.get(i).setToolTipText(tooltip);
                chips.get(i).setToolTipText(tooltip);
                chips.get(i).setEnabled(exists[i]);
            }
        }));
    }

    private static String ellipsis(String name) {
        return name.length() <= 14 ? name : name.substring(0, 13) + "…";
    }

    void save(Properties prefs) {
        for (int i = 0; i < RECENT_LIMIT; i++) {
            Path path = i < recent.size() ? recent.get(i) : null;
            Point position = recentPositions.get(path);
            if (path == null) prefs.remove("recent." + i);
            else prefs.setProperty("recent." + i, path.toString());
            prefs.setProperty("recent.caret." + i, String.valueOf(position == null ? 0 : position.x));
            prefs.setProperty("recent.top." + i, String.valueOf(position == null ? 0 : position.y));
        }
    }
}
