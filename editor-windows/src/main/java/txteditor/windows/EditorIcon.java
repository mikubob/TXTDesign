package txteditor.windows;

import com.formdev.flatlaf.icons.FlatAbstractIcon;
import java.awt.*;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import javax.swing.UIManager;

/** 现代极简细线矢量图标（统一 1.65px 圆角笔触，抗锯齿渲染）。 */
final class EditorIcon extends FlatAbstractIcon {
    enum Kind { NEW, OPEN, SAVE, UNDO, REDO, SEARCH, CLOSE, THEME, PREVIEW, OUTLINE, STYLE, CHEVRON_DOWN, SUN, MOON }
    private final Kind kind;
    private final int size;

    EditorIcon(Kind kind) { this(kind, 16); }

    EditorIcon(Kind kind, int size) { super(size, size, null); this.kind = kind; this.size = size; }

    @Override protected void paintIcon(Component c, Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        // FlatAbstractIcon 已对 Graphics2D 施加 UIScale，此处必须按逻辑尺寸 size 缩放，避免高 DPI 下二次放大。
        double scale = size / 20.0;
        if (scale != 1.0) g.scale(scale, scale);
        g.setColor(c.isEnabled() ? c.getForeground() : UIManager.getColor("Label.disabledForeground"));
        g.setStroke(new BasicStroke(1.55f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        switch (kind) {
            case NEW:
                line(g, 11.5, 2.5, 5.5, 2.5, 5.5, 17.5, 15.5, 17.5, 15.5, 6.5, 11.5, 2.5);
                line(g, 11.5, 2.5, 11.5, 6.5, 15.5, 6.5);
                line(g, 8.2, 12, 12.8, 12); line(g, 10.5, 9.7, 10.5, 14.3); break;
            case OPEN:
                line(g, 2.5, 16, 2.5, 5, 8.2, 5, 10, 7, 17.5, 7, 17.5, 9.5);
                line(g, 2.5, 16, 5.2, 9.8, 18.2, 9.8, 15.6, 16, 2.5, 16); break;
            case SAVE:
                line(g, 3.5, 3.5, 13.8, 3.5, 16.5, 6.2, 16.5, 16.5, 3.5, 16.5, 3.5, 3.5);
                line(g, 6.5, 3.5, 6.5, 8, 12.8, 8, 12.8, 3.5);
                line(g, 6.5, 16.5, 6.5, 11.8, 13.5, 11.8, 13.5, 16.5); break;
            case REDO:
                g.translate(20, 0); g.scale(-1, 1);
                // 撤销与重做共用同一路径镜像。
            case UNDO:
                line(g, 7.2, 4.5, 3.5, 8.2, 7.2, 11.9);
                line(g, 3.8, 8.2, 12.2, 8.2);
                g.draw(new Arc2D.Double(8.2, 8.2, 8.3, 7.6, -90, 180, Arc2D.OPEN));
                line(g, 9.5, 15.8, 12.2, 15.8); break;
            case SEARCH:
                g.draw(new Ellipse2D.Double(3.2, 3.2, 10.6, 10.6));
                line(g, 12.4, 12.4, 16.8, 16.8); break;
            case CLOSE:
                line(g, 5.5, 5.5, 14.5, 14.5); line(g, 14.5, 5.5, 5.5, 14.5); break;
            case THEME:
                g.draw(new Ellipse2D.Double(3.8, 3.8, 12.4, 12.4));
                g.fill(new Arc2D.Double(3.8, 3.8, 12.4, 12.4, 90, 180, Arc2D.PIE)); break;
            case PREVIEW:
                g.draw(new RoundRectangle2D.Double(2.8, 4.0, 14.4, 12.0, 2.5, 2.5));
                line(g, 10.0, 4.0, 10.0, 16.0);
                line(g, 12.5, 8.0, 14.8, 8.0); line(g, 12.5, 11.5, 14.2, 11.5); break;
            case OUTLINE:
                line(g, 4.0, 5.5, 16.0, 5.5);
                line(g, 6.5, 10.0, 16.0, 10.0);
                line(g, 6.5, 14.5, 13.5, 14.5); break;
            case STYLE:
                g.draw(new RoundRectangle2D.Double(3.2, 3.2, 6.0, 6.0, 2.0, 2.0));
                g.draw(new RoundRectangle2D.Double(10.8, 3.2, 6.0, 6.0, 2.0, 2.0));
                g.draw(new RoundRectangle2D.Double(3.2, 10.8, 6.0, 6.0, 2.0, 2.0));
                g.draw(new Ellipse2D.Double(11.0, 11.0, 5.6, 5.6)); break;
            case CHEVRON_DOWN:
                line(g, 6.0, 8.0, 10.0, 12.2, 14.0, 8.0); break;
            case SUN:
                g.draw(new Ellipse2D.Double(6.6, 6.6, 6.8, 6.8));
                double[][] rays = {{10, 2.5, 10, 4.3}, {10, 15.7, 10, 17.5}, {2.5, 10, 4.3, 10}, {15.7, 10, 17.5, 10},
                        {4.7, 4.7, 6.0, 6.0}, {14.0, 14.0, 15.3, 15.3}, {15.3, 4.7, 14.0, 6.0}, {6.0, 14.0, 4.7, 15.3}};
                for (double[] r : rays) g.draw(new Line2D.Double(r[0], r[1], r[2], r[3]));
                break;
            case MOON:
                Path2D moon = new Path2D.Double();
                moon.moveTo(11.8, 3.2);
                moon.curveTo(7.4, 3.6, 4.1, 7.3, 4.6, 11.7);
                moon.curveTo(5.1, 15.8, 9.3, 17.8, 13.4, 16.0);
                moon.curveTo(14.5, 15.5, 15.4, 14.7, 16.0, 13.7);
                moon.curveTo(12.4, 14.0, 9.3, 11.2, 9.8, 7.5);
                moon.curveTo(10.0, 5.8, 10.8, 4.3, 11.8, 3.2);
                moon.closePath();
                g.draw(moon); break;
            default: throw new AssertionError(kind);
        }
    }

    private static void line(Graphics2D g, double... points) {
        Path2D path = new Path2D.Double(); path.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) path.lineTo(points[i], points[i + 1]);
        g.draw(path);
    }
}
