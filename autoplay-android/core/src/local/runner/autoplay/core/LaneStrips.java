package local.runner.autoplay.core;

/**
 * The road reduced to one colour per lane and distance step. Row i lies at s = S0 + DS * i, where
 * s = 1 / (picture rows below the horizon, in picture widths). In that unit the floor comes closer at
 * the same number of rows per second everywhere. The colour is the median across the lane, so things
 * much narrower than the lane (bananas, lane lines) do not count.
 */
final class LaneStrips {
    static final int ROWS = 300;
    static final double S0 = 0.55;
    static final double DS = 0.02;
    /** Row of the camera's own position. A thing r times as fast as the floor sits r times as far from here. */
    static final double ZERO = -10;
    private static final int SAMPLES = 13;
    /** Half of the lane width that is looked at. */
    static final double HALF = 0.36;
    /**
     * A tall thing in the lane between hides the inner half of the lane behind it. So a lane two away is
     * looked at a little further out.
     */
    static double shift(double off) { return Math.abs(off) < 1.2 ? 0 : off < 0 ? -0.2 : 0.2; }

    /** Half the width of a jumping runner, in lanes at its feet. */
    private static final double BODY = 0.4;

    /** [lane][row][channel]: brightness, red-minus-blue, green-minus-magenta. */
    final float[][][] v = new float[3][ROWS][3];
    /** False where the lane is outside the picture or behind the runner. */
    final boolean[][] ok = new boolean[3][ROWS];
    /** The colours across the lane of which v is the median: [lane][row][channel][sample], and how many there are. */
    final float[][][][] across = new float[3][ROWS][3][SAMPLES];
    final int[][] count = new int[3][ROWS];

    private final float[] sorted = new float[SAMPLES];

    /** @param cameraLane where the camera stands: -1 left lane, 0 middle, 1 right; fractions while moving */
    void fill(Frame f, RoadGeometry g, double cameraLane) { fill(f, g, cameraLane, Double.NaN); }

    /**
     * @param body how many lanes to the right of the camera the runner is while it is in the air and hides
     *     whatever lies behind it, or NaN
     */
    void fill(Frame f, RoadGeometry g, double cameraLane, double body) {
        byte[][] planes = {f.y, f.c, f.d};
        double feet = 1 / RoadGeometry.FEET, left = g.column(body - BODY, feet), right = g.column(body + BODY, feet);
        for (int i = 0; i < ROWS; i++) {
            double s = S0 + DS * i;
            double top = g.row(s + DS / 2) * f.w, bottom = g.row(s - DS / 2) * f.w;
            boolean inside = top >= 0 && bottom <= f.h - 1;
            int n = (int) Math.max(1, Math.min(5, Math.ceil(bottom - top)));
            for (int l = 0; l < 3; l++) {
                ok[l][i] = false;
                if (!inside) continue;
                int count = 0;
                float[][] sample = across[l][i];
                double off = l - 1 - cameraLane;
                for (int j = 0; j < SAMPLES; j++) {
                    double lanes = off + shift(off) + HALF * (2.0 * j / (SAMPLES - 1) - 1);
                    double at = g.column(lanes, s);
                    int x = (int) Math.floor(at * f.w);
                    if (x < 0 || x >= f.w || s > feet && at > left && at < right) continue;
                    float a = 0, b = 0, c = 0;
                    for (int k = 0; k < n; k++) {
                        // between two picture rows, so that far away the strip does not move in jumps
                        double y = top + (bottom - top) * (k + 0.5) / n - 0.5;
                        int q = (int) Math.max(0, Math.min(f.h - 2, Math.floor(y)));
                        float t = (float) Math.max(0, Math.min(1, y - q));
                        int p = q * f.w + x;
                        a += (planes[0][p] & 255) * (1 - t) + (planes[0][p + f.w] & 255) * t;
                        b += (planes[1][p] & 255) * (1 - t) + (planes[1][p + f.w] & 255) * t;
                        c += (planes[2][p] & 255) * (1 - t) + (planes[2][p + f.w] & 255) * t;
                    }
                    sample[0][count] = a / n;
                    sample[1][count] = b / n;
                    sample[2][count] = c / n;
                    count++;
                }
                this.count[l][i] = count;
                if (count < SAMPLES / 2) continue;
                ok[l][i] = true;
                for (int k = 0; k < 3; k++) {
                    System.arraycopy(sample[k], 0, sorted, 0, count);
                    v[l][i][k] = median(sorted, count);
                }
            }
        }
    }

    /** Sorts the first n values and returns the middle one. */
    static float median(float[] a, int n) {
        for (int i = 1; i < n; i++) {
            float x = a[i];
            int j = i - 1;
            for (; j >= 0 && a[j] > x; j--) a[j + 1] = a[j];
            a[j + 1] = x;
        }
        return (n & 1) == 1 ? a[n / 2] : (a[n / 2 - 1] + a[n / 2]) / 2;
    }
}
