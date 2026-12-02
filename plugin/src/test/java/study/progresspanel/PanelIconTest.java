package study.progresspanel;

import com.intellij.openapi.util.ScalableIcon;
import com.intellij.ui.LayeredIcon;
import com.intellij.ui.icons.StrokeKt;
import org.junit.jupiter.api.Test;

import javax.swing.Icon;
import javax.swing.ImageIcon;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.image.BaseMultiResolutionImage;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PanelIconTest {

    @Test
    void pixelsAreAPlainJdkObject() {
        // Everything inside the icon must come from the JDK (class loader null), or the old plugin cannot be
        // unloaded after an update (the IDE caches tool window icons in a static cache).
        ImageIcon icon = PanelIcon.image();
        assertNull(icon.getClass().getClassLoader());
        Image image = icon.getImage();
        assertNull(image.getClass().getClassLoader());
        for (Image variant : ((BaseMultiResolutionImage) image).getResolutionVariants()) {
            assertNull(variant.getClass().getClassLoader());
        }
    }

    @Test
    void sizeIs20AndHasThreeSharpVersions() {
        ImageIcon icon = PanelIcon.image();
        assertEquals(20, icon.getIconWidth());
        assertEquals(20, icon.getIconHeight());
        BaseMultiResolutionImage image = (BaseMultiResolutionImage) icon.getImage();
        assertEquals(3, image.getResolutionVariants().size());
        assertEquals(20, image.getResolutionVariant(20, 20).getWidth(null));
        assertEquals(40, image.getResolutionVariant(40, 40).getWidth(null));
        assertEquals(60, image.getResolutionVariant(60, 60).getWidth(null));
    }

    @Test
    void drawsOnlyTheIconGreen() {
        BufferedImage image = PanelIcon.render(2);
        int solid = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int argb = image.getRGB(x, y);
                if ((argb >>> 24) == 0xFF) { // fully opaque pixel: must be exactly the icon colour
                    assertEquals(PanelIcon.GREEN.getRGB(), argb);
                    solid++;
                }
            }
        }
        assertTrue(solid > 20, "opaque pixels: " + solid);
    }

    @Test
    void picksTheSharpVersionOnAHighDpiScreen() {
        // Paint on a 2x screen (scale 2). The JDK must use the 40 px version 1:1, so the pixels equal render(2).
        BufferedImage screen = new BufferedImage(40, 40, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = screen.createGraphics();
        g.scale(2, 2);
        PanelIcon.image().paintIcon(null, g, 0, 0);
        g.dispose();
        BufferedImage expected = PanelIcon.render(2);
        for (int y = 0; y < 40; y++) {
            for (int x = 0; x < 40; x++) {
                assertEquals(expected.getRGB(x, y), screen.getRGB(x, y), "pixel " + x + "," + y);
            }
        }
    }

    @Test
    void survivesTheIdeStripePath() {
        // The new UI stripe runs the icon through StrokeKt.toStrokeIcon and then casts it to ScalableIcon
        // (SquareStripeButton). A bare ImageIcon crashed the tool window registration with a ClassCastException.
        Icon icon = PanelIcon.create();
        Icon stroked = StrokeKt.toStrokeIcon(icon, Color.WHITE);
        ScalableIcon scalable = assertInstanceOf(ScalableIcon.class, stroked);
        assertEquals(20, scalable.getIconWidth());
        // and what the IDE caches is a platform class around JDK pixels: nothing of this plugin inside
        assertTrue(stroked.getClass().getName().startsWith("com.intellij."), stroked.getClass().getName());
        for (Icon layer : ((LayeredIcon) stroked).getAllLayers()) {
            assertEquals(ImageIcon.class, layer.getClass());
        }
    }
}
