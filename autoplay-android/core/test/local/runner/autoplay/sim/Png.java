package local.runner.autoplay.sim;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;

public final class Png {
    private Png() { }

    public static void write(int[] rgb, int w, int h, String path) throws IOException {
        BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        im.setRGB(0, 0, w, h, rgb, 0, w);
        ImageIO.write(im, "png", new File(path));
    }
}
