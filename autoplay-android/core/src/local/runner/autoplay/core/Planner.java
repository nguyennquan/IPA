package local.runner.autoplay.core;

import java.util.List;

/**
 * Looks about one and a half seconds ahead and compares everything the runner could do: wait, change
 * lanes, jump, slide, and any sequence of these. It returns the first step of the cheapest plan, so a
 * plan is made anew from every picture and mistakes do not pile up.
 */
final class Planner {
    static final double STEP = 0.05;
    static final int STEPS = 32;
    /** Most steps to wait for the next lane change. */
    private static final int HOLD = 16;
    private static final double CRASH = 1;
    /** Prices of doing something without need. */
    private static final double MOVE = 0.06;
    private static final double LEAP = 0.10;
    /** Price of stepping into a lane before it has been looked at. */
    private static final double BLIND = 0.25;
    /** What looks like a pattern on the floor counts as this share of an obstacle. */
    private static final double DOUBT = 0.25;
    /** A jump or slide may start this much too early or too late and still work. */
    private static final double SLACK = 0.16;
    /** Seconds before an obstacle at which stepping aside is best. */
    private static final double ASIDE = 0.65;
    /** Seconds before an obstacle up to which stepping aside still works. */
    private static final double LAST = 0.04;
    private static final double TALL_LASTS = 0.30;
    private static final double THIN_LASTS = 0.08;
    private static final double EARLY = 0.04;

    /** Obstacles of the three lanes, left to right, nearest first. */
    List<List<Obstacle>> ahead;
    /** Which lanes are filled right next to the runner. */
    boolean[] beside;
    /** Which lanes have not been looked at for long enough to call them free. */
    boolean[] unseen;

    private final Settings set;
    /** By step, lane and the number of steps until the next lane change is possible. */
    private final double[][][] price = new double[STEPS + 1][3][HOLD + 1];
    private final Action[][][] step = new Action[STEPS + 1][3][HOLD + 1];
    private double now;

    Planner(Settings s) { set = s; }

    /**
     * @param lane where the runner is, or is going to: -1, 0 or 1
     * @param moveFrom time from which another lane change may be made
     */
    Action decide(double now, int lane, double moveFrom) {
        this.now = now;
        double start = now + set.latency;
        int change = steps(set.change), jump = steps(set.jump), slide = steps(set.slide);
        int again = steps(set.confirm - set.change);
        for (int l = 0; l < 3; l++) for (int c = 0; c <= HOLD; c++) price[STEPS][l][c] = l == 1 ? 0 : 0.015;
        for (int k = STEPS - 1; k >= 0; k--) {
            double a = start + k * STEP;
            for (int l = 0; l < 3; l++) {
                double run = run(l, a, a + STEP);
                double up = leap(l, a, set.jump, set.jumpLead, Obstacle.Kind.LOW);
                double down = leap(l, a, set.slide, set.slideLead, Obstacle.Kind.BAR);
                double left = l > 0 ? move(l, l - 1, a) + price[Math.min(STEPS, k + change)][l - 1][again] : 0;
                double right = l < 2 ? move(l, l + 1, a) + price[Math.min(STEPS, k + change)][l + 1][again] : 0;
                for (int c = 0; c <= HOLD; c++) {
                    price[k][l][c] = run + price[k + 1][l][Math.max(0, c - 1)];
                    step[k][l][c] = Action.NONE;
                    if (c == 0 && l > 0) offer(k, l, c, Action.LEFT, left);
                    if (c == 0 && l < 2) offer(k, l, c, Action.RIGHT, right);
                    offer(k, l, c, Action.JUMP, up + price[Math.min(STEPS, k + jump)][l][Math.max(0, c - jump)]);
                    offer(k, l, c, Action.SLIDE, down + price[Math.min(STEPS, k + slide)][l][Math.max(0, c - slide)]);
                }
            }
        }
        return step[0][lane + 1][steps(moveFrom - now)];
    }

    private static int steps(double seconds) { return (int) Math.max(0, Math.min(HOLD, Math.ceil(seconds / STEP - 1e-6))); }

    private void offer(int k, int l, int c, Action what, double cost) {
        if (cost < price[k][l][c] - 1e-4) {
            price[k][l][c] = cost;
            step[k][l][c] = what;
        }
    }

    /** Far things are less certain than near ones. */
    private double crash(Obstacle o) {
        double c = CRASH * Math.max(0.5, Math.min(1, 1.6 - 0.7 * (o.time - now)));
        return o.kind == Obstacle.Kind.FLAT ? DOUBT * c : c;
    }

    private double run(int l, double from, double to) {
        double c = 0;
        for (Obstacle o : ahead.get(l)) if (o.time >= from && o.time < to) c += crash(o);
        return c;
    }

    private double move(int l, int to, double a) {
        double c = MOVE, end = a + set.change, next = Double.POSITIVE_INFINITY;
        for (Obstacle o : ahead.get(l)) {
            if (o.time < a) continue;
            next = Math.min(next, o.time);
            if (o.time < a + 0.5 * set.change + LAST) c += crash(o);
        }
        for (Obstacle o : ahead.get(to)) {
            double gone = o.time + (o.kind == Obstacle.Kind.TALL ? TALL_LASTS : THIN_LASTS);
            if (o.time - 0.05 < end && gone > a + 0.3 * set.change) c += crash(o);
        }
        // in a moment more will be known about the lane beside
        if (a < now + set.latency + 0.15) c += beside[to] ? CRASH : unseen[to] ? BLIND : 0;
        if (next == Double.POSITIVE_INFINITY) return c + 0.05;
        double spare = next - end;
        if (spare < 0.2) c += 0.2 * (0.2 - spare) / 0.2;
        return c + 0.04 * Math.abs(next - a - ASIDE);
    }

    private double leap(int l, double a, double lasts, double lead, Obstacle.Kind passes) {
        double c = LEAP, last = 0.5 * set.change + LAST;
        for (Obstacle o : ahead.get(l)) {
            if (o.time < a || o.time >= a + lasts) continue;
            double off = Math.abs(o.time - a - lead) / SLACK;
            if (off > 1) c += crash(o);
            else if (o.kind == passes) c += 0.15 * off * off;
            // better than running into it, but not before stepping aside has become impossible
            else if (o.kind == Obstacle.Kind.TALL && passes == Obstacle.Kind.LOW) c += (0.8 + EARLY * Math.abs(o.time - a - last) / SLACK) * crash(o);
            else c += crash(o);
        }
        return c;
    }
}
