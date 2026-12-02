package study.progresspanel;

import javax.swing.Icon;
import javax.swing.ImageIcon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BaseMultiResolutionImage;
import java.awt.image.BufferedImage;

/**
 * The tool window icon: three green bars, drawn here instead of loaded from an SVG in the plugin.
 *
 * <p>Why: the IDE keeps every tool window icon in a static cache (a Caffeine cache in {@code StrokeKt}) that holds
 * the icon strongly and only lets go after it has been idle for a while. An icon loaded from the plugin's SVG points
 * at the plugin's class loader, so after an update the old plugin could not be unloaded. A plain JDK
 * {@link ImageIcon} holds only pixels, so the cache pins nothing from this plugin.
 *
 * <p>Keep it that way: no class of this plugin may end up inside the object returned by {@link #create()}.
 */
final class PanelIcon {
    static final int SIZE = 16;
    static final Color GREEN = new Color(0x43A25A); // readable on the light and the dark theme

    // x, y, height of each bar (width is 2.6); same shapes as the old SVG
    private static final double[][] BARS = {{1.7, 9, 5}, {6.7, 6, 8}, {11.7, 2.2, 11.8}};

    private PanelIcon() {
    }

    static Icon create() {
        BufferedImage x1 = render(1);
        // 2x and 3x versions: the JDK picks the sharpest one for the screen (Retina)
        return new ImageIcon(new BaseMultiResolutionImage(x1, render(2), render(3)));
    }

    static BufferedImage render(int scale) {
        BufferedImage image = new BufferedImage(SIZE * scale, SIZE * scale, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.scale(scale, scale);
            g.setColor(GREEN);
            g.setStroke(new BasicStroke(1.2f));
            for (double[] bar : BARS) {
                g.draw(new RoundRectangle2D.Double(bar[0], bar[1], 2.6, bar[2], 1.0, 1.0));
            }
        } finally {
            g.dispose();
        }
        return image;
    }
}
