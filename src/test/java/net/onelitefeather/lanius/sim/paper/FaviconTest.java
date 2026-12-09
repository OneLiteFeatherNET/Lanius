package net.onelitefeather.lanius.sim.paper;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class FaviconTest {

    @Test
    void faviconResourceDecodesAsA64By64Png() throws IOException {
        try (InputStream in = FaviconTest.class.getResourceAsStream("/lanius/favicon.png")) {
            assertNotNull(in, "favicon resource is on the classpath");
            BufferedImage image = ImageIO.read(in);

            assertEquals(64, image.getWidth());
            assertEquals(64, image.getHeight());
        }
    }
}
