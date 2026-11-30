package txteditor.windows;

import com.formdev.flatlaf.util.UIScale;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Point;
import java.awt.Rectangle;
import javax.swing.JComponent;
import javax.swing.JTextPane;
import txteditor.core.EditorModel;

/** 只绘制视口内的逻辑行号和折叠标识。 */
final class LineNumberGutter extends JComponent {
    private final EditorModel model;
    private final JTextPane area;
    private boolean showLineNumbers;
    private int foldedHead = -1, foldedClose = -1;

    LineNumberGutter(EditorModel model, JTextPane area) {
        this.model = model;
        this.area = area;
    }

    void setState(boolean visible, int head, int close) {
        showLineNumbers = visible;
        foldedHead = head;
        foldedClose = close;
    }

    @Override public Dimension getPreferredSize() {
        int digits = showLineNumbers ? Math.max(2, String.valueOf(model.getLineCount()).length()) : 0;
        if (foldedHead > 0) digits++;
        return new Dimension(getFontMetrics(area.getFont()).charWidth('0') * digits + UIScale.scale(14), 0);
    }

    @Override protected void paintComponent(Graphics g) {
        Rectangle clip = g.getClipBounds();
        g.setColor(area.getBackground());
        g.fillRect(clip.x, clip.y, clip.width, clip.height);
        g.setFont(area.getFont());
        g.setColor(area.getForeground());
        int line = model.lineAt(area.viewToModel(new Point(area.getInsets().left, clip.y)));
        while (line <= model.getLineCount()) {
            if (foldedHead > 0 && line > foldedHead && line < foldedClose) line = foldedClose;
            try {
                Rectangle bounds = area.modelToView(model.lineStart(line));
                if (bounds == null || bounds.y >= clip.y + clip.height) break;
                String number = line == foldedHead ? showLineNumbers ? line + "…" : "…" : showLineNumbers ? String.valueOf(line) : "";
                line++;
                g.drawString(number, getWidth() - UIScale.scale(7) - g.getFontMetrics().stringWidth(number),
                        bounds.y + bounds.height - g.getFontMetrics().getDescent());
            } catch (javax.swing.text.BadLocationException stale) { break; }
        }
    }
}
