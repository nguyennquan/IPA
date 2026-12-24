package local.runner.autoplay.core;

import java.util.ArrayDeque;

/**
 * The floor's speed, learned from passing objects. Tall things stand on the floor and move with it.
 * Thin ones may also hang above it, which makes them look 1.35 to 2 times as fast.
 */
final class RoadSpeed {
    static final double LOWEST = 55;
    static final double HIGHEST = 330;
    static final double BAR_FROM = 1.35;
    static final double BAR_TO = 2.0;
    /** Objects that hide the road up to this many times their distance or more are tall. */
    static final double TALL = 1.45;
    private static final int KEEP = 12;

    private static final class Seen {
        final double log;
        final double weight;
        final boolean tall;

        Seen(double speed, double weight, boolean tall) {
            log = Math.log(speed);
            this.weight = weight;
            this.tall = tall;
        }
    }

    private final ArrayDeque<Seen> seen = new ArrayDeque<Seen>();
    private double rate;

    RoadSpeed(double start) {
        seen.addFirst(new Seen(start, 0.8, true));
        rate = start;
    }

    double rate() { return rate; }

    void observe(double speed, double thick) {
        boolean tall = thick >= TALL;
        seen.addFirst(new Seen(speed, tall ? 1 : 0.5, tall));
        if (seen.size() > KEEP) seen.removeLast();
        double best = -1, at = Math.log(rate);
        for (double v = Math.log(LOWEST); v < Math.log(HIGHEST); v += 0.02) {
            double sum = 0, age = 1;
            for (Seen s : seen) {
                double d = s.log - v, same = Math.exp(-d * d / (2 * 0.08 * 0.08));
                double bar = !s.tall && d > Math.log(BAR_FROM) && d < Math.log(BAR_TO) ? 0.7 : 0;
                sum += age * s.weight * Math.max(same, bar);
                age *= 0.8;
            }
            if (sum > best) {
                best = sum;
                at = v;
            }
        }
        double w = 0, x = 0, age = 1;
        for (Seen s : seen) {
            if (Math.abs(s.log - at) < 0.16) {
                w += age * s.weight;
                x += age * s.weight * s.log;
            }
            age *= 0.65;
        }
        if (w > 0) rate = Math.exp(x / w);
    }
}
