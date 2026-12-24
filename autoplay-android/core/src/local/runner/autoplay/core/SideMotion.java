package local.runner.autoplay.core;

/**
 * Measures how far the camera moves sideways from picture to picture. Seen in lanes instead of pixels,
 * everything that stands still in the world keeps its column while the runner runs straight on, whatever
 * its distance; a lane change slides all columns together. The brightness across the road is therefore
 * compared with that of the last picture, in several bands of distance.
 */
final class SideMotion {
    /** Lanes per column. */
    static final double DX = 0.05;
    static final int CELLS = 96;
    static final int BANDS = 14;
    /** Furthest move between two pictures, in columns; a whole lane more would look the same again. */
    static final int MAX = 11;
    private static final double NEAR = 0.62;
    private static final double FAR = 2.7;
    private static final int LINES = 5;
    /** Differences above this are some other thing coming into sight. */
    private static final float CAP = 40;
    /** A move must explain the new picture this much better than no move. */
    private static final double SURE = 0.9;
    private static final double STILL_SURE = 0.97;
    /** No camera moves sideways faster than this, in lanes per second. */
    private static final double FASTEST = 9;
    /** The runner hides the middle lane up to here, so many lanes to either side. */
    private static final double BODY = 1.3;
    private static final double HALF = 0.45;

    /** Shortest and longest way between two rests that is one lane change, in columns. */
    private static final int SHORT = 5;
    private static final int LONG = 25;
    /** Seconds without a move until the camera counts as resting. */
    private static final double CALM = 0.08;
    /** Pictures needed to know how the road looks from a resting camera, and the most that are used. */
    private static final int LOOKS = 4;
    private static final int ENOUGH = 12;
    /** Every other way must explain the picture this much worse than the best one. */
    private static final double CLEAR = 1.2;
    /** Columns to either side with which a cell is compared to see lines and borders. */
    private static final int AROUND = 6;

    /** The look of the road over several pictures: each cell's usual brightness and how much it varies. */
    private static final class Look {
        private final float[][] mean = new float[BANDS][CELLS];
        private final float[][] spread = new float[BANDS][CELLS];
        private final float[][] line = new float[BANDS][CELLS];
        int count;

        void add(float[][] now) {
            boolean first = count++ == 0;
            float k = 1f / Math.min(count, ENOUGH);
            for (int b = 0; b < BANDS; b++) {
                for (int i = 0; i < CELLS; i++) {
                    float d = first ? 0 : now[b][i] - mean[b][i];
                    mean[b][i] = first ? now[b][i] : mean[b][i] + k * d;
                    spread[b][i] = first ? 0 : spread[b][i] + k * (Math.abs(d) - spread[b][i]);
                }
            }
        }

        /** Keeps only what stands out from its surroundings: lines and borders. */
        void sharpen() {
            for (int b = 0; b < BANDS; b++) {
                for (int i = 0; i < CELLS; i++) {
                    float sum = 0;
                    int n = 0;
                    for (int j = Math.max(0, i - AROUND); j <= Math.min(CELLS - 1, i + AROUND); j++) {
                        if (Float.isNaN(mean[b][j])) continue;
                        sum += mean[b][j];
                        n++;
                    }
                    line[b][i] = mean[b][i] - sum / n;
                }
            }
        }

        /** How badly this look fits another one, d columns further right. What varies counts less. */
        double differs(Look o, int d) {
            double sum = 0, w = 0;
            for (int b = 0; b < BANDS; b++) {
                boolean body = NEAR + (FAR - NEAR) * b / BANDS < BODY;
                for (int i = Math.max(0, -d); i < CELLS - Math.max(0, d); i++) {
                    if (body && (Math.abs(x(i)) < HALF || Math.abs(x(i + d)) < HALF)) continue;
                    float q = Math.abs(line[b][i] - o.line[b][i + d]);
                    if (q != q) continue;
                    double k = 1 / (1 + 0.1 * (spread[b][i] + o.spread[b][i + d]));
                    sum += k * Math.min(q, CAP);
                    w += k;
                }
            }
            return w < 40 ? CAP : sum / w;
        }
    }

    private final RoadGeometry road;
    /** The usual look of the road since the camera came to rest, and at the rest before. */
    private Look rest = new Look();
    private Look before = new Look();
    private boolean moved;
    /** Sum of the steps since the camera left its rest. */
    private double gone;
    private double movedAt;
    private double way = Double.NaN;
    private float[][] now = new float[BANDS][CELLS];
    private float[][] old = new float[BANDS][CELLS];
    private boolean known;
    private double last;
    private double time;
    private final double[] cost = new double[2 * MAX + 1];

    SideMotion(RoadGeometry g) {
        road = g;
        clear();
    }

    void clear() {
        known = moved = false;
        last = 0;
        rest.count = 0;
        movedAt = Double.NEGATIVE_INFINITY;
        way = Double.NaN;
    }

    private static double x(int cell) { return (cell - (CELLS - 1) / 2.0) * DX; }

    double onFrame(Frame f) { return onFrame(f, 0); }

    /**
     * @param expect the side to which the camera is about to move because of a swipe, or 0
     * @return lanes the camera moved to the right since the last picture
     */
    double onFrame(Frame f, int expect) {
        double m = measure(f, expect);
        watchRest(time, m);
        return m;
    }

    private double measure(Frame f, int expect) {
        float[][] swap = old;
        old = now;
        now = swap;
        read(f);
        double t = f.tNanos / 1e9, gap = t - time;
        time = t;
        if (!known) {
            known = true;
            return 0;
        }
        int best = MAX, reach = (int) Math.min(MAX, Math.ceil((FASTEST * gap + DX) / DX));
        for (int d = -MAX; d <= MAX; d++) cost[d + MAX] = difference(d);
        for (int d = -reach; d <= reach; d++) if (cost[d + MAX] < cost[best]) best = d + MAX;
        // standing still is by far the most likely, unless the camera was moving that way a moment ago or is about to
        boolean likely = Math.abs(last) > 0.08 && last * (best - MAX) > 0 || expect * (best - MAX) > 0;
        if (cost[best] > (likely ? STILL_SURE : SURE) * cost[MAX]) return last = 0;
        double off = best == 0 || best == 2 * MAX ? 0 : -GroundMotion.peak(-cost[best - 1], -cost[best], -cost[best + 1]);
        return last = (best - MAX - off) * DX;
    }

    /** @return lanes from the place where the camera rested before to where it rests now, told once; NaN otherwise */
    double settled() {
        double w = way;
        way = Double.NaN;
        return w;
    }

    private void watchRest(double t, double step) {
        if (Math.abs(step) > 0.015) {
            if (rest.count >= LOOKS) {
                Look swap = before;
                before = rest;
                rest = swap;
                before.sharpen();
                moved = true;
                gone = 0;
            }
            gone += step;
            rest.count = 0;
            movedAt = t;
            return;
        }
        if (t - movedAt < CALM) return;
        rest.add(now);
        if (!moved || rest.count < LOOKS) return;
        double w = compare(gone > 0 ? 1 : -1);
        if (w != w && rest.count < ENOUGH) return;
        moved = false;
        // a lane further looks nearly the same; the steps tell when there were two lane changes in one
        if (Math.abs(gone) < 1.4 * Math.abs(w) + 0.2) way = w;
    }

    /** The way to that side which explains best how the road looks now, or NaN when that is not clear. */
    private double compare(int side) {
        rest.sharpen();
        double[] c = new double[LONG + 2];
        int best = SHORT;
        for (int d = SHORT - 1; d <= LONG + 1; d++) {
            c[d] = rest.differs(before, side * d);
            if (d <= LONG && c[d] < c[best]) best = d;
        }
        if (best == SHORT || best == LONG) return Double.NaN;
        for (int d = SHORT; d <= LONG; d++) if (Math.abs(d - best) > 4 && c[d] < CLEAR * c[best]) return Double.NaN;
        return side * (best + GroundMotion.peak(-c[best - 1], -c[best], -c[best + 1])) * DX;
    }

    private void read(Frame f) {
        for (int b = 0; b < BANDS; b++) {
            float[] line = now[b];
            java.util.Arrays.fill(line, 0);
            for (int k = 0; k < LINES; k++) {
                double s = NEAR + (FAR - NEAR) * (b + (k + 0.5) / LINES) / BANDS;
                int y = (int) (road.row(s) * f.w);
                if (y < 0 || y >= f.h) {
                    line[0] = Float.NaN;
                    break;
                }
                for (int i = 0; i < CELLS; i++) {
                    int p = (int) Math.floor(road.column(x(i), s) * f.w);
                    line[i] += p < 0 || p >= f.w ? Float.NaN : (f.y[y * f.w + p] & 255) / (float) LINES;
                }
            }
        }
    }

    /** Mean difference when the new picture is compared with the old one d columns further right. */
    private double difference(int d) {
        double sum = 0;
        int n = 0;
        for (int b = 0; b < BANDS; b++) {
            if (Float.isNaN(now[b][0]) && Float.isNaN(now[b][CELLS / 2])) continue;
            boolean body = NEAR + (FAR - NEAR) * b / BANDS < BODY;
            for (int i = MAX; i < CELLS - MAX; i++) {
                if (body && (Math.abs(x(i)) < HALF || Math.abs(x(i + d)) < HALF)) continue;
                float q = Math.abs(now[b][i] - old[b][i + d]);
                if (q != q) continue;
                sum += Math.min(q, CAP);
                n++;
            }
        }
        return n < 100 ? CAP : sum / n;
    }
}
