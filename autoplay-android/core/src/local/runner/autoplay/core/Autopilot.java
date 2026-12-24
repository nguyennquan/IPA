package local.runner.autoplay.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Watches the pictures and says when to swipe. */
public final class Autopilot {
    /** Road speed of the last run is kept for the next one, but not a wild one. */
    private static final double SLOW = 70;
    private static final double FAST = 260;
    /** After standing still for so long, the next run starts in the middle lane. */
    private static final double BREAK = 1;
    /** The road in a lane must have been seen for this long after arriving there. */
    private static final double SOON = 0.35;

    private final Settings set;
    private final Vision vision;
    private final Planner planner;
    private final SideMotion side;
    private final LaneTracker track;
    private final List<List<Obstacle>> ahead = new ArrayList<List<Obstacle>>();
    private final boolean[] beside = new boolean[3];
    private final boolean[] unseen = new boolean[3];
    private double last = Double.NaN;
    private double busyUntil;
    private double movedAt;
    private double airFrom;
    private double airTo;
    private double ranAt;
    private Action action = Action.NONE;

    public Autopilot(RoadGeometry g, Settings s) { this(g, s, Vision.USUAL_RATE); }

    /** @param rate floor speed to start with, see {@link Vision#rate()} */
    public Autopilot(RoadGeometry g, Settings s, double rate) {
        set = s.copy();
        vision = new Vision(g, Math.max(SLOW, Math.min(FAST, rate)));
        planner = new Planner(set);
        side = new SideMotion(g);
        track = new LaneTracker(set);
        for (int l = -1; l <= 1; l++) ahead.add(vision.ahead(l));
        planner.ahead = ahead;
        planner.beside = beside;
        planner.unseen = unseen;
        reset();
    }

    /** Call when a new run may have started: back to the middle lane, nothing on the road. */
    public void reset() {
        vision.reset();
        side.clear();
        track.clear();
        last = Double.NaN;
        busyUntil = movedAt = airFrom = airTo = ranAt = Double.NEGATIVE_INFINITY;
    }

    /** @return the swipe to make right now */
    public Action onFrame(Frame f) { return action = think(f); }

    /** Follows the run without deciding anything, while the user plays. */
    public void watch(Frame f) {
        see(f);
        action = Action.NONE;
    }

    /** Takes in a picture. */
    private void see(Frame f) {
        double t = f.tNanos / 1e9;
        if (t < last) reset();
        if (t - last > 0.5) {
            side.clear();
            track.pause();
        }
        last = t;
        track.onFrame(t, side.onFrame(f, track.expected()));
        double way = side.settled();
        if (way == way) track.settled(way);
        vision.onFrame(f, track.camera(), track.lane(), t > airFrom && t < airTo);
        set.latency = track.latency();
        set.confirm = track.confirm();
        if (vision.running()) {
            if (t - ranAt > BREAK) track.clear();
            ranAt = t;
        }
        for (int l = 0; l < 3; l++) {
            beside[l] = vision.beside(l - 1);
            unseen[l] = vision.unseen(l - 1, 0, set.latency + set.change + SOON);
        }
    }

    private Action think(Frame f) {
        see(f);
        double t = last, starts = t + set.latency;
        if (!vision.running() || starts < busyUntil) return Action.NONE;
        // a jump cannot wait until the last lane change shows, the next lane change has to
        int lane = track.waiting() ? Math.max(-1, Math.min(1, track.lane() + track.expected())) : track.lane();
        double free = track.waiting() ? Math.max(t + Planner.STEP, movedAt + set.confirm) : t;
        Action a = planner.decide(t, lane, free);
        switch (a) {
            case LEFT:
            case RIGHT:
                track.swiped(t, a == Action.LEFT ? -1 : 1);
                movedAt = t;
                busyUntil = starts + set.change;
                break;
            case JUMP:
                // in the air the runner hides the road ahead of itself
                airFrom = t + 0.3 * set.latency;
                airTo = starts + set.jump + 0.03;
                busyUntil = starts + set.jump;
                break;
            case SLIDE:
                busyUntil = starts + set.slide;
                break;
            default:
                break;
        }
        return a;
    }

    /** Lane the runner is in, or on its way to: -1 left, 0 middle, 1 right. */
    public int lane() { return track.lane(); }

    double camera() { return track.camera(); }

    /** What the autopilot made of the last picture, for the diagnostic tape. */
    public String trace() {
        StringBuilder s = new StringBuilder(String.format(Locale.US, "%s,run=%d,lane=%d,cam=%.2f,wait=%d,lat=%.2f,follow=%.2f,rate=%.0f", action,
                vision.running() ? 1 : 0, track.lane(), track.camera(), track.waiting() ? 1 : 0, track.latency(), track.follow(), vision.rate()));
        for (int l = 0; l < 3; l++) {
            s.append(',').append("LMR".charAt(l)).append('=');
            if (beside[l]) s.append('#');
            for (Obstacle o : ahead.get(l)) s.append(o.kind).append('@').append(String.format(Locale.US, "%.2f", o.time - last)).append(' ');
            if (s.charAt(s.length() - 1) == ' ') s.setLength(s.length() - 1);
        }
        return s.toString();
    }

    /** Seconds from a picture to the effect of the swipe it caused, as measured so far. */
    public double latency() { return track.latency(); }

    /** Seconds from a picture to the one that shows clearly the lane change it caused, as measured so far. */
    public double confirm() { return track.confirm(); }

    /** Share of a lane that the camera moves when the runner changes lanes, as measured so far. */
    public double follow() { return track.follow(); }

    public Vision vision() { return vision; }
}
