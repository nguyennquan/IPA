package local.runner.autoplay.core;

import static org.junit.Assert.*;

import org.junit.Test;

public class LaneStripsTest {
    static final int W = 240, H = 520;

    /** Paints the road seen from above: colour by lane, optionally a narrow stripe down the middle of each lane. */
    static Frame road(RoadGeometry g, double cameraLane, int[] rgb, boolean stripe) {
        Frame f = new Frame(W, H);
        for (int v = 0; v < H; v++) {
            for (int u = 0; u < W; u++) {
                double below = (v + .5) / W - g.horizon, lane = below <= 0 ? 99 : ((u + .5) / W - g.center) / below / g.lane + cameraLane;
                int l = (int) Math.floor(lane + 1.5), c = l < 0 || l > 2 ? 0x101010 : rgb[l];
                if (stripe && Math.abs(lane + 1.5 - l - .5) < .13) c = 0xffe000;
                f.set(v * W + u, c >> 16 & 255, c >> 8 & 255, c & 255);
            }
        }
        return f;
    }

    static void assertColour(String m, int rgb, float[] got) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        assertEquals(m + " brightness", .299 * r + .587 * g + .114 * b, got[0], 4);
        assertEquals(m + " red-blue", (r - b + 255) / 2.0, got[1], 4);
        assertEquals(m + " green-magenta", (2 * g - r - b + 510) / 4.0, got[2], 4);
    }

    @Test public void readsTheColourOfEachLaneWhereverTheCameraIs() {
        int[] rgb = {0x204080, 0xc05020, 0x30a050};
        RoadGeometry g = new RoadGeometry();
        for (double cam = -1; cam <= 1; cam += .5) {
            LaneStrips s = new LaneStrips();
            s.fill(road(g, cam, rgb, false), g, cam);
            int seen = 0;
            for (int l = 0; l < 3; l++) {
                for (int i = 40; i < 200; i += 10) {
                    if (!s.ok[l][i]) continue;
                    assertColour("camera " + cam + " lane " + l + " row " + i, rgb[l], s.v[l][i]);
                    seen++;
                }
            }
            assertTrue("rows seen " + seen, seen > 40);
        }
    }

    @Test public void ignoresThingsMuchNarrowerThanTheLane() {
        int[] rgb = {0x204080, 0xc05020, 0x30a050};
        RoadGeometry g = new RoadGeometry();
        LaneStrips s = new LaneStrips();
        s.fill(road(g, 0, rgb, true), g, 0);
        for (int l = 0; l < 3; l++) for (int i = 40; i < 160; i += 10) if (s.ok[l][i]) assertColour("lane " + l + " row " + i, rgb[l], s.v[l][i]);
    }

    @Test public void marksRowsOutsideThePicture() {
        RoadGeometry g = new RoadGeometry();
        LaneStrips s = new LaneStrips();
        s.fill(road(g, -1, new int[] {0, 0, 0}, false), g, -1);
        assertFalse("two lanes to the right, next to the runner", s.ok[2][5]);
        assertTrue("two lanes to the right, far ahead", s.ok[2][120]);
    }

    /** In the air the runner is seen in front of the far part of all lanes. */
    @Test public void doesNotTakeTheJumpingRunnerForTheRoad() {
        int[] rgb = {0x204080, 0xc05020, 0x30a050};
        RoadGeometry g = new RoadGeometry();
        for (int runner = -1; runner <= 1; runner++) {
            Frame f = road(g, runner, rgb, false);
            double wide = .38 * g.lane * g.feet;
            for (int v = 0; v < (g.horizon + .9 * g.feet) * W && v < H; v++) for (int u = (int) ((g.center - wide) * W); u < (g.center + wide) * W; u++) f.set(v * W + u, 240, 200, 30);
            LaneStrips s = new LaneStrips();
            s.fill(f, g, runner, 0);
            for (int l = 0; l < 3; l++) {
                int seen = 0;
                for (int i = 0; i < LaneStrips.ROWS; i++) {
                    if (!s.ok[l][i]) continue;
                    if (i > 10) assertColour("runner " + runner + " lane " + l + " row " + i, rgb[l], s.v[l][i]);
                    seen = i;
                }
                if (l - 1 == runner) assertTrue("own lane seen up to row " + seen, seen < 9);
                else if (Math.abs(l - 1 - runner) == 1) assertTrue("next lane seen up to row " + seen, seen > 50 && seen < 70);
                else assertTrue("far lane seen up to row " + seen, seen > 150 && seen < 180);
            }
            s.fill(f, g, runner, Double.NaN);
            assertTrue("on the ground everything counts", s.ok[1][200]);
        }
    }
}
