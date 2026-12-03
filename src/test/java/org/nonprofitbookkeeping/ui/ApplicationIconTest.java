package org.nonprofitbookkeeping.ui;

import org.junit.jupiter.api.Test;
import javax.imageio.ImageIO;
import static org.junit.jupiter.api.Assertions.*;

class ApplicationIconTest
{
    @Test
    void packagedArtworkHasNativeSizesTransparencyAndLegibleBrandColors() throws Exception
    {
        for (int size : new int[] {16, 32, 48, 64, 128, 256, 512})
        {
            try (var input = getClass().getResourceAsStream("/ui/icons/application-" + size + ".png"))
            {
                assertNotNull(input, "Packaged icon " + size);
                var image = ImageIO.read(input);
                assertNotNull(image);
                assertEquals(size, image.getWidth());
                assertEquals(size, image.getHeight());
                assertEquals(0, image.getRGB(0, 0) >>> 24);
                int blue = 0, ivory = 0, gold = 0;
                for (int y = 0; y < size; y++)
                {
                    for (int x = 0; x < size; x++)
                    {
                        int pixel = image.getRGB(x, y);
                        if ((pixel >>> 24) < 220) continue;
                        int r = (pixel >> 16) & 255, g = (pixel >> 8) & 255, b = pixel & 255;
                        if (b > r * 1.5 && b > g) blue++;
                        int darkest = Math.min(r, Math.min(g, b));
                        int brightest = Math.max(r, Math.max(g, b));
                        if (darkest > 185 && brightest - darkest < 45) ivory++;
                        if (r > 150 && g > 80 && r > b * 2 && g > b * 2) gold++;
                    }
                }
                int area = size * size;
                assertTrue(blue >= area / 4 && ivory >= area / 10 && gold >= area / 50,
                        "Ledger artwork must remain visible at " + size + "px");
            }
        }
    }
}
