package local.runner.autoplay.core;

/**
 * Knows in which lane the runner is. A swipe counts only once the picture has slid sideways, so a lost
 * swipe or a push from something on the road does not leave the autopilot in the wrong lane. On the way
 * it learns how far the camera follows the runner and how long a swipe takes to show.
 */
final class LaneTracker {
    /** Smaller moves, in lanes, are trembling. */
    private static final double TREMBLE = 0.12;
    /** Enough to believe in a move that was asked for. */
    private static final double ASKED = 0.25;
    /** Share of a full move needed to believe in one that was not. */
    private static final double UNASKED = 0.45;
    /** Share of a full move from which on it was two lanes. */
    private static final double TWO = 1.75;
    /** Seconds without motion after which the camera has arrived. */
    private static final double REST = 0.07;
    /** A camera that moves for longer is not following a lane change. */
    private static final double LONGEST = 0.7;
    /** Two swipes lost within this time, both to the same side, ran into the edge of the road. */
    private static final double SOON = 3;
    private static final int KEEP = 5;

    private final Settings set;
    private final float[] ways = new float[KEEP];
    private final float[] rests = new float[KEEP];
    private final float[] delays = new float[KEEP];
    private final float[] waits = new float[KEEP];
    private int wayCount;
    private int restCount;
    /** The last lane change has not been measured at rest yet. */
    private boolean fresh;
    private int delayCount;
    private int waitCount;
    private double follow;
    private double latency;
    private double confirm;
    /** Assumed at first; the settings are updated with what is learned. */
    private final double start;
    private final double startConfirm;

    private int lane;
    private double gone;
    /** Way the camera still has to go to catch up with a lane change that already counts. */
    private double owed;
    private boolean riding;
    private double lastMove;
    private double since;
    private int swiped;
    private double swipedAt;
    private boolean shown;
    private int lost;
    private int lostBefore;
    private double lostAt;
    private int unseen;

    LaneTracker(Settings s) {
        set = s;
        follow = s.follow;
        latency = start = s.latency;
        confirm = startConfirm = s.confirm;
        clear();
    }

    /** A new run starts in the middle lane. What was learned about the game stays. */
    void clear() {
        lane = 0;
        gone = owed = 0;
        riding = false;
        lastMove = since = swipedAt = lostAt = Double.NEGATIVE_INFINITY;
        swiped = lost = lostBefore = 0;
    }

    /** Pictures are missing: nobody knows what moved meanwhile, but the runner is most likely still where it was. */
    void pause() {
        gone = owed = 0;
        riding = false;
        swiped = lost = 0;
    }

    /** The runner was told to change lanes: -1 left, 1 right. */
    void swiped(double t, int side) {
        if (swiped != 0 && !waiting()) {
            // the camera still follows the swipe before; the new one will show only after that
            owed = swiped * full() - gone;
            lane = lane();
            gone = 0;
        }
        swiped = side;
        swipedAt = t;
        shown = false;
        lost = 0;
    }

    /** @param side lanes the camera moved to the right since the last picture */
    void onFrame(double t, double side) {
        boolean before = moving();
        if (Math.abs(side) > 0.015) lastMove = t;
        if (riding) {
            riding = t - lastMove <= REST;
            return;
        }
        if (t - lastMove > REST) owed = 0;
        if (side * owed > 0) {
            double paid = Math.abs(side) < Math.abs(owed) ? side : owed;
            owed -= paid;
            side -= paid;
        }
        gone += side;
        if (swiped != 0 && !shown && !waiting()) {
            shown = true;
            waits[waitCount++ % KEEP] = (float) Math.min(0.7, t - swipedAt);
            confirm = middle(waits, waitCount, startConfirm);
        }
        if (moving()) {
            if (!before) since = t;
            if (t - since > LONGEST) ignore();
            else if (t - lastMove > REST) arrive();
            return;
        }
        if (t - lastMove > REST) gone = 0;
        if (swiped != 0 && t - swipedAt > latency + 0.6 * set.change + (delayCount == 0 ? 0.3 : 0.15)) giveUp(t);
    }

    private boolean moving() { return Math.abs(gone) > TREMBLE; }

    private double full() { return follow < 0.2 ? 1 : follow; }

    private boolean asked() {
        int way = gone > 0 ? 1 : -1;
        return Math.abs(gone) >= ASKED && (way == swiped || way == lost && since - lostAt < 0.3);
    }

    private void arrive() {
        int way = gone > 0 ? 1 : -1;
        double lanes = Math.abs(gone) / full();
        int steps = (int) Math.floor(lanes + 1 - UNASKED);
        if (asked()) {
            // one swipe is one lane, unless the camera went much further than any camera does for one
            steps = Math.abs(gone) > TWO * (restCount > 1 ? full() : Math.max(1, full())) ? 2 : 1;
            if (steps == 1) {
                ways[wayCount++ % KEEP] = (float) Math.min(1.1, Math.abs(gone));
                learnFollow();
                fresh = true;
            }
            learnLatency(since - swipedAt - 0.03);
        }
        if (steps > 0) {
            lostBefore = 0;
            lane = Math.max(-1, Math.min(1, lane + way * steps));
            swiped = lost = 0;
        }
        gone = 0;
    }

    /** Waits for the camera to come to rest without counting its way. */
    private void ignore() {
        riding = true;
        gone = owed = 0;
        swiped = lost = 0;
    }

    /** The way the camera went for the last lane change, measured again at rest. That is more exact than the sum of its steps. */
    void settled(double way) {
        if (!fresh) return;
        rests[restCount++ % KEEP] = (float) Math.min(1.1, Math.abs(way));
        learnFollow();
    }

    private void learnFollow() {
        fresh = false;
        int n = Math.min(KEEP, restCount);
        if (n == 0) {
            follow = middle(ways, wayCount, set.follow);
        } else {
            // until there are enough, the steps and what was assumed before count as well
            float[] v = java.util.Arrays.copyOf(rests, n < 3 ? n + 2 : n);
            if (n < 3) {
                v[n] = ways[(wayCount - 1) % KEEP];
                v[n + 1] = (float) set.follow;
            }
            follow = LaneStrips.median(v, v.length);
        }
        if (follow > 0.8) follow = 1;
    }

    private void learnLatency(double seconds) {
        delays[delayCount++ % KEEP] = (float) Math.max(0.04, Math.min(0.45, seconds));
        latency = middle(delays, delayCount, start);
    }

    /** Median of the last measurements. What was assumed before counts as one of them until there are enough. */
    private static double middle(float[] all, int count, double before) {
        int n = Math.min(KEEP, count);
        float[] v = new float[n + (count < 3 ? 1 : 0)];
        System.arraycopy(all, 0, v, 0, n);
        if (count < 3) v[n] = (float) before;
        return LaneStrips.median(v, v.length);
    }

    /** Nothing moved: the swipe was lost, unless this camera never moves at all. */
    private void giveUp(double t) {
        if (wayCount == 0 && ++unseen >= 2) {
            follow = 0;
            lane = Math.max(-1, Math.min(1, lane + swiped));
        } else {
            if (wayCount > 0 && lostBefore == swiped && t - lostAt < SOON) lane = swiped;
            lost = lostBefore = swiped;
            lostAt = t;
        }
        swiped = 0;
    }

    /** -1 left, 0 middle, 1 right; the new lane as soon as the move shows. */
    int lane() {
        if (swiped == 0 || waiting()) return lane;
        return Math.max(-1, Math.min(1, lane + swiped));
    }

    /** Where the camera stands, in lanes. */
    double camera() { return lane * follow - owed + (moving() ? gone : 0); }

    /** True while it is open whether the last swipe worked. */
    boolean waiting() { return swiped != 0 && gone * swiped < 0.4 * full(); }

    /** The side to which the camera is about to move: -1, 1 or 0 for none. */
    int expected() { return swiped; }

    /** Seconds from the picture that led to a swipe to the first picture that shows its effect. */
    double latency() { return latency; }

    /** Seconds from the picture that led to a swipe until its effect is clear. */
    double confirm() { return confirm; }

    double follow() { return follow; }
}
