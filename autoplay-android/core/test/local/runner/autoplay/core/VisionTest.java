package local.runner.autoplay.core;

import static org.junit.Assert.*;

import java.util.List;
import local.runner.autoplay.core.Obstacle.Kind;
import local.runner.autoplay.sim.*;
import org.junit.Test;

public class VisionTest {
    static final int W = 240, H = 520;
    static final double DT = 1 / 30.0;

    /** Odd seeds look like the real clip, even ones have a floor full of texture. */
    static World road(int seed) {
        World w = seed % 2 == 1 ? World.game(seed) : new World(seed);
        w.add(Box.Kind.WALL, -2.4, -1.9, 0, 2.2, 0, 400, 0x6fa8d8, .5);
        if (seed % 3 == 0) w.add(Box.Kind.WALL, 1.9, 2.4, 0, 1.5, 0, 400, 0x8a6a50, .5);
        w.runnerZ = 3;
        return w;
    }

    static double speed(int seed) { return 7 + seed * 5 % 7; }

    static Camera camera(int seed) { return Camera.likeClip(W, H, 24 + seed * 7 % 12); }

    /** A colour that stands out from the floor of this world. */
    static int colour(World w, int seed) {
        java.util.Random r = new java.util.Random(seed * 77L);
        for (;;) {
            int c = World.rgb(r.nextInt(256), r.nextInt(256), r.nextInt(256)), f = w.floorRgb, d = 0;
            for (int k = 0; k < 24; k += 8) d += Math.abs((c >> k & 255) - (f >> k & 255));
            if (d > 200) return c;
        }
    }

    /** Called after every picture. */
    interface Look {
        void at(Vision v, double left);
    }

    /** Runs until {@code left} seconds before z. Every world starts with one block to learn the speed from. */
    static Vision run(World w, int seed, double z, double left) { return run(w, seed, z, left, null); }

    static Vision run(World w, int seed, double z, double left, Look look) { return run(w, seed, z, left, look, camera(seed)); }

    static Vision run(World w, int seed, double z, double left, Look look, Camera c) {
        Renderer r = new Renderer(c);
        Vision v = new Vision(GroundMotionTest.truth(c));
        w.add(Box.Kind.TALL, -1.42, -.58, 0, 1.5, 3 + 1.1 * speed(seed), 4 + 1.1 * speed(seed), colour(w, seed + 50), .3);
        double t = 0;
        for (int i = 0; ; i++) {
            v.onFrame(r.render(w, (long) (t * 1e9)), 0);
            double rest = (z - w.runnerZ) / speed(seed);
            if (look != null) look.at(v, rest);
            if (rest <= left) break;
            double dt = DT * (1 + .3 * (i % 3 - 1));
            t += dt;
            w.runnerZ += speed(seed) * dt;
        }
        return v;
    }

    static double start(int seed) { return 3 + 2.4 * speed(seed); }

    static String show(Vision v) { return v.ahead(-1) + " | " + v.ahead(0) + " | " + v.ahead(1) + String.format(" now %.2f road %.0f", v.now(), v.rate()); }

    static void assertFirst(String s, Vision v, int lane, Kind kind, double left) {
        List<Obstacle> o = v.ahead(lane);
        assertFalse(s + " lane " + lane + " looks free", o.isEmpty());
        assertEquals(s, left, o.get(0).time - v.now(), .08);
        assertEquals(s, kind, o.get(0).kind);
    }

    @Test public void findsATallBlockInItsLane() {
        for (int seed = 1; seed <= 12; seed++) {
            int lane = seed % 3 - 1;
            World w = road(seed);
            double z = start(seed);
            w.add(Box.Kind.TALL, lane - .42, lane + .42, 0, 1.6, z, z + 1, colour(w, seed), .3);
            Vision v = run(w, seed, z, .6);
            String s = "seed " + seed + " " + show(v);
            assertTrue(s, v.running());
            for (int l = -1; l <= 1; l++) {
                if (l == lane) assertFirst(s, v, l, Kind.TALL, .6);
                else assertTrue(s + " lane " + l, v.ahead(l).isEmpty());
            }
        }
    }

    /** Phones show more of the road than the clip does; everything is smaller then. */
    @Test public void worksWithAWiderView() {
        for (int seed = 1; seed <= 9; seed++) {
            int lane = seed % 3 - 1, kind = seed / 3 % 3;
            World w = road(seed);
            double z = start(seed);
            if (kind == 0) w.add(Box.Kind.TALL, lane - .42, lane + .42, 0, 1.6, z, z + 1, colour(w, seed), .3);
            if (kind == 1) w.add(Box.Kind.LOW, lane - .45, lane + .45, 0, .5, z, z + .4, colour(w, seed), .3);
            if (kind == 2) w.add(Box.Kind.BAR, lane - .5, lane + .5, .85, 1.1, z, z + .1, colour(w, seed), .2);
            Vision v = run(w, seed, z, .45, null, Camera.likeClip(320, 690, 24 + seed * 7 % 12).wider(1.6));
            for (int l = -1; l <= 1; l++) {
                if (l == lane) assertFirst("seed " + seed + " " + show(v), v, l, kind == 0 ? Kind.TALL : kind == 1 ? Kind.LOW : Kind.BAR, .45);
                else assertTrue("seed " + seed + " " + show(v), v.ahead(l).isEmpty());
            }
        }
    }

    @Test public void tellsABarFromALowBlock() {
        for (int seed = 1; seed <= 12; seed++) {
            boolean bar = seed / 2 % 2 == 0;
            World w = road(seed);
            double z = start(seed);
            if (bar) w.add(Box.Kind.BAR, -1.5, 1.5, .85, 1.1, z, z + .1, colour(w, seed), .2);
            else w.add(Box.Kind.LOW, -1.45, 1.45, 0, .5, z, z + .4, colour(w, seed), .3);
            Vision v = run(w, seed, z, .4);
            for (int l = -1; l <= 1; l++) assertFirst("seed " + seed + " " + show(v), v, l, bar ? Kind.BAR : Kind.LOW, .4);
        }
    }

    /** Seen from the camera the top of a tall block reaches into the picture of the next lane. */
    @Test public void aTallBlockDoesNotHangOverTheNextLane() {
        for (int seed = 1; seed <= 8; seed++) {
            World w = road(seed);
            double z = start(seed);
            final String s = "seed " + seed + " ";
            w.add(Box.Kind.TALL, -.46, .46, 0, 1.7, z, z + 2, colour(w, seed), .15);
            run(w, seed, z, .2, new Look() {
                @Override public void at(Vision v, double left) {
                    if (left > .7) return;
                    String m = s + String.format("%.2f s before: ", left) + show(v);
                    assertTrue(m, v.ahead(-1).isEmpty() && v.ahead(1).isEmpty());
                }
            });
        }
    }

    /** From the right lane the top of a block in the middle lane covers the left one. */
    @Test public void aTallBlockDoesNotHideTheFarLane() {
        StringBuilder bad = new StringBuilder();
        for (int seed = 1; seed <= 12; seed++) {
            World w = road(seed);
            double z = start(seed), high = 1.4 + .1 * (seed % 6), t = 0;
            int from = seed % 2 == 0 ? 1 : -1;
            w.cameraX = w.runnerX = from;
            w.add(Box.Kind.TALL, -from - .43, -from + .43, 0, 1.5, 3 + 1.1 * speed(seed), 4 + 1.1 * speed(seed), colour(w, seed + 50), .3);
            w.add(Box.Kind.TALL, -.43, .43, 0, high, z, z + 1, colour(w, seed), .2);
            if (seed % 3 != 0) w.add(Box.Kind.TALL, from - .43, from + .43, 0, high, z, z + 1, colour(w, seed), .2);
            Camera c = camera(seed);
            Renderer r = new Renderer(c);
            Vision v = new Vision(GroundMotionTest.truth(c));
            for (int i = 0; ; i++) {
                v.onFrame(r.render(w, (long) (t * 1e9)), from);
                double left = (z - w.runnerZ) / speed(seed);
                if (left < .2) break;
                if (left < .9 && !v.ahead(-from).isEmpty()) bad.append(String.format("seed %d high %.1f, %.2f s before: ", seed, high, left)).append(show(v)).append('\n');
                t += DT;
                w.runnerZ += speed(seed) * DT;
            }
        }
        assertEquals("", bad.toString());
    }

    /** The way out may lead under a bar at the far side. It has the colour of the blocks next to it. */
    @Test public void seesABarBehindATallBlock() {
        StringBuilder bad = new StringBuilder();
        int looks = 0, missed = 0;
        for (int seed = 1; seed <= 12; seed++) {
            World w = road(seed);
            double z = start(seed), high = 1.4 + .1 * (seed % 6), t = 0;
            int from = seed % 2 == 0 ? 1 : -1, c = colour(w, seed);
            w.cameraX = w.runnerX = from;
            w.add(Box.Kind.TALL, -from - .43, -from + .43, 0, 1.5, 3 + 1.1 * speed(seed), 4 + 1.1 * speed(seed), colour(w, seed + 50), .3);
            for (int l = 0; l <= 1; l++) w.add(Box.Kind.TALL, l * from - .43, l * from + .43, 0, high, z, z + 1, c, .2);
            w.add(Box.Kind.BAR, -from - .5, -from + .5, .85, 1.1, z, z + .12, c, .2);
            Camera cam = camera(seed);
            Renderer r = new Renderer(cam);
            Vision v = new Vision(GroundMotionTest.truth(cam));
            for (int i = 0; ; i++) {
                v.onFrame(r.render(w, (long) (t * 1e9)), from);
                double left = (z - w.runnerZ) / speed(seed);
                if (left < .3) break;
                // what hangs in the air seems further away, so it comes into sight later
                if (left < .68) {
                    looks++;
                    if (v.ahead(-from).isEmpty() || v.ahead(-from).get(0).kind != Kind.BAR || Math.abs(v.ahead(-from).get(0).time - v.now() - left) > .1) {
                        missed++;
                        bad.append(String.format("seed %d high %.1f, %.2f s before: ", seed, high, left)).append(show(v)).append('\n');
                    }
                }
                t += DT;
                w.runnerZ += speed(seed) * DT;
            }
        }
        assertTrue(missed + " of " + looks + "\n" + bad, missed <= looks / 20);
    }

    /** After a lane change the lane that was two away is seen from nearer. What stands there is still there. */
    @Test public void aLaneThatComesNearerIsNotEmptyAllOfASudden() {
        StringBuilder bad = new StringBuilder();
        for (int seed = 1; seed <= 12; seed++) {
            World w = road(seed);
            double z = start(seed), t = 0;
            int far = seed % 2 == 0 ? 1 : -1;
            w.cameraX = w.runnerX = -far;
            w.add(Box.Kind.TALL, far - .43, far + .43, 0, 1.6, z, z + 1, colour(w, seed), .2);
            Camera c = camera(seed);
            Renderer r = new Renderer(c);
            Vision v = new Vision(GroundMotionTest.truth(c));
            for (int i = 0; ; i++) {
                double left = (z - w.runnerZ) / speed(seed);
                w.cameraX = w.runnerX = -far * Math.max(0, Math.min(1, (left - .5) / .2));
                v.onFrame(r.render(w, (long) (t * 1e9)), w.cameraX);
                if (left < .05) break;
                if (left < .9 && (v.ahead(far).isEmpty() || Math.abs(v.ahead(far).get(0).time - v.now() - left) > .1)) bad.append(String.format("seed %d, %.2f s before: ", seed, left)).append(show(v)).append('\n');
                t += DT;
                w.runnerZ += speed(seed) * DT;
            }
        }
        assertEquals("", bad.toString());
    }

    /** Arrows, stripes and carpets lie on the floor; nothing stands up from them. */
    @Test public void aPatchOnTheFloorIsNoObstacle() {
        StringBuilder bad = new StringBuilder();
        for (int seed = 1; seed <= 12; seed++) {
            World w = road(seed);
            int lane = seed % 3 - 1;
            double z = start(seed);
            final int which = seed, l = lane;
            w.pad(lane - .48, lane + .48, z, z + 2 + seed % 4, colour(w, seed), colour(w, seed + 7), 0);
            run(w, seed, z, -.5, (v, left) -> {
                boolean flat = true;
                for (Obstacle o : v.ahead(l)) flat &= o.kind == Kind.FLAT;
                if (left < .35 && (!flat || v.beside(l) && l != 0)) bad.append(String.format("seed %d lane %d, %.2f s before: ", which, l, left)).append(v.beside(l) ? "beside " : "").append(show(v)).append('\n');
            });
        }
        assertEquals("", bad.toString());
    }

    /** In the air the runner hides its own lane, and most of the two others. */
    @Test public void knowsWhichRoadItHasNotSeen() {
        World w = road(1);
        Renderer r = new Renderer(camera(1));
        Vision v = new Vision(GroundMotionTest.truth(camera(1)));
        for (int i = 0; i < 80; i++) {
            v.onFrame(r.render(w, i * 33_000_000L), 0, 0, i >= 45 && i < 66);
            w.runnerZ += speed(1) * .033;
            for (int l = -1; l <= 1; l++) {
                String s = "picture " + i + " lane " + l;
                if (i < 3) assertTrue(s, v.unseen(l, 0, .5));
                if (i >= 30 && i < 45) assertFalse(s, v.unseen(l, 0, .8));
                // it lands: the road just ahead was in sight before the jump, what comes later was not
                if (i == 65) assertFalse(s, v.unseen(l, 0, .5));
                if (i == 65) assertTrue(s, v.unseen(l, 1.6, 1.8));
                if (i >= 72) assertFalse(s, v.unseen(l, l == 0 ? .3 : 0, 1.4));
            }
        }
    }

    /** Beyond a glare the left lane has a colour that is new; whatever is there, nobody knows. */
    @Test public void aLaneWhoseFloorIsUnknownIsNotFree() {
        World w = World.game(3);
        w.runnerZ = 3;
        w.pad(-1.5, -.5, 0, 400, 0x208040, 0, 0);
        Camera c = camera(3);
        RoadGeometry g = GroundMotionTest.truth(c);
        Renderer r = new Renderer(c);
        Vision v = new Vision(g);
        for (int k = 0; k < 18; k++) {
            Frame f = r.render(w, (long) (k * DT * 1e9));
            FloorModelTest.glare(f, g);
            v.onFrame(f, 0);
            w.runnerZ += 10 * DT;
        }
        assertTrue("left lane " + show(v), v.beside(-1) || v.unseen(-1, 0, .7));
        assertFalse("right lane", v.beside(1) || v.unseen(1, 0, .7));
    }

    @Test public void emptyRoadIsFree() {
        for (int seed = 11; seed <= 22; seed++) {
            Vision v = run(road(seed), seed, start(seed) + 5, 0);
            assertTrue("seed " + seed, v.running());
            for (int l = -1; l <= 1; l++) assertTrue("seed " + seed + " " + show(v), v.ahead(l).isEmpty());
        }
    }

    @Test public void bananasAreNotObstacles() {
        for (int seed = 1; seed <= 6; seed++) {
            World w = road(seed);
            for (int i = 0; i < 40; i++) w.add(Box.Kind.BANANA, -.14, .14, .3, .6, 8 + i * .9, 8.1 + i * .9, 0xe6aa28, .2);
            Vision v = run(w, seed, start(seed), .5);
            assertTrue("seed " + seed + " " + show(v), v.ahead(0).isEmpty());
        }
    }

    @Test public void knowsWhatIsBesideTheRunner() {
        for (int seed = 1; seed <= 6; seed++) {
            World w = road(seed);
            double z = start(seed);
            w.add(Box.Kind.TALL, .58, 1.42, 0, 1.6, z, z + 8, colour(w, seed), .3);
            Vision v = run(w, seed, z + 2, 0);
            assertTrue("seed " + seed + " " + show(v), v.beside(1));
            assertFalse("seed " + seed + " " + show(v), v.beside(-1));
        }
    }

    @Test public void aFrozenPictureIsNotRunning() {
        World w = road(5);
        Renderer r = new Renderer(camera(5));
        Vision v = new Vision(GroundMotionTest.truth(camera(5)));
        for (int i = 0; i < 20; i++) v.onFrame(r.render(w, i * 33000000L), 0);
        assertFalse(v.running());
    }
}
