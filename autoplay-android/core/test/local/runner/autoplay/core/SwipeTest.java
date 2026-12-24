package local.runner.autoplay.core;

import static org.junit.Assert.*;

import org.junit.Test;

public class SwipeTest {
    static final int[][] SCREENS = {{720, 1280}, {1080, 2400}, {1440, 3200}, {1600, 2560}};

    @Test public void goesTheRightWay() {
        for (int[] s : SCREENS) {
            Swipe l = Swipe.of(Action.LEFT, s[0], s[1]), r = Swipe.of(Action.RIGHT, s[0], s[1]), u = Swipe.of(Action.JUMP, s[0], s[1]), d = Swipe.of(Action.SLIDE, s[0], s[1]);
            assertTrue(l.x1 - l.x2 > .25 * s[0] && l.y1 == l.y2);
            assertTrue(r.x2 - r.x1 > .25 * s[0] && r.y1 == r.y2);
            assertTrue(u.y1 - u.y2 > .25 * s[0] && u.x1 == u.x2);
            assertTrue(d.y2 - d.y1 > .25 * s[0] && d.x1 == d.x2);
        }
    }

    /** The screen's edges belong to the system's own gestures, the top to the game's buttons. */
    @Test public void staysAwayFromTheEdges() {
        for (int[] s : SCREENS) {
            for (Action a : Action.values()) {
                if (a == Action.NONE) continue;
                Swipe w = Swipe.of(a, s[0], s[1]);
                for (float x : new float[] {w.x1, w.x2}) assertTrue(a + " x " + x, x > .15 * s[0] && x < .85 * s[0]);
                for (float y : new float[] {w.y1, w.y2}) assertTrue(a + " y " + y, y > .3 * s[1] && y < .85 * s[1]);
            }
        }
    }

    @Test public void nothingToDoIsNoSwipe() { assertNull(Swipe.of(Action.NONE, 1080, 2400)); }
}
