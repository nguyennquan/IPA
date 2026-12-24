package local.runner.autoplay.core;

import static org.junit.Assert.*;

import java.util.*;
import org.junit.Test;

public class AlbumTest {
    /** A picture that looks different every time. */
    static void paint(Frame f, int i) { Arrays.fill(f.y, (byte) (i * 37)); }

    static Album fill(int pairs, double seconds, double step) {
        Album a = new Album(pairs);
        for (int i = 0; i * step < seconds; i++) {
            Frame f = a.take(4, 4);
            f.tNanos = (long) (i * step * 1e9);
            paint(f, i);
            a.give(f, true);
        }
        return a;
    }

    @Test public void keepsTheLatestPairs() {
        for (double step : new double[] {.017, .033, .05}) {
            List<Frame> p = fill(20, 30, step).pictures();
            assertEquals(40, p.size());
            assertEquals(40, fill(20, 30, step).count());
            for (int k = 0; k < 40; k += 2) assertEquals(.1, (p.get(k + 1).tNanos - p.get(k).tNanos) / 1e9, .035);
            for (int k = 2; k < 40; k += 2) assertTrue(p.get(k).tNanos > p.get(k - 1).tNanos);
            assertTrue("newest " + p.get(39).tNanos / 1e9, p.get(39).tNanos > 29e9);
            // after a run the pictures that follow it must not push out all of the road
            assertEquals("spread", 20, (p.get(39).tNanos - p.get(0).tNanos) / 1e9, 1.5);
        }
    }

    @Test public void usesPicturesAgain() {
        Album a = new Album(3);
        Set<Frame> all = Collections.newSetFromMap(new IdentityHashMap<Frame, Boolean>());
        for (int i = 0; i < 500; i++) {
            Frame f = a.take(4, 4);
            f.tNanos = i * 33000000L;
            paint(f, i);
            all.add(f);
            a.give(f, true);
        }
        assertTrue(all.size() + " pictures made", all.size() <= 10);
    }

    @Test public void keepsOnlyWhatIsWorthKeeping() {
        Album a = new Album(3);
        for (int i = 0; i < 200; i++) {
            Frame f = a.take(4, 4);
            f.tNanos = i * 33000000L;
            paint(f, i);
            a.give(f, i < 80);
        }
        for (Frame f : a.pictures()) assertTrue(f.tNanos < 80 * 33000000L);
        assertEquals(6, a.pictures().size());
    }

    /** Menus and the pause screen would push out the road, and nothing can be fitted on them. */
    @Test public void doesNotKeepPicturesThatStandStill() {
        Album a = new Album(20);
        for (int i = 0; i < 900; i++) {
            Frame f = a.take(16, 16);
            f.tNanos = i * 33000000L;
            paint(f, i < 300 ? i : 300);
            // something small always moves, like a blinking button
            f.y[0] = (byte) (60 * (i % 2));
            a.give(f, true);
        }
        assertEquals(20, a.count(), 2);
        for (Frame f : a.pictures()) assertTrue(f.tNanos <= 300 * 33000000L);
    }

    @Test public void anotherSizeStartsAnew() {
        Album a = fill(3, 5, .033);
        Frame f = a.take(8, 6);
        assertEquals(8, f.w);
        a.give(f, true);
        for (Frame g : a.pictures()) assertEquals(8, g.w);
        assertEquals(0, a.pictures().size() % 2);
    }
}
