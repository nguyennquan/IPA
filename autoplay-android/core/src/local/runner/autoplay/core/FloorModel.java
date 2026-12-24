package local.runner.autoplay.core;

import java.util.Arrays;

/**
 * Tells floor from everything else. It walks each lane from the runner outwards, starting with the
 * colour the floor has next to the runner, and lets that colour drift slowly, as light and haze do.
 * Where the colour jumps, something covers the floor. A jump that has stayed at the same place on
 * screen for a second belongs to the scene's look and is accepted.
 */
final class FloorModel {
    static final int KEEP = 18;
    /** Seconds between remembered pictures. */
    static final double EVERY = 0.08;
    static final int ENOUGH = 5;
    /** Colour difference that never counts, whatever the noise. */
    static final double QUIET = 12;
    /** Share of the last pictures that must agree before a cell's colour is taken for granted. */
    static final double SETTLED = 0.75;
    static final double DRIFT = 0.15;
    /** The limit for "same colour" is this many times the usual unevenness of the floor. */
    static final double UNEVEN = 4;
    /** Things stand across the whole lane. Where this share of it still looks like floor there is only a banana or a line. */
    static final double SHARE = 0.3;
    private static final int COLOURS = 6;
    private static final int START = 14;

    /** Strip rows hidden by the runner in the runner's own lane. */
    int hidden = 36;

    private final float[][][][] past = new float[KEEP][3][LaneStrips.ROWS][3];
    private final boolean[][][] seen = new boolean[KEEP][3][LaneStrips.ROWS];
    private final float[][][] usual = new float[3][LaneStrips.ROWS][3];
    private final boolean[][] settled = new boolean[3][LaneStrips.ROWS];
    /** Floor colour by lane and row, learned wherever the walk found floor. */
    private final float[][][] shade = new float[3][LaneStrips.ROWS][3];
    private final boolean[][] shadeKnown = new boolean[3][LaneStrips.ROWS];
    /** Colours the runner has run on. */
    private final float[][] walked = new float[COLOURS][3];
    private int walkedCount;
    private final float[][] near = new float[3][3];
    private final boolean[] nearKnown = new boolean[3];
    private final double[] noise = new double[3];
    /** First row from which the floor's look is known. */
    private final int[] start = new int[3];
    private final int[] from = new int[3];
    private final int[] to = new int[3];
    private final float[][] raw = new float[3][LaneStrips.ROWS];
    private final float[][] odd = new float[3][LaneStrips.ROWS];
    private final float[] buffer = new float[Math.max(KEEP * START, LaneStrips.ROWS)];
    private final float[] five = new float[5];
    private final float[] colour = new float[3];
    private final float[] one = new float[3];
    private final float[] part = new float[3];
    private int count;
    private double last = Double.NEGATIVE_INFINITY;

    void clear() {
        count = 0;
        last = Double.NEGATIVE_INFINITY;
        Arrays.fill(nearKnown, false);
        Arrays.fill(noise, 0);
        for (boolean[] b : settled) Arrays.fill(b, false);
        for (boolean[] b : shadeKnown) Arrays.fill(b, false);
        walkedCount = 0;
    }

    /** Differences in the three planes as one number, in brightness steps. */
    static double distance(float[] a, float[] b) {
        return 0.6 * Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) + 1.4 * Math.abs(a[2] - b[2]);
    }

    float[][] odd(LaneStrips s, double now) { return odd(s, now, 0); }

    /** 0 = floor, 1 = clearly something else, per lane and row. The array is reused by the next call. */
    float[][] odd(LaneStrips s, double now, int runnerLane) {
        if (now - last >= EVERY) {
            remember(s, runnerLane);
            last = now;
        }
        for (int l = 0; l < 3; l++) {
            walk(s, l, first(l, runnerLane));
            // a median over five rows removes thin lines painted on the floor
            for (int i = 0; i < LaneStrips.ROWS; i++) {
                for (int k = 0; k < 5; k++) five[k] = raw[l][Math.max(0, Math.min(LaneStrips.ROWS - 1, i + k - 2))];
                odd[l][i] = LaneStrips.median(five, 5);
            }
        }
        return odd;
    }

    /** First row of a lane in which the last picture told floor from things; ROWS when there was none. */
    int from(int lane) { return from[lane]; }

    /** Row after the last one that was seen. */
    int to(int lane) { return to[lane]; }

    private int first(int l, int runnerLane) { return l - 1 == runnerLane ? hidden : 4; }

    /** A lane that has not shown enough floor yet is taken to be as uneven as the others. */
    private double limit(int l) { return Math.max(QUIET, UNEVEN * (noise[l] > 0 ? noise[l] : Math.max(noise[0], Math.max(noise[1], noise[2])))); }

    private void walk(LaneStrips s, int l, int from) {
        Arrays.fill(raw[l], 0);
        // nearer rows of a lane that has just come nearer are new; nobody knows how the floor looks there
        from = nearKnown[l] ? Math.max(from, start[l]) : LaneStrips.ROWS;
        while (from < LaneStrips.ROWS && !s.ok[l][from]) from++;
        this.from[l] = from;
        to[l] = LaneStrips.ROWS;
        while (to[l] > from && !s.ok[l][to[l] - 1]) to[l]--;
        if (!nearKnown[l]) return;
        double limit = limit(l);
        startColour(s, l, from, limit);
        int n = 0;
        for (int i = from; i < LaneStrips.ROWS; i++) {
            if (!s.ok[l][i]) continue;
            float[] v = s.v[l][i];
            double d = distance(v, colour);
            boolean same = d < limit;
            float[] floor = same ? null : known(v, l, i, limit);
            if (floor != null) {
                // not all the way to v: from one blurred row to the next that would lead into the colour of a thing
                for (int c = 0; c < 3; c++) colour[c] = 0.5f * (v[c] + floor[c]);
                same = true;
                d = 0;
            } else if (same) {
                buffer[n++] = (float) d;
            } else if (partly(s, l, i, limit)) {
                v = part;
                same = true;
                d = 0;
            }
            if (same) {
                for (int c = 0; c < 3; c++) {
                    colour[c] += DRIFT * (v[c] - colour[c]);
                    shade[l][i][c] = shadeKnown[l][i] ? shade[l][i][c] + 0.1f * (v[c] - shade[l][i][c]) : v[c];
                }
                shadeKnown[l][i] = true;
            }
            raw[l][i] = (float) Math.max(0, Math.min(1, (d - limit) / limit));
        }
        if (n > 20) {
            double m = median(n);
            noise[l] = noise[l] == 0 ? m : noise[l] + 0.1 * (m - noise[l]);
        }
    }

    /**
     * The known floor colour that v resembles, or null: one seen at this place before or, as long as this
     * place has not shown its floor, one the runner has run on.
     */
    private float[] known(float[] v, int l, int row, double limit) {
        if (shadeKnown[l][row] && distance(v, shade[l][row]) < limit) return shade[l][row];
        if (settled[l][row] && distance(v, usual[l][row]) < limit) return usual[l][row];
        return shadeKnown[l][row] ? null : ranOn(v, limit);
    }

    private float[] ranOn(float[] v, double limit) {
        for (int k = 0; k < walkedCount; k++) if (distance(v, walked[k]) < limit) return walked[k];
        return null;
    }

    /** Finds the share of the lane's width that looks like floor, and its colour. */
    private boolean partly(LaneStrips s, int l, int row, double limit) {
        Arrays.fill(part, 0);
        int n = 0;
        for (int j = 0; j < s.count[l][row]; j++) {
            for (int c = 0; c < 3; c++) one[c] = s.across[l][row][c][j];
            if (distance(one, colour) >= limit && !(shadeKnown[l][row] && distance(one, shade[l][row]) < limit)) continue;
            for (int c = 0; c < 3; c++) part[c] += one[c];
            n++;
        }
        if (n < SHARE * s.count[l][row]) return false;
        for (int c = 0; c < 3; c++) part[c] /= n;
        return true;
    }

    /** Starts from the lane's usual colour or, when the floor has just changed, from one already run on. */
    private void startColour(LaneStrips s, int l, int from, double limit) {
        System.arraycopy(near[l], 0, colour, 0, 3);
        int to = Math.min(LaneStrips.ROWS, from + START);
        for (int c = 0; c < 3; c++) {
            int n = 0;
            for (int i = from; i < to; i++) if (s.ok[l][i]) buffer[n++] = s.v[l][i][c];
            if (n == 0) return;
            five[c] = median(n);
        }
        float[] floor = distance(five, colour) < limit ? null : ranOn(five, limit);
        if (floor != null) System.arraycopy(floor, 0, colour, 0, 3);
    }

    /** Notes the colour next to the runner; it has carried the runner for most of the last second. */
    private void note(float[] c) {
        for (int k = 0; k < walkedCount; k++) {
            if (distance(c, walked[k]) < QUIET) {
                for (int q = 0; q < 3; q++) walked[k][q] += 0.1f * (c[q] - walked[k][q]);
                return;
            }
        }
        // the newest colour replaces the oldest one
        for (int k = Math.min(walkedCount, COLOURS - 1); k > 0; k--) System.arraycopy(walked[k - 1], 0, walked[k], 0, 3);
        System.arraycopy(c, 0, walked[0], 0, 3);
        if (walkedCount < COLOURS) walkedCount++;
    }

    private float median(int n) {
        Arrays.sort(buffer, 0, n);
        return buffer[n / 2];
    }

    /** True when a row has been seen often enough to know the floor there. */
    private boolean known(int l, int row, int have) {
        int n = 0;
        for (int k = 0; k < have; k++) if (seen[k][l][row]) n++;
        return n >= Math.min(have, ENOUGH);
    }

    private void remember(LaneStrips s, int runnerLane) {
        int slot = count++ % KEEP, have = Math.min(count, KEEP);
        for (int l = 0; l < 3; l++) {
            for (int i = 0; i < LaneStrips.ROWS; i++) {
                seen[slot][l][i] = s.ok[l][i];
                System.arraycopy(s.v[l][i], 0, past[slot][l][i], 0, 3);
                settled[l][i] = false;
                int n = 0;
                for (int c = 0; c < 3; c++) {
                    n = 0;
                    for (int k = 0; k < have; k++) if (seen[k][l][i]) buffer[n++] = past[k][l][i][c];
                    if (n < ENOUGH) break;
                    usual[l][i][c] = median(n);
                }
                if (n < KEEP * 2 / 3) continue;
                int same = 0;
                double limit = limit(l);
                for (int k = 0; k < have; k++) if (seen[k][l][i] && distance(past[k][l][i], usual[l][i]) < limit) same++;
                settled[l][i] = same >= SETTLED * n;
            }
            int from = first(l, runnerLane), n = 0;
            while (from < LaneStrips.ROWS && !(s.ok[l][from] && known(l, from, have))) from++;
            start[l] = from;
            for (int c = 0; c < 3; c++) {
                n = 0;
                for (int k = 0; k < have; k++) {
                    for (int i = from; i < Math.min(LaneStrips.ROWS, from + START); i++) if (seen[k][l][i]) buffer[n++] = past[k][l][i][c];
                }
                if (n < ENOUGH * START / 2) break;
                near[l][c] = median(n);
            }
            nearKnown[l] = n >= ENOUGH * START / 2;
            if (nearKnown[l] && from >= hidden) note(near[l]);
        }
    }
}
