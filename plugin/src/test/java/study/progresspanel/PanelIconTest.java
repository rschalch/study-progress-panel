package study.progresspanel;

import org.junit.jupiter.api.Test;

import javax.swing.Icon;
import javax.swing.ImageIcon;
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
    void iconHoldsNoClassFromThePlugin() {
        // The IDE caches tool window icons in a static cache. Everything inside the icon must come from the JDK
        // (class loader null), or the old plugin cannot be unloaded after an update.
        Icon icon = PanelIcon.create();
        assertNull(icon.getClass().getClassLoader());
        Image image = assertInstanceOf(ImageIcon.class, icon).getImage();
        assertNull(image.getClass().getClassLoader());
        for (Image variant : ((BaseMultiResolutionImage) image).getResolutionVariants()) {
            assertNull(variant.getClass().getClassLoader());
        }
    }

    @Test
    void sizeIs16AndHasThreeSharpVersions() {
        Icon icon = PanelIcon.create();
        assertEquals(16, icon.getIconWidth());
        assertEquals(16, icon.getIconHeight());
        BaseMultiResolutionImage image = (BaseMultiResolutionImage) ((ImageIcon) icon).getImage();
        assertEquals(3, image.getResolutionVariants().size());
        assertEquals(16, image.getResolutionVariant(16, 16).getWidth(null));
        assertEquals(32, image.getResolutionVariant(32, 32).getWidth(null));
        assertEquals(48, image.getResolutionVariant(48, 48).getWidth(null));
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
        // Paint on a 2x screen (scale 2). The JDK must use the 32 px version 1:1, so the pixels equal render(2).
        BufferedImage screen = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = screen.createGraphics();
        g.scale(2, 2);
        PanelIcon.create().paintIcon(null, g, 0, 0);
        g.dispose();
        BufferedImage expected = PanelIcon.render(2);
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 32; x++) {
                assertEquals(expected.getRGB(x, y), screen.getRGB(x, y), "pixel " + x + "," + y);
            }
        }
    }
}
