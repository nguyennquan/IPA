package local.runner.autoplay.core;

import java.util.Arrays;

/**
 * The road seen "from above". Row {@code i} holds the floor at {@code s = S0 + i * DS}, where
 * {@code s = 1 / (rows below the horizon)}; column {@code j} holds the direction {@code X0 + j * DX}.
 * Driving forward moves the whole floor by one constant number of rows, and a point above the
 * floor by proportionally more, always inside its own column.
 */
public final class RoadRaster {
    public static final int ROWS = 230;
    public static final int COLS = 112;
    public static final double S0 = 0.55;
    public static final double DS = 0.02;
    public static final double DX = 0.017;
    public static final double X0 = -DX * (COLS - 1) / 2;

    /** Local contrast (mean 0, spread about 1) of brightness and of red-minus-blue; 0 where unknown. */
    final float[] luma = new float[ROWS * COLS];
    final float[] chroma = new float[ROWS * COLS];
    /** False where the cell lies outside the picture. */
    final boolean[] ok = new boolean[ROWS * COLS];
    /** Plain averages before contrast is removed. */
    final float[] rawLuma = new float[ROWS * COLS];
    final float[] rawChroma = new float[ROWS * COLS];

    private int[] sumY = new int[0];
    private int[] sumC = new int[0];
    private final float[] lineY = new float[8192];
    private final float[] lineC = new float[8192];
    private final double[] acc = new double[(ROWS + 1) * (COLS + 1)];
    private final int[] cnt = new int[(ROWS + 1) * (COLS + 1)];

    static double s(int row) { return S0 + row * DS; }

    static double x(int col) { return X0 + col * DX; }

    /** Raster rows that one picture row covers at this distance. */
    static double rowsPerPixel(int row, int width) { return Math.max(1, s(row) * s(row) / (DS * width)); }

    public void fill(Frame f, RoadGeometry g) {
        int w1 = f.w + 1;
        if (sumY.length != w1 * (f.h + 1)) {
            sumY = new int[w1 * (f.h + 1)];
            sumC = new int[w1 * (f.h + 1)];
        }
        for (int v = 0, p = 0; v < f.h; v++) {
            int a = 0, b = 0, q = (v + 1) * w1 + 1;
            for (int u = 0; u < f.w; u++, p++, q++) {
                a += f.y[p] & 255;
                b += f.c[p] & 255;
                sumY[q] = sumY[q - w1] + a;
                sumC[q] = sumC[q - w1] + b;
            }
        }
        for (int i = 0; i < ROWS; i++) {
            double r = g.below(s(i));
            double top = g.row(s(i) + DS / 2) * f.w, bottom = g.row(s(i) - DS / 2) * f.w;
            if (bottom - top < 1) {
                double m = (top + bottom) / 2;
                top = m - 0.5;
                bottom = m + 0.5;
            }
            int o = i * COLS;
            if (top < 0 || bottom > f.h) {
                for (int j = 0; j < COLS; j++) clear(o + j);
                continue;
            }
            int t0 = (int) top, b0 = Math.min((int) bottom, f.h - 1);
            float tf = (float) (top - t0), bf = (float) (bottom - b0);
            for (int u = 0; u < w1; u++) {
                int a = t0 * w1 + u, b = b0 * w1 + u;
                lineY[u] = sumY[b] - sumY[a] + (sumY[b + w1] - sumY[b]) * bf - (sumY[a + w1] - sumY[a]) * tf;
                lineC[u] = sumC[b] - sumC[a] + (sumC[b + w1] - sumC[b]) * bf - (sumC[a + w1] - sumC[a]) * tf;
            }
            double half = Math.max(0.5, DX * r * f.w / 2);
            float area = (float) (2 * half * (bottom - top));
            for (int j = 0; j < COLS; j++) {
                double u = (g.center + x(j) * r) * f.w, left = u - half, right = u + half;
                if (left < 0 || right > f.w) {
                    clear(o + j);
                    continue;
                }
                int l0 = (int) left, r0 = Math.min((int) right, f.w - 1);
                float lf = (float) (left - l0), rf = (float) (right - r0);
                ok[o + j] = true;
                rawLuma[o + j] = (lineY[r0] - lineY[l0] + (lineY[r0 + 1] - lineY[r0]) * rf - (lineY[l0 + 1] - lineY[l0]) * lf) / area;
                rawChroma[o + j] = (lineC[r0] - lineC[l0] + (lineC[r0 + 1] - lineC[r0]) * rf - (lineC[l0 + 1] - lineC[l0]) * lf) / area;
            }
        }
        contrast(rawLuma, luma, f.w);
        contrast(rawChroma, chroma, f.w);
    }

    private void clear(int p) {
        ok[p] = false;
        rawLuma[p] = 0;
        rawChroma[p] = 0;
    }

    /**
     * Keeps only what changes along the road, divided by its local spread. Lane lines run along the
     * columns, so they vanish here; otherwise they would look like a floor that never moves.
     */
    private void contrast(float[] in, float[] out, int width) {
        sums(in, 1);
        for (int i = 0; i < ROWS; i++) {
            int hr = reach(i, width), i0 = Math.max(0, i - hr), i1 = Math.min(ROWS, i + hr + 1);
            for (int j = 0; j < COLS; j++) {
                int p = i * COLS + j;
                out[p] = ok[p] ? (float) (in[p] - box(i0, i1, j, j + 1)) : 0;
            }
        }
        sums(out, 2);
        for (int i = 0; i < ROWS; i++) {
            int hr = reach(i, width), i0 = Math.max(0, i - hr), i1 = Math.min(ROWS, i + hr + 1);
            for (int j = 0; j < COLS; j++) {
                int p = i * COLS + j;
                if (ok[p]) out[p] /= (float) (Math.sqrt(box(i0, i1, Math.max(0, j - 5), Math.min(COLS, j + 6))) + 3);
            }
        }
    }

    private static int reach(int row, int width) { return (int) Math.round(5 * Math.sqrt(rowsPerPixel(row, width))); }

    /** Prefix sums of the values, or of their squares. */
    private void sums(float[] in, int power) {
        int n = COLS + 1;
        Arrays.fill(acc, 0, n, 0);
        for (int i = 0; i < ROWS; i++) {
            double a = 0;
            int c = 0;
            for (int j = 0; j < COLS; j++) {
                int p = i * COLS + j, q = (i + 1) * n + j + 1;
                if (ok[p]) {
                    a += power == 1 ? in[p] : in[p] * in[p];
                    c++;
                }
                acc[q] = acc[q - n] + a;
                cnt[q] = cnt[q - n] + c;
            }
        }
    }

    /** Average over the known cells of a rectangle. */
    private double box(int i0, int i1, int j0, int j1) {
        int n = COLS + 1, a = i0 * n + j0, b = i0 * n + j1, c = i1 * n + j0, d = i1 * n + j1;
        return (acc[d] - acc[b] - acc[c] + acc[a]) / Math.max(1, cnt[d] - cnt[b] - cnt[c] + cnt[a]);
    }
}
