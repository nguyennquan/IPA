package local.runner.autoplay.core;

import static org.junit.Assert.*;

import java.util.List;
import local.runner.autoplay.sim.*;
import org.junit.Test;

public class SideMotionTest {
    /** Runs for 1.2 s; the camera leaves at 0.4 s and needs a quarter of a second. Returns the measured way. */
    static double way(int seed, double from, double to) { return way(seed, from, to, .25, VisionTest.DT, 0); }

    /** @param expect the side to which the camera is going to move, or 0 */
    static double way(int seed, double from, double to, double lasts, double pace, int expect) { return way(seed, from, to, lasts, pace, expect, m -> {}); }

    /** Called after every picture. */
    interface Look {
        void at(SideMotion m);
    }

    static double way(int seed, double from, double to, double lasts, double pace, int expect, Look look) {
        World w = VisionTest.road(seed);
        for (int i = 0; i < 9; i++) {
            int l = (i * 5 + seed) % 3 - 1;
            w.add(Box.Kind.TALL, l - .42, l + .42, 0, 1.6, 8 + i * 5, 9 + i * 5, VisionTest.colour(w, seed + i), .3);
        }
        Camera c = VisionTest.camera(seed);
        Renderer r = new Renderer(c);
        SideMotion m = new SideMotion(GroundMotionTest.truth(c));
        double t = 0, sum = 0;
        for (int i = 0; t < 1.2; i++) {
            double p = Math.max(0, Math.min(1, (t - .4) / lasts));
            w.cameraX = w.runnerX = from + (to - from) * p * p * (3 - 2 * p);
            sum += m.onFrame(r.render(w, (long) (t * 1e9)), expect);
            look.at(m);
            double dt = pace * (1 + .3 * (i % 3 - 1));
            t += dt;
            w.runnerZ += VisionTest.speed(seed) * dt;
        }
        return sum;
    }

    @Test public void followsALaneChange() {
        for (int seed = 1; seed <= 12; seed++) {
            int from = seed % 3 - 1, to = from == 0 ? (seed % 2 == 0 ? -1 : 1) : 0;
            assertEquals("seed " + seed, to - from, way(seed, from, to), .25);
        }
    }

    /** Phones may deliver fewer pictures; a lane change is over within four of them. */
    @Test public void followsALaneChangeWithFewPictures() {
        StringBuilder all = new StringBuilder();
        int bad = 0;
        for (double fps : new double[] {15, 20, 30}) {
            for (int seed = 1; seed <= 12; seed++) {
                int from = seed % 3 - 1, to = from == 0 ? (seed % 2 == 0 ? -1 : 1) : 0;
                double way = way(seed, from, to, .2, 1 / fps, to - from) * (to - from);
                all.append(String.format("%.0f/%d: %.2f  ", fps, seed, way));
                assertTrue("missed: " + all, way > .75);
                if (way > 1.25) bad++;
            }
        }
        assertTrue(bad + " of 36 too far: " + all, bad <= 2);
    }

    @Test public void expectingAMoveDoesNotInventOne() {
        for (int seed = 1; seed <= 12; seed++) assertEquals("seed " + seed, 0, way(seed, seed % 3 - 1, seed % 3 - 1, .2, VisionTest.DT, seed % 2 * 2 - 1), .15);
    }

    @Test public void seesThatTheCameraFollowsOnlyHalfway() {
        for (int seed = 1; seed <= 6; seed++) assertEquals("seed " + seed, .5, way(seed, 0, .5), .15);
    }

    /**
     * Compares the road before and after a lane change, when the camera rests. Steps in between can be missed.
     * The blocks stand so close here that now and then nothing can be said; a wrong answer would be worse.
     */
    @Test public void measuresTheWayBetweenTwoRests() {
        StringBuilder all = new StringBuilder();
        int wrong = 0, none = 0, count = 0;
        for (double follow : new double[] {1, .6}) {
            for (double fps : new double[] {10, 15, 30}) {
                for (int seed = 1; seed <= 12; seed++) {
                    int from = seed % 3 - 1, to = from == 0 ? (seed % 2 == 0 ? -1 : 1) : 0;
                    double[] rested = {Double.NaN, 0};
                    way(seed, from * follow, to * follow, .25, 1 / fps, 0, m -> {
                        double r = m.settled();
                        if (r != r) return;
                        rested[0] = r;
                        rested[1]++;
                    });
                    count++;
                    all.append(String.format("%.1f/%.0f/%d: %.2f  ", follow, fps, seed, rested[0]));
                    assertTrue("told more than once: " + all, rested[1] <= 1);
                    if (rested[1] == 0) none++;
                    else if (Math.abs(rested[0] - (to - from) * follow) > .1) wrong++;
                }
            }
        }
        assertTrue(wrong + " wrong and " + none + " unknown of " + count + ": " + all, wrong <= 1 && none <= count / 3);
    }

    @Test public void withoutAMoveThereIsNoWay() {
        for (int seed = 1; seed <= 12; seed++) {
            way(seed, seed % 3 - 1, seed % 3 - 1, .25, VisionTest.DT, 0, m -> {
                double r = m.settled();
                assertTrue("way " + r, r != r || Math.abs(r) < .1);
            });
        }
    }

    @Test public void runningStraightIsNoMove() {
        for (int seed = 1; seed <= 12; seed++) assertEquals("seed " + seed, 0, way(seed, seed % 3 - 1, seed % 3 - 1), .1);
    }

    /** In the real clip the runner stays in the middle lane. */
    @Test public void theRealClipHasNoLaneChange() throws Exception {
        List<Frame> clip = Clip.frames(0, 64);
        RoadGeometry g = new RoadGeometry();
        g.horizon = Clip.HORIZON;
        g.center = .513;
        SideMotion m = new SideMotion(g);
        double sum = 0;
        StringBuilder s = new StringBuilder();
        for (Frame f : clip) {
            sum += m.onFrame(f);
            s.append(String.format("%.2f ", sum));
            assertEquals(s.toString(), 0, sum, .2);
        }
        System.out.println("clip: " + s);
    }
}
