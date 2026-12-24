package local.runner.autoplay.core;

/** Measures how far the floor moved between two pictures. */
public final class GroundMotion {
    static final int MAX_SHIFT = 60;
    static final int MAX_SIDE = 5;
    /** Columns used on each side of the middle: 1.3 lanes. */
    static final int HALF = 26;
    /** Below this agreement the pictures do not show the same road. */
    static final double MIN_SCORE = 0.30;

    /** Raster rows the floor came closer. */
    public double shift;
    /** Raster columns the floor moved sideways. */
    public double side;
    /** 0..1, how well the two pictures agree at that shift. */
    public double score;

    private int best;
    private int bestSide;

    public boolean measure(RoadRaster old, RoadRaster now) { return measure(old, now, 0, MAX_SHIFT); }

    /** Looks only for shifts between {@code from} and {@code to} rows. */
    public boolean measure(RoadRaster old, RoadRaster now, int from, int to) {
        from = Math.max(0, from);
        to = Math.min(MAX_SHIFT, to);
        score = -1;
        search(old, now, from, to, 0, 0, 1);
        // a lane change slides the picture sideways, which ruins the straight-ahead match
        if (score < 0.55) search(old, now, from, to, -4, 4, 2);
        search(old, now, Math.max(from, best - 1), Math.min(to, best + 1), Math.max(-MAX_SIDE, bestSide - 1), Math.min(MAX_SIDE, bestSide + 1), 1);
        if (score < MIN_SCORE) return false;
        double c = agreement(old, now, best, bestSide, 1);
        double up = best > 0 ? agreement(old, now, best - 1, bestSide, 1) : c, dn = agreement(old, now, best + 1, bestSide, 1);
        double lf = agreement(old, now, best, bestSide - 1, 1), rt = agreement(old, now, best, bestSide + 1, 1);
        shift = best == 0 ? 0 : best + peak(up, c, dn);
        side = bestSide + peak(lf, c, rt);
        score = c;
        return score >= MIN_SCORE;
    }

    private void search(RoadRaster old, RoadRaster now, int from, int to, int left, int right, int step) {
        for (int d = left; d <= right; d += step) {
            for (int n = from; n <= to; n++) {
                double v = agreement(old, now, n, d, 2);
                if (v > score) {
                    score = v;
                    best = n;
                    bestSide = d;
                }
            }
        }
    }

    /** Offset of the top of the parabola through three samples. */
    static double peak(double a, double b, double c) {
        double k = a - 2 * b + c;
        return k > -1e-9 ? 0 : Math.max(-0.5, Math.min(0.5, 0.5 * (a - c) / k));
    }

    /**
     * Correlation of the current road with the older one moved by n rows and d columns.
     * Only the middle columns count: walls beside the road rise above the floor and move faster.
     */
    static double agreement(RoadRaster old, RoadRaster now, int n, int d, int step) {
        int C = RoadRaster.COLS, j0 = C / 2 - HALF, j1 = C / 2 + HALF;
        double ab = 0, aa = 1e-6, bb = 1e-6;
        for (int i = 0; i + n < RoadRaster.ROWS; i++) {
            double w = 1 / RoadRaster.rowsPerPixel(i, 240);
            double x = 0, y = 0, z = 0;
            for (int j = j0 + (i & 1) * (step - 1); j < j1; j += step) {
                int p = i * C + j, q = (i + n) * C + j - d;
                if (!now.ok[p] || !old.ok[q]) continue;
                float a = now.luma[p], b = old.luma[q], e = now.chroma[p], f = old.chroma[q];
                x += a * b + e * f;
                y += a * a + e * e;
                z += b * b + f * f;
            }
            ab += w * x;
            aa += w * y;
            bb += w * z;
        }
        return ab / Math.sqrt(aa * bb);
    }
}
