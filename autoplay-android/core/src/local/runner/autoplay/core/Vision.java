package local.runner.autoplay.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Turns a stream of pictures into "what is in each lane, and when do I reach it". */
public final class Vision {
    /** Floor speed in the real clip, in strip rows per second; replaced by what is seen during a run. */
    public static final double USUAL_RATE = 130;
    /** Things that seem slower than this share of the floor speed lie below the road. */
    static final double BELOW = 0.65;
    static final double RAISED = 1.3;
    /** Things that seem faster than this many times the floor hang so high that the runner fits below. */
    static final double ABOVE = 2.2;
    /** Things that rise less than this from the floor are painted on it. */
    static final double FLAT = 1.08;
    private static final double SURE = 0.05;
    private static final int GRID = 6;
    private static final double PASSING = 0.35;
    /** Half the usual width of a thing that closes a lane, in lanes. */
    private static final double WIDE = 0.43;
    /** Colour difference between two spots of the same thing. */
    private static final double SAME = 45;
    /** Picture rows between a thing's near edge and the place where its colour is compared. */
    private static final double INSIDE = 3;

    private final RoadGeometry road;
    private final LaneStrips strips = new LaneStrips();
    private final FloorModel floor = new FloorModel();
    private final ArrivalMap map = new ArrivalMap();
    private final RoadSpeed speed;
    private final List<List<Obstacle>> ahead = new ArrayList<List<Obstacle>>();
    private final List<List<Arrival>> coming = new ArrayList<List<Arrival>>();
    private final boolean[] beside = new boolean[3];
    private final double[] learned = new double[3];
    private final double[] flatUntil = new double[3];
    private Frame picture;
    private byte[] before;
    private double beforeTime;
    private double motion;
    private double now = Double.NaN;
    private double camera;

    public Vision(RoadGeometry g) { this(g, USUAL_RATE); }

    /** @param rate floor speed to start with, for instance the one learned in the last run */
    public Vision(RoadGeometry g, double rate) {
        road = g;
        speed = new RoadSpeed(rate);
        map.feet = (1 / RoadGeometry.FEET - LaneStrips.S0) / LaneStrips.DS;
        for (int l = 0; l < 3; l++) {
            ahead.add(new ArrayList<Obstacle>());
            coming.add(new ArrayList<Arrival>());
        }
    }

    /** Forgets the road but keeps the learned speed. */
    public void reset() {
        floor.clear();
        map.clear();
        motion = 0;
        before = null;
        now = Double.NaN;
        for (int l = 0; l < 3; l++) {
            ahead.get(l).clear();
            beside[l] = false;
            learned[l] = 0;
            flatUntil[l] = 0;
        }
    }

    public void onFrame(Frame f, double cameraLane) { onFrame(f, cameraLane, (int) Math.round(cameraLane), false); }

    /**
     * @param cameraLane where the camera stands: -1 left lane, 0 middle, 1 right; it need not follow the
     *     runner all the way. Pictures taken while it moves are not used.
     * @param runnerLane the lane in which the runner hides the nearest part of the road
     * @param high true while the runner is in the air, in front of everything behind it
     */
    public void onFrame(Frame f, double cameraLane, int runnerLane, boolean high) {
        double t = f.tNanos / 1e9;
        if (!Double.isNaN(now) && (t <= now || t - now > 0.5)) {
            if (t == now) return;
            reset();
        }
        now = t;
        watchMotion(f);
        boolean steady = Math.abs(cameraLane - camera) < 1e-3;
        camera = cameraLane;
        if (steady) {
            strips.fill(f, road, cameraLane, high ? runnerLane - cameraLane : Double.NaN);
            float[][] odd = floor.odd(strips, now, runnerLane);
            picture = f;
            for (int l = 0; l < 3; l++) {
                map.add(now, l, odd[l], floor.from(l), floor.to(l), l - 1 - cameraLane, reach);
                double sum = 0;
                int n = 0;
                for (int i = Math.max(floor.from(l), (int) map.feet - 3); i < map.feet + 10; i++, n++) sum += odd[l][i];
                beside[l] = sum > 0.5 * n && now > flatUntil[l];
            }
        }
        for (int l = 0; l < 3; l++) coming.set(l, map.arrivals(l, now));
        for (int l = 0; l < 3; l++) judge(l);
    }

    private void judge(int l) {
        List<Obstacle> out = ahead.get(l);
        out.clear();
        for (Arrival a : coming.get(l)) {
            if (spills(l, a)) continue;
            if (a.time - now < 0.35 && a.strength >= 6 && a.time > learned[l] + 0.2) {
                learned[l] = a.time;
                speed.observe(a.speed, a.thick);
            }
            double r = a.speed / speed.rate();
            if (a.unsure < SURE && a.rise + a.unsure < FLAT && a.rise > 0.9 && a.length > 10 && r < RAISED) {
                if (a.time - now < 0.35) flatUntil[l] = Math.max(flatUntil[l], a.time + a.length / speed.rate() + 0.1);
                out.add(new Obstacle(Obstacle.Kind.FLAT, a.time, a.strength));
                continue;
            }
            if (r < BELOW || r > ABOVE) continue;
            if (r > RAISED) {
                // seen from the camera a raised thing arrives a little before its picture does
                double early = (1 - 1 / r) * (map.feet - LaneStrips.ZERO) / speed.rate();
                out.add(new Obstacle(Obstacle.Kind.BAR, a.time - early, a.strength));
            } else {
                out.add(new Obstacle(a.thick < RoadSpeed.TALL ? Obstacle.Kind.LOW : Obstacle.Kind.TALL, a.time, a.strength));
            }
        }
        Collections.sort(out, new Comparator<Obstacle>() {
            @Override public int compare(Obstacle a, Obstacle b) { return Double.compare(a.time, b.time); }
        });
    }

    private final ArrivalMap.Reach reach = new ArrivalMap.Reach() {
        private final float[] spot = new float[3];

        @Override public double from(int lane, int near, int far) {
            double off = lane - 1 - camera, side = off < 0 ? -1 : 1;
            if (Math.abs(off) < 0.5) return Double.POSITIVE_INFINITY;
            // a few picture rows inside, where the edge is no longer blurred
            double edge = LaneStrips.S0 + LaneStrips.DS * near;
            int row = Math.min((near + far) / 2, near + (int) Math.ceil(INSIDE * edge * edge / (LaneStrips.DS * picture.w)));
            double s = LaneStrips.S0 + LaneStrips.DS * row;
            int y = (int) Math.round(road.row(s) * picture.w);
            if (y < 0 || y >= picture.h) return 0;
            double last = Math.abs(off + LaneStrips.shift(off));
            for (double x = last; x < 5; x += 0.08) {
                int p = (int) Math.floor(road.column(side * x, s) * picture.w);
                // it may go on outside of the picture, but nobody has seen that
                if (p < 0 || p >= picture.w) break;
                p += y * picture.w;
                spot[0] = picture.y[p] & 255;
                spot[1] = picture.c[p] & 255;
                spot[2] = picture.d[p] & 255;
                if (FloorModel.distance(spot, strips.v[lane][row]) < SAME) last = x;
                else if (x - last > 0.3) break;
            }
            return last * (near - LaneStrips.ZERO) / (row - LaneStrips.ZERO);
        }
    };

    /**
     * The top of a tall thing reaches into the picture of the lane next to it: it is r times as fast as
     * the thing's foot, but also r times as far out as it really stands. What matters is from where it was
     * seen, not where the camera is now.
     */
    private boolean spills(int l, Arrival a) {
        double off = Math.abs(a.off);
        int inner = a.off > 0 ? l - 1 : l + 1;
        if (off < 0.5 || inner < 0 || inner > 2) return false;
        // how many times as far as the foot the thing must reach before it covers half of the lane
        double least = (off + LaneStrips.shift(off)) / (off - 1 + WIDE);
        for (Arrival foot : coming.get(inner)) {
            double r = a.speed / foot.speed, q = distance(a) / distance(foot);
            if (r > 1.2 && Math.abs(a.time - foot.time) < 0.4 && !stands(a, r)) return true;
            // too new for its speed to be known: it is where the top of the other would be
            if (a.strength < 8 && Math.abs(q / least - 1) < 0.15 && !stands(a, q)) return true;
        }
        return false;
    }

    /** True when something r times as far away as its foot was seen, more than twice, where only a thing of this lane can be. */
    private static boolean stands(Arrival a, double r) {
        double sum = 0;
        int n = 0;
        for (int i = 0; i < a.offs.length; i++) {
            if (a.reaches[i] / r < Math.abs(a.offs[i]) + 0.12) continue;
            sum += a.weights[i];
            n++;
        }
        return n > 2 && sum >= 3;
    }

    /** Rows from the camera to where the thing seems to be now. */
    private double distance(Arrival a) { return map.feet - LaneStrips.ZERO + a.speed * (a.time - now); }

    /** Compares coarse samples of pictures at least 60 ms apart. */
    private void watchMotion(Frame f) {
        int cols = f.w / GRID, rows = f.h / GRID;
        if (before != null && before.length == cols * rows) {
            if (now - beforeTime < 0.06) return;
            int changed = 0;
            for (int i = 0; i < before.length; i++) {
                if (Math.abs((before[i] & 255) - (f.y[(i / cols) * GRID * f.w + (i % cols) * GRID] & 255)) > 18) changed++;
            }
            double k = Math.min(1, (now - beforeTime) / 0.25);
            motion += k * ((changed * 50 >= before.length ? 1 : 0) - motion);
        } else {
            before = new byte[cols * rows];
        }
        for (int i = 0; i < before.length; i++) before[i] = f.y[(i / cols) * GRID * f.w + (i % cols) * GRID];
        beforeTime = now;
    }

    /** True while the picture keeps changing, as it does during a run. */
    public boolean running() { return motion > 0.5; }

    /** Obstacles of a lane (-1, 0, 1), nearest first. */
    public List<Obstacle> ahead(int lane) { return ahead.get(lane + 1); }

    /** Time of the last picture, in seconds. */
    public double now() { return now; }

    /** Floor speed in strip rows per second. */
    public double rate() { return speed.rate(); }

    /** True when something that arrives between these times, in seconds from now, can have gone unnoticed. */
    public boolean unseen(int lane, double from, double to) {
        for (double left = from; left < to + 0.05; left += 0.1) {
            if (!behind(lane, now + left) && map.sight(lane + 1, now + left, speed.rate()) < ArrivalMap.ENOUGH + 0.5) return true;
        }
        return false;
    }

    /** True for the time during which a known thing passes, which hides the road right behind it. */
    private boolean behind(int lane, double time) {
        for (Obstacle o : ahead(lane)) if (time > o.time - 0.05 && time < o.time + PASSING) return true;
        return false;
    }

    /** True when something fills the lane right next to the runner. */
    public boolean beside(int lane) { return beside[lane + 1]; }
}
