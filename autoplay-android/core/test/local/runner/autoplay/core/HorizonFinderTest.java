package local.runner.autoplay.core;

import static org.junit.Assert.*;

import java.util.List;
import local.runner.autoplay.sim.*;
import org.junit.Test;

public class HorizonFinderTest {
    static final int W = 240, H = 520;

    static HorizonFinder watch(int seed, Camera c, double metresPerFrame, int frames) {
        World w = GroundMotionTest.track(seed);
        Renderer r = new Renderer(c);
        HorizonFinder f = new HorizonFinder(0, 0.95);
        Frame[] past = new Frame[3];
        for (int i = 0; i < frames; i++) {
            Frame now = r.render(w, i * 33000000L);
            if (past[i % 3] != null) f.add(past[i % 3], now);
            past[i % 3] = now;
            w.runnerZ += metresPerFrame;
        }
        return f;
    }

    @Test public void findsTheHorizonOnAnyTrack() {
        for (int seed = 1; seed <= 6; seed++) {
            Camera c = Camera.likeClip(W, H, seed % 2 == 0 ? 25 : 34);
            HorizonFinder f = watch(seed, c, 0.33, 24);
            assertTrue("seed " + seed, f.ready());
            assertEquals("seed " + seed, c.horizon(), f.horizon(), 0.025);
        }
    }

    @Test public void saysNothingWhileThePictureStandsStill() {
        assertFalse(watch(3, Camera.likeClip(W, H, 30), 0, 24).ready());
    }

    /** Cards sliding up the screen, as in a shop or a level list. */
    @Test public void ignoresAScrollingMenu() {
        HorizonFinder f = new HorizonFinder(0, 0.95);
        for (int t = 0; t < 24; t++) f.add(menu(t * 14), menu(t * 14 + 42));
        assertFalse(f.ready());
    }

    static Frame menu(int offset) {
        Frame f = new Frame(W, H);
        for (int v = 0; v < H; v++) {
            for (int u = 0; u < W; u++) {
                int y = v + offset, card = y / 90, mark = (int) (((y / 6 * 31 + u / 6 * 17 + card * 7) * 2654435761L) >>> 28 & 15);
                boolean in = y % 90 < 78 && u > 12 && u < 228;
                int c = !in ? 40 : u < 80 ? mark * 17 : 60 + card * 53 % 180;
                f.set(v * W + u, c, c, 255 - c);
            }
        }
        return f;
    }

    @Test public void agreesWithTheLaneLinesInTheRealClip() throws Exception {
        List<Frame> fs = Clip.frames(16, 37);
        HorizonFinder f = new HorizonFinder(-0.6, 0.1);
        for (int i = 2; i < fs.size(); i++) f.add(fs.get(i - 2), fs.get(i));
        assertTrue(f.ready());
        assertEquals(Clip.HORIZON, f.horizon(), 0.08);
    }
}
