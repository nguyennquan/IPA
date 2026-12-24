package local.runner.autoplay.core;

import static org.junit.Assert.*;

import java.util.Random;
import org.junit.Test;

public class FrameTest {
    @Test public void coloursCanBeShownAgain() {
        Random r = new Random(5);
        Frame f = new Frame(1, 1);
        for (int i = 0; i < 2000; i++) {
            int a = r.nextInt(256), b = r.nextInt(256), c = r.nextInt(256);
            f.set(0, a, b, c);
            int q = f.rgb(0);
            assertEquals(255, q >>> 24);
            assertEquals(a, q >> 16 & 255, 4);
            assertEquals(b, q >> 8 & 255, 4);
            assertEquals(c, q & 255, 4);
        }
    }

    @Test public void readsABufferWithPadding() {
        // two pixels per row, one padding pixel, two rows; red, green / blue, white
        byte[] p = {(byte) 255, 0, 0, 9, 0, (byte) 255, 0, 9, 1, 2, 3, 4, 0, 0, (byte) 255, 9, (byte) 255, (byte) 255, (byte) 255, 9, 5, 6, 7, 8};
        Frame f = new Frame(2, 2);
        f.read(p, 12);
        int[] want = {0xffff0000, 0xff00ff00, 0xff0000ff, 0xffffffff};
        for (int i = 0; i < 4; i++) for (int k = 0; k < 24; k += 8) assertEquals("pixel " + i, want[i] >> k & 255, f.rgb(i) >> k & 255, 4);
    }
}
