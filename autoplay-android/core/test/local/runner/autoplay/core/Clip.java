package local.runner.autoplay.core;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.Assume;

/**
 * Real gameplay: the first seconds of assets/reforged/ad_005.mp4 from the user's own APK, as numbered
 * PNG files. The clip is not part of this repository, so these tests are skipped without it.
 */
final class Clip {
    /** Frame numbers that show a new picture; the clip repeats the others. */
    static final int[] DISTINCT = {1, 2, 3, 4, 7, 8, 9, 11, 13, 14, 16, 17, 19, 21, 22, 24, 26, 27, 28, 29, 31, 32, 33, 34, 36, 37};
    /** From the crossing of the two lane lines, measured by hand: row -132 of a 484 px wide picture. */
    static final double HORIZON = -0.27;

    private Clip() { }

    static List<Frame> frames(int first, int last) throws IOException {
        String dir = System.getProperty("clip");
        Assume.assumeTrue("no real clip given (-Dclip=...)", dir != null);
        List<Frame> out = new ArrayList<Frame>();
        for (int i : DISTINCT) {
            if (i < first || i > last) continue;
            BufferedImage src = ImageIO.read(new File(dir, String.format("%03d.png", i)));
            int w = 242, h = 260;
            BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = im.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(src, 0, 0, w, h, null);
            g.dispose();
            Frame f = new Frame(w, h);
            f.tNanos = i * 40000000L;
            for (int p = 0; p < w * h; p++) {
                int c = im.getRGB(p % w, p / w);
                f.set(p, c >> 16 & 255, c >> 8 & 255, c & 255);
            }
            out.add(f);
        }
        return out;
    }
}
