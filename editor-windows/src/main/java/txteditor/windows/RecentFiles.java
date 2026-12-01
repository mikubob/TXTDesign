package txteditor.windows;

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

/** 最近文件及源码位置，供文件菜单与打开下拉菜单共用。 */
final class RecentFiles {
    private static final int RECENT_LIMIT = 8;
    final JMenu menu = new JMenu(TextKeys.RECENT_FILES);
    final JPopupMenu popup = new JPopupMenu();
    private final Map<Path, Point> recentPositions = new HashMap<Path, Point>();
    private final List<Path> recent = new ArrayList<Path>();
    private final Consumer<Path> open;

    RecentFiles(Consumer<Path> open) {
        this.open = open;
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

    /** 存在性在后台查，断开的网络盘不会冻住界面。 */
    private void rebuildRecent() {
        menu.removeAll(); popup.removeAll();
        final List<Path> shown = new ArrayList<Path>(recent);
        for (Path path : shown) {
            String name = filename(path);
            boolean duplicate = shown.stream().anyMatch(other -> !path.equals(other) && name.equals(filename(other)));
            String label = duplicate ? name + " — " + path.getParent() : name;
            menu.add(item(path, label));
            popup.add(item(path, label));
        }
        menu.setEnabled(!shown.isEmpty());
        if (shown.isEmpty()) {
            JMenuItem empty = new JMenuItem("暂无最近文件");
            empty.setEnabled(false);
            popup.add(empty);
            return;
        }
        CompletableFuture.supplyAsync(() -> {
            boolean[] exists = new boolean[shown.size()];
            for (int i = 0; i < exists.length; i++) exists[i] = Files.exists(shown.get(i));
            return exists;
        }).thenAccept(exists -> SwingUtilities.invokeLater(() -> {
            if (!recent.equals(shown)) return;
            for (int i = 0; i < exists.length; i++) {
                String hint = shown.get(i) + (exists[i] ? "" : "（文件已移动或删除）");
                for (JMenuItem item : new JMenuItem[] {menu.getItem(i), (JMenuItem) popup.getComponent(i)}) {
                    item.setEnabled(exists[i]);
                    item.setToolTipText(hint);
                    item.getAccessibleContext().setAccessibleDescription(hint);
                }
            }
        }));
    }

    private JMenuItem item(Path path, String label) {
        JMenuItem item = new JMenuItem(label);
        item.setToolTipText(path.toString());
        item.addActionListener(event -> open.accept(path));
        return item;
    }

    private static String filename(Path path) {
        return path.getFileName() == null ? path.toString() : path.getFileName().toString();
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
