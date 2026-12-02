package study.progresspanel;

import com.intellij.ui.LayeredIcon;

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
 * <p>Two facts from the IDE decide the shape of this class (both read from the 2026.3 bytecode):
 * <ul>
 *   <li>The IDE keeps every tool window icon in a static cache ({@code StrokeKt.strokeIconCache}) that holds the
 *   icon strongly and drops it only after it has been idle for a while. An icon loaded from the plugin's SVG points
 *   at the plugin's class loader, so after an update the old plugin could not be unloaded.</li>
 *   <li>The new UI stripe casts the icon to {@code ScalableIcon} ({@code SquareStripeButton}), so a bare
 *   {@code ImageIcon} crashes the tool window registration.</li>
 * </ul>
 * So the icon is a platform {@link LayeredIcon} (a {@code ScalableIcon}) around a plain JDK {@link ImageIcon}
 * (only pixels). Keep it that way: no class of this plugin may end up inside the object {@link #create()} returns.
 */
final class PanelIcon {
    static final int SIZE = 20; // new UI tool window icons are 20x20; the IDE rescales any other size
    static final Color GREEN = new Color(0x43A25A); // readable on the light and the dark theme

    private static final int ART = 16; // the bars were designed on a 16x16 grid and are centred in the 20x20 canvas
    // x, y, height of each bar (width is 2.6); same shapes as the old SVG
    private static final double[][] BARS = {{1.7, 9, 5}, {6.7, 6, 8}, {11.7, 2.2, 11.8}};

    private PanelIcon() {
    }

    static Icon create() {
        return new LayeredIcon(image());
    }

    /** Pure JDK: an icon with 1x, 2x and 3x pixels; the JDK picks the sharpest one for the screen (Retina). */
    static ImageIcon image() {
        return new ImageIcon(new BaseMultiResolutionImage(render(1), render(2), render(3)));
    }

    static BufferedImage render(int scale) {
        BufferedImage image = new BufferedImage(SIZE * scale, SIZE * scale, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.scale(scale, scale);
            g.translate((SIZE - ART) / 2.0, (SIZE - ART) / 2.0);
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
