package local.runner.autoplay.core;

import static org.junit.Assert.*;

import java.util.stream.IntStream;
import local.runner.autoplay.sim.*;
import org.junit.Test;

/** Closed loop with a made-up game. It checks the logic, not how the real game is played. */
public class AutopilotTest {
    static final int W = 240, H = 520;

    interface Change {
        void to(Game g);
    }

    static Game play(int seed, double seconds, Settings set, Change c) {
        World w = seed % 3 == 0 ? new World(seed) : World.game(seed);
        w.add(Box.Kind.WALL, -2.5, -2, 0, 2.2, 0, 900, 0x6fa8d8, .5);
        w.runnerZ = 3;
        Camera cam = Camera.likeClip(W, H, 24 + seed * 7 % 12);
        Game g = new Game(seed, w, cam, 8 + seed % 4);
        if (c != null) c.to(g);
        Autopilot p = new Autopilot(GroundMotionTest.truth(cam), set, Vision.USUAL_RATE);
        while (g.time < seconds) g.swipe(p.onFrame(g.next()));
        return g;
    }

    /** Plays several tracks and returns the share of obstacle rows passed without a crash. */
    static double share(int from, int to, final double seconds, final Settings set, final Change c) {
        final StringBuilder log = new StringBuilder();
        int[] sum = IntStream.rangeClosed(from, to).parallel().mapToObj(seed -> {
            Game g = play(seed, seconds, set, c);
            // rows still ahead when time ran out do not count
            int passed = (int) Math.round(g.rows - 30 / (1.3 * g.speed));
            synchronized (log) { log.append("track ").append(seed).append(": ").append(g.crashes).append(" crashes in ").append(passed).append(" rows ").append(g.log).append('\n'); }
            return new int[] {g.crashes, passed};
        }).reduce(new int[2], (a, b) -> new int[] {a[0] + b[0], a[1] + b[1]});
        double share = 1 - sum[0] / (double) sum[1];
        System.out.println(log + String.format("passed %.1f%% of %d rows", 100 * share, sum[1]));
        return share;
    }

    @Test public void getsPastAlmostEveryRow() { assertTrue(share(1, 8, 18, new Settings(), null) >= .95); }

    /** Plays and counts the pictures in which the autopilot is wrong about the lane for more than half a second. */
    static String lost(int seed, double seconds, Settings set, Change c, double push) {
        World w = World.game(seed);
        w.add(Box.Kind.WALL, -2.5, -2, 0, 2.2, 0, 900, 0x6fa8d8, .5);
        w.runnerZ = 3;
        Camera cam = Camera.likeClip(W, H, 24 + seed * 7 % 12);
        Game g = new Game(seed, w, cam, 8 + seed % 4);
        c.to(g);
        Autopilot p = new Autopilot(GroundMotionTest.truth(cam), set, Vision.USUAL_RATE);
        double since = 0, next = push;
        int pictures = 0, wrong = 0, moves = 0;
        StringBuilder s = new StringBuilder();
        while (g.time < seconds) {
            Action a = p.onFrame(g.next());
            g.swipe(a);
            if (a == Action.LEFT || a == Action.RIGHT) moves++;
            if (push > 0 && g.time > next) {
                g.push(g.lane() == 0 ? (moves % 2 == 0 ? 1 : -1) : -g.lane());
                next += push;
            }
            pictures++;
            if (p.lane() == g.lane()) since = g.time;
            else if (g.time - since > .6) wrong++;
        }
        return s.append(String.format("%.3f of %d pictures, %d moves, %s", wrong / (double) pictures, pictures, moves, g.log)).toString();
    }

    /** Share of pictures with the wrong lane, over six tracks. */
    static double wrongLane(double seconds, Settings set, Change c, double push) {
        String[] r = IntStream.rangeClosed(1, 6).parallel().mapToObj(seed -> "seed " + seed + " wrong lane in " + lost(seed, seconds, set, c, push)).toArray(String[]::new);
        double sum = 0;
        for (String s : r) {
            System.out.println(s);
            sum += Double.parseDouble(s.replaceAll(".* wrong lane in ([0-9.]+) of.*", "$1"));
        }
        return sum / r.length;
    }

    @Test public void noticesThatASwipeWasLost() { assertTrue(wrongLane(14, new Settings(), g -> g.lost = .25, 0) < .03); }

    @Test public void noticesThatSomethingPushedTheRunnerOver() { assertTrue(wrongLane(14, new Settings(), g -> { }, 2.9) < .05); }

    static Game wide(int seed, double seconds) {
        World w = World.game(seed);
        w.add(Box.Kind.WALL, -2.5, -2, 0, 2.2, 0, 900, 0x6fa8d8, .5);
        w.runnerZ = 3;
        Camera cam = Camera.likeClip(320, 690, 24 + seed * 7 % 12).wider(1.6);
        Game g = new Game(seed, w, cam, 8 + seed % 4);
        Autopilot p = new Autopilot(GroundMotionTest.truth(cam), new Settings());
        while (g.time < seconds) g.swipe(p.onFrame(g.next()));
        return g;
    }

    @Test public void playsWithTheViewOfAPhone() {
        Game[] all = IntStream.rangeClosed(1, 5).parallel().mapToObj(seed -> wide(seed, 14)).toArray(Game[]::new);
        int crashes = 0, rows = 0;
        for (Game g : all) {
            crashes += g.crashes;
            rows += (int) Math.round(g.rows - 30 / (1.3 * g.speed));
            System.out.println("wide view: " + g.crashes + " crashes " + g.log);
        }
        assertTrue(crashes + " crashes in " + rows + " rows", crashes <= .06 * rows);
    }

    /** Puts one row of obstacles into the world. */
    interface Row {
        void at(World w, int k, double z, double high, int colour);
    }

    /** Six tracks with ten rows each, so many seconds apart. Returns the number of crashes and what they were. */
    static String track(double apart, Row row) {
        Game[] all = IntStream.rangeClosed(1, 6).parallel().mapToObj(seed -> {
            World w = World.game(seed);
            w.runnerZ = 3;
            Camera cam = Camera.likeClip(W, H, 24 + seed * 7 % 12);
            Game g = new Game(seed, w, cam, 9);
            g.bare = true;
            g.latency = .15;
            for (int k = 0; k < 10; k++) row.at(w, k, 3 + 9 * (2.2 + apart * k), 1.4 + .1 * ((seed + k) % 6), VisionTest.colour(w, 10 * seed + k));
            Autopilot p = new Autopilot(GroundMotionTest.truth(cam), new Settings());
            while (g.time < 3 + 10 * apart) g.swipe(p.onFrame(g.next()));
            return g;
        }).toArray(Game[]::new);
        int crashes = 0;
        StringBuilder log = new StringBuilder();
        for (Game g : all) {
            crashes += g.crashes;
            log.append('\n').append(g.crashes).append(" crashes ").append(g.log);
        }
        return crashes + " crashes in 60 rows:" + log;
    }

    static void tall(World w, int lane, double z, double high, int colour) { w.add(Box.Kind.TALL, lane - .43, lane + .43, 0, high, z, z + 1, colour, .2); }

    static void atMost(int crashes, String track) { assertTrue(track, Integer.parseInt(track.substring(0, track.indexOf(' '))) <= crashes); }

    /** Two lanes are closed, first on one side and then on the other. */
    @Test public void crossesFromOneSideToTheOther() {
        atMost(0, track(1.2, (w, k, z, high, c) -> {
            tall(w, 0, z, high, c);
            tall(w, k % 2 == 0 ? -1 : 1, z, high, c);
        }));
    }

    /** The same, and the open lane needs a jump. In the air little of the road can be seen, so the rows are further apart. */
    @Test public void crossesAndJumps() {
        atMost(1, track(2.0, (w, k, z, high, c) -> {
            int side = k % 2 == 0 ? -1 : 1;
            tall(w, 0, z, high, c);
            tall(w, side, z, high, c);
            w.add(Box.Kind.LOW, -side - .45, -side + .45, 0, .5, z, z + .4, c, .25);
        }));
    }

    @Test public void crossesAndSlides() {
        atMost(1, track(1.4, (w, k, z, high, c) -> {
            int side = k % 2 == 0 ? -1 : 1;
            tall(w, 0, z, high, c);
            tall(w, side, z, high, c);
            w.add(Box.Kind.BAR, -side - .5, -side + .5, .85, 1.1, z, z + .12, c, .2);
        }));
    }

    /** The line that goes on the tape: enough to replay a mistake without the phone. */
    @Test public void tellsWhatItThinks() {
        World w = World.game(3);
        w.add(Box.Kind.TALL, -.43, .43, 0, 1.6, 20, 21, 0xe03020, .3);
        w.runnerZ = 3;
        Camera cam = Camera.likeClip(W, H, 30);
        Renderer r = new Renderer(cam);
        Autopilot p = new Autopilot(GroundMotionTest.truth(cam), new Settings());
        String seen = "";
        for (double t = 0; t < 1.7; t += 1 / 30.0) {
            Action a = p.onFrame(r.render(w, (long) (t * 1e9)));
            String s = p.trace();
            assertTrue(s, s.startsWith(a + ",run=" + (p.vision().running() ? 1 : 0) + ",lane="));
            if (s.contains("TALL@")) seen = s;
            if (a != Action.NONE) break;
            w.runnerZ += 9 / 30.0;
        }
        assertTrue(seen, seen.matches("(LEFT|RIGHT|NONE),run=1,lane=0,cam=0.00,wait=[01],lat=0.12,follow=1.00,rate=[0-9]+,L=,M=TALL@[0-9.]+,R="));
    }

    /** A phone that stutters for a moment is still in the same run. */
    @Test public void aStutterDoesNotForgetTheLane() {
        World w = World.game(3);
        w.add(Box.Kind.TALL, -.43, 1.43, 0, 1.6, 22, 23, 0xe03020, .3);
        w.runnerZ = 3;
        Camera cam = Camera.likeClip(W, H, 30);
        Renderer r = new Renderer(cam);
        Autopilot p = new Autopilot(GroundMotionTest.truth(cam), new Settings());
        double t = 0;
        for (; t < 5; t += 1 / 30.0) {
            if (p.onFrame(r.render(w, (long) (t * 1e9))) == Action.LEFT) w.runnerX = -.001;
            if (w.runnerX < 0) w.cameraX = w.runnerX = Math.max(-1, w.runnerX - .2);
            w.runnerZ += 9 / 30.0;
            if (Math.abs(t - 3) < 1 / 60.0) t += .6;
        }
        assertTrue(p.vision().running());
        assertEquals(-1, p.lane());
    }

    /** Between two runs there is a menu; the next run starts in the middle lane. */
    @Test public void everyRunStartsInTheMiddle() {
        World w = World.game(3);
        w.add(Box.Kind.WALL, -2.5, -2, 0, 2.2, 0, 900, 0x6fa8d8, .5);
        w.add(Box.Kind.TALL, -.43, 1.43, 0, 1.6, 22, 23, 0xe03020, .3);
        w.runnerZ = 3;
        Camera cam = Camera.likeClip(W, H, 30);
        Renderer r = new Renderer(cam);
        Autopilot p = new Autopilot(GroundMotionTest.truth(cam), new Settings());
        double t = 0;
        for (; t < 3; t += 1 / 30.0) {
            Action a = p.onFrame(r.render(w, (long) (t * 1e9)));
            if (a == Action.LEFT) w.runnerX = -.001;
            if (w.runnerX < 0) w.cameraX = w.runnerX = Math.max(-1, w.runnerX - .2);
            w.runnerZ += 9 / 30.0;
        }
        assertEquals(-1, p.lane());
        World menu = new World(8);
        menu.cameraX = 7;
        for (; t < 5; t += 1 / 30.0) {
            Action a = p.onFrame(r.render(menu, (long) (t * 1e9)));
            if (t > 3.6) assertEquals(Action.NONE, a);
        }
        w.cameraX = w.runnerX = 0;
        for (; t < 7; t += 1 / 30.0) {
            p.onFrame(r.render(w, (long) (t * 1e9)));
            w.runnerZ += 9 / 30.0;
        }
        assertTrue(p.vision().running());
        assertEquals(0, p.lane());
    }
}
