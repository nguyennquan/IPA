package local.runner.autoplay.core;

import static org.junit.Assert.*;

import local.runner.autoplay.sim.*;
import org.junit.Test;

public class FloorModelTest {
    static final int W = 240, H = 520;

    static double mean(float[] v, int from, int to) {
        double s = 0;
        for (int i = from; i < to; i++) s += v[i];
        return s / (to - from);
    }

    @Test public void onlyTheObstacleIsOdd() {
        for (int seed = 1; seed <= 10; seed++) {
            World w = seed <= 6 ? World.game(seed) : new World(seed);
            w.runnerZ = 3;
            w.add(Box.Kind.TALL, -1.42, -.58, 0, 1.6, 24, 26, seed % 2 == 0 ? 0xe07020 : 0xd8d8e0, .3);
            Camera c = Camera.likeClip(W, H, 30);
            Renderer r = new Renderer(c);
            RoadGeometry g = GroundMotionTest.truth(c);
            LaneStrips s = new LaneStrips();
            FloorModel m = new FloorModel();
            float[][] odd = null;
            for (int k = 0; w.runnerZ < 24 - 9; k++) {
                s.fill(r.render(w, (long) (k / 30.0 * 1e9)), g, 0);
                odd = m.odd(s, k / 30.0);
                w.runnerZ += 10 / 30.0;
            }
            // the block starts (24 - runnerZ) lanes ahead and hides twice that distance
            double feet = (1 / g.feet - LaneStrips.S0) / LaneStrips.DS, near = feet + (24 - w.runnerZ + 10 / 30.0) * GroundMotionTest.rowsPerUnit(c);
            String t = "seed " + seed + " near row " + (int) near;
            assertTrue(t + ": floor before it " + mean(odd[0], 40, (int) near - 8), mean(odd[0], 40, (int) near - 8) < .15);
            assertTrue(t + ": block " + mean(odd[0], (int) near + 6, (int) near + 60), mean(odd[0], (int) near + 6, (int) near + 60) > .85);
            assertTrue(t + ": free lanes " + mean(odd[1], 40, 200) + " " + mean(odd[2], 40, 200), mean(odd[1], 40, 200) < .1 && mean(odd[2], 40, 200) < .1);
        }
    }

    /** Several blocks in one lane hide the far floor most of the time; the last one must still stand out. */
    @Test public void aRowOfBlocksIsNotTakenForTheFloor() {
        for (int seed = 1; seed <= 6; seed++) {
            World w = World.game(seed);
            w.runnerZ = 3;
            for (int i = 0; i < 6; i++) w.add(Box.Kind.TALL, -1.42, -.58, 0, 1.6, 12 + i * 11, 13 + i * 11, i % 2 == 0 ? 0xe07020 : 0xd01060, .2);
            Camera c = Camera.likeClip(W, H, 30);
            Renderer r = new Renderer(c);
            RoadGeometry g = GroundMotionTest.truth(c);
            LaneStrips s = new LaneStrips();
            FloorModel m = new FloorModel();
            for (int k = 0; k < 110; k++) {
                s.fill(r.render(w, (long) (k / 30.0 * 1e9)), g, 0);
                float[][] odd = m.odd(s, k / 30.0);
                double next = 12;
                while (next < w.runnerZ + 1.5) next += 11;
                double near = 7 + (next - w.runnerZ) * GroundMotionTest.rowsPerUnit(c);
                if (k > 40 && near < 130 && next < 70) {
                    String t = "seed " + seed + " picture " + k + " near row " + (int) near;
                    assertTrue(t + " block " + mean(odd[0], (int) near + 6, (int) near + 40), mean(odd[0], (int) near + 6, (int) near + 40) > .8);
                }
                w.runnerZ += 10 / 30.0;
            }
        }
    }

    /** Light on the floor beside the runner, always at the same place on screen. */
    static void glare(Frame f, RoadGeometry g) {
        for (int i = 0; i < f.w * f.h; i++) {
            double below = (i / f.w + .5) / f.w - g.horizon;
            if (below <= 0 || 1 / below > (LaneStrips.S0 + 18 * LaneStrips.DS) * RoadGeometry.FEET / g.feet) continue;
            double lanes = ((i % f.w + .5) / f.w - g.center) / (g.lane * below);
            if (lanes > -1.5 && lanes < -.5) f.set(i, 190, 200, 220);
        }
    }

    @Test public void theFloorGoesOnBehindAGlare() {
        for (int seed = 1; seed <= 5; seed += 2) {
            World w = World.game(seed);
            w.runnerZ = 3;
            Camera c = Camera.likeClip(W, H, 30);
            Renderer r = new Renderer(c);
            RoadGeometry g = GroundMotionTest.truth(c);
            LaneStrips s = new LaneStrips();
            FloorModel m = new FloorModel();
            float[][] odd = null;
            for (int k = 0; k < 20; k++) {
                Frame f = r.render(w, (long) (k / 30.0 * 1e9));
                glare(f, g);
                s.fill(f, g, 0);
                odd = m.odd(s, k / 30.0);
                w.runnerZ += 10 / 30.0;
            }
            assertTrue("seed " + seed + ": " + mean(odd[0], 30, 200), mean(odd[0], 30, 200) < .1);
        }
    }

    static void lane(LaneStrips s, int l, int from, int to, float a, float b, float c) {
        for (int i = from; i < to; i++) {
            s.ok[l][i] = true;
            s.count[l][i] = 13;
            float[] v = {a, b, c};
            for (int k = 0; k < 3; k++) {
                s.v[l][i][k] = v[k];
                java.util.Arrays.fill(s.across[l][i][k], v[k]);
            }
        }
    }

    /**
     * Where a dark strip begins the picture is blurred: its colour lies between that of the floor and that
     * of the strip. Numbers from the real clip: the floor was 87/80/126 first and 88/52/127 later; the
     * strip is 42/108/131.
     */
    @Test public void aBlurredEdgeDoesNotTurnAThingIntoFloor() {
        FloorModel m = new FloorModel();
        LaneStrips s = new LaneStrips();
        for (int k = 0; k < 40; k++) {
            float blue = k < 14 ? 80 : 52;
            for (int l = 0; l < 3; l++) for (int i = 0; i < LaneStrips.ROWS; i++) lane(s, l, i, i + 1, 88 + (i % 2 == 0 ? 4 : -4), blue + (i % 4 < 2 ? 4 : -4), 127);
            int edge = 250 - 5 * k;
            if (k >= 30) {
                lane(s, 1, edge, edge + 1, 77, 61, 128);
                lane(s, 1, edge + 1, edge + 2, 64, 80, 131);
                lane(s, 1, edge + 2, edge + 3, 53, 95, 132);
                lane(s, 1, edge + 3, LaneStrips.ROWS, 42, 108, 131);
            }
            float[][] odd = m.odd(s, k * .04);
            if (k >= 30) assertTrue("picture " + k + ": " + mean(odd[1], edge + 6, edge + 60), mean(odd[1], edge + 6, edge + 60) > .6);
        }
    }

    @Test public void getsUsedToANewFloor() {
        World w = World.game(3);
        w.runnerZ = 3;
        w.pad(-1.5, 1.5, 20, 200, 0xc0b8a0, 0, 0);
        Camera c = Camera.likeClip(W, H, 30);
        Renderer r = new Renderer(c);
        LaneStrips s = new LaneStrips();
        FloorModel m = new FloorModel();
        float[][] odd = null;
        for (int k = 0; w.runnerZ < 20 + 12; k++) {
            s.fill(r.render(w, (long) (k / 30.0 * 1e9)), GroundMotionTest.truth(c), 0);
            odd = m.odd(s, k / 30.0);
            w.runnerZ += 10 / 30.0;
        }
        for (int l = 0; l < 3; l++) assertTrue("lane " + l + " " + mean(odd[l], 40, 200), mean(odd[l], 40, 200) < .1);
    }
}
