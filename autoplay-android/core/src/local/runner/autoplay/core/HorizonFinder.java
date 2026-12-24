package local.runner.autoplay.core;

import java.util.Arrays;

/**
 * Finds the row of the vanishing point from the way the road moves. For the right row the whole floor
 * moves by one shift; for a wrong one it tears apart. Each row is scored by how well a moving floor
 * explains two pictures, minus how well a frozen picture does.
 */
public final class HorizonFinder {
    static final double STEP = 0.05;
    /** A moving floor shifts by at least this many rows between the two pictures. */
    static final int MIN_SHIFT = 5;
    static final int MIN_PAIRS = 10;
    static final double MIN_GAIN = 0.10;

    private final double lowest;
    private final double[] sum;
    private final double[] gain;
    private final RoadRaster a = new RoadRaster();
    private final RoadRaster b = new RoadRaster();
    private int pairs;

    public HorizonFinder(double lowest, double highest) {
        this.lowest = lowest;
        sum = new double[(int) Math.round((highest - lowest) / STEP) + 1];
        gain = new double[sum.length];
    }

    /** Two pictures of the same run, roughly 100 ms apart. */
    public void add(Frame older, Frame newer) {
        if (!moved(older, newer)) return;
        RoadGeometry g = new RoadGeometry();
        double top = -1;
        for (int k = 0; k < gain.length; k++) {
            g.horizon = lowest + k * STEP;
            a.fill(older, g);
            b.fill(newer, g);
            double best = -1;
            int at = MIN_SHIFT;
            for (int n = MIN_SHIFT; n < GroundMotion.MAX_SHIFT; n += 2) {
                double v = GroundMotion.agreement(a, b, n, 0, 2);
                if (v > best) {
                    best = v;
                    at = n;
                }
            }
            for (int n = Math.max(MIN_SHIFT, at - 1); n <= at + 1; n++) best = Math.max(best, GroundMotion.agreement(a, b, n, 0, 2));
            gain[k] = best - Math.max(0, GroundMotion.agreement(a, b, 0, 0, 2));
            top = Math.max(top, gain[k]);
        }
        if (top <= 0) return;
        for (int k = 0; k < sum.length; k++) sum[k] += gain[k];
        pairs++;
    }

    public boolean ready() {
        if (pairs < MIN_PAIRS) return false;
        double[] v = sum.clone();
        Arrays.sort(v);
        double best = v[v.length - 1] / pairs, middle = v[v.length / 2] / pairs;
        return best >= MIN_GAIN && best - middle >= MIN_GAIN;
    }

    public double horizon() {
        int k = 0;
        for (int i = 1; i < sum.length; i++) if (sum[i] > sum[k]) k = i;
        double off = k == 0 || k == sum.length - 1 ? 0 : GroundMotion.peak(sum[k - 1], sum[k], sum[k + 1]);
        return lowest + (k + off) * STEP;
    }

    /** False for a frozen picture: a menu, a pause, or the same frame twice. */
    private static boolean moved(Frame p, Frame q) {
        long d = 0;
        int n = 0;
        for (int i = 0; i < p.y.length; i += 7, n++) d += Math.abs((p.y[i] & 255) - (q.y[i] & 255));
        return d > 4L * n;
    }
}
