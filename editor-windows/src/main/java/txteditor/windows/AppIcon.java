package txteditor.windows;

import java.awt.*;
import java.awt.geom.GeneralPath;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * TXTDesign 现代极简应用图标（渐变蓝底板 + 折角纸页 + 文本行 + 钢笔/光标徽章）。
 * 运行时直接矢量生成多尺寸窗口图标，同时支持导出多分辨率 Windows .ico。
 */
final class AppIcon {
    private static final int[] WINDOW_SIZES = {16, 20, 24, 32, 48, 64, 128, 256};

    private AppIcon() { }

    static List<Image> windowIcons() {
        List<Image> images = new ArrayList<Image>(WINDOW_SIZES.length);
        for (int size : WINDOW_SIZES) images.add(render(size));
        return images;
    }

    static BufferedImage render(int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            double s = size / 64.0;
            g.scale(s, s);

            // 1. 现代超椭圆风格圆角底板（渐变蓝）
            RoundRectangle2D bg = new RoundRectangle2D.Double(3, 3, 58, 58, 16, 16);
            g.setPaint(new GradientPaint(10, 4, new Color(0x3B82F6), 54, 60, new Color(0x1D4ED8)));
            g.fill(bg);

            // 顶部柔和微光叠加
            Shape oldClip = g.getClip();
            g.setClip(bg);
            g.setPaint(new RadialGradientPaint(20f, 10f, 44f,
                    new float[] {0f, 1f},
                    new Color[] {new Color(255, 255, 255, 72), new Color(255, 255, 255, 0)}));
            g.fillRect(0, 0, 64, 64);
            g.setClip(oldClip);

            // 精致内高光描边
            g.setStroke(new BasicStroke(1.2f));
            g.setColor(new Color(255, 255, 255, 58));
            g.draw(new RoundRectangle2D.Double(3.6, 3.6, 56.8, 56.8, 15.2, 15.2));

            // 2. 纸页投影
            GeneralPath shadow = pagePath(16.5, 14.5, 31, 39, 9.5);
            g.setColor(new Color(15, 23, 42, 64));
            g.fill(shadow);

            // 3. 折角纯白纸页
            GeneralPath page = pagePath(15.5, 12.5, 31, 39, 9.5);
            g.setPaint(new GradientPaint(16, 12, Color.WHITE, 46, 52, new Color(0xEFF6FF)));
            g.fill(page);

            // 4. 折角三角（柔和冰蓝 + 微阴影）
            GeneralPath fold = new GeneralPath();
            fold.moveTo(37.0, 12.5);
            fold.lineTo(46.5, 22.0);
            fold.lineTo(39.0, 22.0);
            fold.quadTo(37.0, 22.0, 37.0, 20.0);
            fold.closePath();
            g.setColor(new Color(0xBFDBFE));
            g.fill(fold);

            // 5. 精致文本行（第一行为蓝色强调标题，其余为冷灰正文）
            g.setStroke(new BasicStroke(2.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(0x2563EB));
            g.draw(new Line2D.Double(21.5, 24.5, 33.0, 24.5));
            g.setColor(new Color(0x64748B));
            g.draw(new Line2D.Double(21.5, 31.5, 39.5, 31.5));
            g.setColor(new Color(0x94A3B8));
            g.draw(new Line2D.Double(21.5, 38.5, 35.0, 38.5));

            // 6. 右下角现代钢笔/编辑徽章（天青高光）
            RoundRectangle2D badge = new RoundRectangle2D.Double(37.0, 36.0, 16.5, 16.5, 6.0, 6.0);
            g.setColor(new Color(15, 23, 42, 55));
            g.fill(new RoundRectangle2D.Double(37.5, 37.2, 16.5, 16.5, 6.0, 6.0));
            g.setPaint(new GradientPaint(37, 36, new Color(0x0EA5E9), 53, 52, new Color(0x0284C7)));
            g.fill(badge);
            g.setStroke(new BasicStroke(1.1f));
            g.setColor(new Color(255, 255, 255, 140));
            g.draw(badge);

            // 徽章内精致斜切钢笔线条
            g.setStroke(new BasicStroke(2.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(Color.WHITE);
            g.draw(new Line2D.Double(42.2, 47.4, 48.6, 41.0));
            g.fill(new RoundRectangle2D.Double(40.9, 46.7, 2.2, 2.2, 1.0, 1.0));
        } finally {
            g.dispose();
        }
        return image;
    }

    private static GeneralPath pagePath(double x, double y, double w, double h, double fold) {
        double r = 3.2;
        GeneralPath p = new GeneralPath();
        p.moveTo(x + r, y);
        p.lineTo(x + w - fold, y);
        p.lineTo(x + w, y + fold);
        p.lineTo(x + w, y + h - r);
        p.quadTo(x + w, y + h, x + w - r, y + h);
        p.lineTo(x + r, y + h);
        p.quadTo(x, y + h, x, y + h - r);
        p.lineTo(x, y + r);
        p.quadTo(x, y, x + r, y);
        p.closePath();
        return p;
    }

    /** 导出包含多尺寸 PNG 帧的标准 Windows ICO 文件。 */
    static void writeIco(Path target) throws IOException {
        int[] sizes = {16, 24, 32, 48, 64, 256};
        byte[][] frames = new byte[sizes.length][];
        for (int i = 0; i < sizes.length; i++) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(render(sizes[i]), "png", out);
            frames[i] = out.toByteArray();
        }
        int headerSize = 6 + 16 * sizes.length;
        int total = headerSize;
        for (byte[] frame : frames) total += frame.length;
        ByteBuffer buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
        buf.putShort((short) 0);
        buf.putShort((short) 1);
        buf.putShort((short) sizes.length);
        int offset = headerSize;
        for (int i = 0; i < sizes.length; i++) {
            int sz = sizes[i];
            buf.put((byte) (sz >= 256 ? 0 : sz));
            buf.put((byte) (sz >= 256 ? 0 : sz));
            buf.put((byte) 0);
            buf.put((byte) 0);
            buf.putShort((short) 1);
            buf.putShort((short) 32);
            buf.putInt(frames[i].length);
            buf.putInt(offset);
            offset += frames[i].length;
        }
        for (byte[] frame : frames) buf.put(frame);
        Files.write(target, buf.array());
    }

    public static void main(String[] args) throws IOException {
        Path out = args.length > 0 ? Paths.get(args[0]) : Paths.get("txteditor.ico");
        writeIco(out);
        if (args.length > 1) {
            ImageIO.write(render(256), "png", Paths.get(args[1]).toFile());
        }
    }
}
