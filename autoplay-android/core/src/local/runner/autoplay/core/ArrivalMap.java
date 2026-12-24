package local.runner.autoplay.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

/**
 * Finds out when things arrive. The near edge of an object slides down its lane strip along a straight
 * line, because the runner's speed hardly changes within a second. Edges seen lately vote for all pairs
 * of arrival time and speed that fit them; the best pair is fitted to its edges, these are taken out,
 * and the rest votes again.
 */
final class ArrivalMap {
    /** Seconds per time cell. */
    static final double BIN = 0.025;
    static final int BINS = 96;
    static final int SPEEDS = 18;
    static final double SLOWEST = 55;
    static final double FASTEST = 420;
    static final double STEP = 1.125;
    /** Clear sight needed, in thirtieths of a second. */
    static final double ENOUGH = 3.0;
    /** Share of the pictures in which a real object's edge is found again. */
    static final double STEADY = 0.55;
    static final double MEMORY = 0.8;
    static final double AHEAD = 2.0;
    static final int WIN = 6;
    private static final int KEEP = 256;
    private static final int LOOKS = 128;
    /** Sightings of the far end needed to tell a pattern on the floor from a thing. */
    private static final int ENDS = 5;

    /** Strip row of the runner's feet. */
    double feet = 7.2;

    /** Tells how far outwards, at least, a thing stretches that is seen in a lane between two rows, in lanes at the near one. */
    interface Reach {
        double from(int lane, int near, int far);
    }

    /** One sighting of a near edge. */
    private static final class Edge {
        double time;
        double row;
        double weight;
        double thick;
        double reach;
        double off;
        /** The far end was out of sight: the thing is at least so thick. */
        boolean open;
        boolean used;
    }

    private final Edge[][] edges = new Edge[3][KEEP];
    private final int[] count = new int[3];
    private final double[][] lookTime = new double[3][LOOKS];
    private final double[][] lookWeight = new double[3][LOOKS];
    /** Rows that showed floor or the near edge of a thing. What is behind the edge is hidden. */
    private final BitSet[][] lookSeen = new BitSet[3][LOOKS];
    private final int[][] lookFrom = new int[3][LOOKS];
    private final int[][] lookTo = new int[3][LOOKS];
    private final int[] looks = new int[3];
    private final double[] last = new double[3];
    private final double[] speed = new double[SPEEDS];
    private final double[][] votes = new double[BINS][SPEEDS];
    private final double[] rise = new double[LaneStrips.ROWS];

    ArrivalMap() {
        for (int k = 0; k < SPEEDS; k++) speed[k] = SLOWEST * Math.pow(STEP, k);
        for (Edge[] e : edges) for (int i = 0; i < KEEP; i++) e[i] = new Edge();
        for (BitSet[] b : lookSeen) for (int i = 0; i < LOOKS; i++) b[i] = new BitSet(LaneStrips.ROWS);
        clear();
    }

    void clear() {
        Arrays.fill(count, 0);
        Arrays.fill(looks, 0);
        Arrays.fill(last, Double.NaN);
    }

    /** @param odd 0..1 per row, see {@link FloorModel} */
    void add(double now, int lane, float[] odd) { add(now, lane, odd, 26, LaneStrips.ROWS, 0, null); }

    /**
     * @param from first row that can be seen. A thing that has come nearer seems to begin there, but that is
     *     not its edge.
     * @param to row after the last one that can be seen
     * @param off how many lanes to the right of the camera the lane lies
     */
    void add(double now, int lane, float[] odd, int from, int to, double off, Reach reach) {
        if (to - from < 3 * WIN) return;
        double dt = Double.isNaN(last[lane]) ? 1 / 30.0 : now - last[lane];
        if (dt <= 0) return;
        last[lane] = now;
        double sight = Math.min(2, dt * 30);
        BitSet seen = lookSeen[lane][looks[lane] % LOOKS];
        seen.clear();
        for (int i = from; i < to; i++) if (odd[i] <= 0.5) seen.set(i);
        lookTime[lane][looks[lane] % LOOKS] = now;
        lookFrom[lane][looks[lane] % LOOKS] = from + WIN;
        lookTo[lane][looks[lane] % LOOKS] = to - WIN;
        lookWeight[lane][looks[lane]++ % LOOKS] = sight;
        int n = LaneStrips.ROWS;
        double before = 0, after = 0;
        for (int i = 0; i < WIN; i++) {
            before += odd[i];
            after += odd[i + WIN];
        }
        Arrays.fill(rise, 0);
        for (int i = WIN; i + WIN < n; i++) {
            rise[i] = (after - before) / WIN;
            before += odd[i] - odd[i - WIN];
            after += odd[i + WIN] - odd[i];
        }
        for (int i = Math.max(WIN, from + WIN); i + WIN < to; i++) {
            if (rise[i] < 0.4) continue;
            boolean top = true;
            for (int k = 1; k <= WIN && top; k++) top = rise[i] >= rise[i - k] && (i + k >= n || rise[i] > rise[i + k]);
            if (!top) continue;
            seen.set(i - WIN, i + WIN);
            Edge e = edges[lane][count[lane]++ % KEEP];
            e.time = now;
            e.row = i + GroundMotion.peak(rise[i - 1], rise[i], rise[i + 1]);
            e.weight = sight * Math.min(1, rise[i] * 1.2);
            int far = i;
            for (int k = i; k < n && k - far <= 4; k++) if (odd[k] > 0.5) far = k;
            e.off = off;
            e.open = far >= to - WIN;
            e.thick = (far + 1 - LaneStrips.ZERO) / (e.row - LaneStrips.ZERO);
            e.reach = reach == null ? Double.POSITIVE_INFINITY : reach.from(lane, i + 1, Math.max(i + 1, far));
        }
    }

    /** For how long, in thirtieths of a second, a thing on the floor that arrives at that time would have been in sight. */
    double sight(int lane, double due, double rate) {
        double sum = 0;
        for (int i = 0; i < Math.min(LOOKS, looks[lane]); i++) {
            if (last[lane] - lookTime[lane][i] > MEMORY) continue;
            double row = feet + rate * (due - lookTime[lane][i]);
            if (row > lookFrom[lane][i] && row < lookTo[lane][i] && lookSeen[lane][i].get((int) row)) sum += lookWeight[lane][i];
        }
        return sum;
    }

    private static int slot(long bin) { return (int) Math.floorMod(bin, (long) BINS); }

    private void vote(Edge e, double now, double sign) {
        for (int k = 0; k < SPEEDS; k++) {
            double due = e.time + (e.row - feet) / speed[k];
            if (due < now - 0.1 || due > now + AHEAD) continue;
            double x = due / BIN - 0.5;
            long c = Math.round(x);
            for (long b = c - 1; b <= c + 1; b++) {
                double d = Math.abs(b - x);
                if (d < 1.5) votes[slot(b)][k] += sign * e.weight * (1 - d / 1.5);
            }
        }
    }

    /** Everything on its way in this lane, nearest first. */
    List<Arrival> arrivals(int lane, double now) {
        List<Arrival> out = new ArrayList<Arrival>();
        List<Edge> open = new ArrayList<Edge>();
        for (double[] v : votes) Arrays.fill(v, 0);
        for (int i = 0; i < Math.min(KEEP, count[lane]); i++) {
            Edge e = edges[lane][i];
            // time during which the lane could not be seen does not count
            if (last[lane] - e.time > MEMORY || now - e.time > 2 * MEMORY || e.time > now) continue;
            e.used = false;
            open.add(e);
            vote(e, now, 1);
        }
        for (int round = 0; round < 8; round++) {
            int bin = 0, k = 0;
            for (int b = 0; b < BINS; b++) for (int q = 0; q < SPEEDS; q++) if (votes[b][q] > votes[bin][k]) { bin = b; k = q; }
            if (votes[bin][k] < 0.6 * ENOUGH) break;
            long b0 = (long) Math.floor((now - 0.2) / BIN);
            double due = (b0 + Math.floorMod(bin - b0, (long) BINS) + 0.5) * BIN;
            Arrival a = fit(open, due, speed[k], now, lane);
            if (a != null) out.add(a);
        }
        for (int i = 1; i < out.size(); i++) {
            for (int j = i; j > 0 && out.get(j).time < out.get(j - 1).time; j--) out.set(j, out.set(j - 1, out.get(j)));
        }
        return out;
    }

    /** Takes the edges near one line out of the pool and fits the line to them; null when it is no real object. */
    private Arrival fit(List<Edge> open, double due, double u, double now, int lane) {
        List<Edge> on = new ArrayList<Edge>();
        double w = 0, first = 0, latest = 0;
        for (int pass = 0; pass < 3; pass++) {
            on.clear();
            double st = 0, sr = 0, stt = 0, str = 0;
            w = 0;
            first = Double.POSITIVE_INFINITY;
            latest = Double.NEGATIVE_INFINITY;
            for (Edge e : open) {
                double off = e.row - feet - u * (due - e.time);
                if (e.used || Math.abs(off) > (pass == 0 ? 5 : 3.5) + 0.03 * e.row) continue;
                on.add(e);
                double t = e.time - now, k = e.weight / (1 + 0.0004 * e.row * e.row);
                w += k;
                st += k * t;
                sr += k * e.row;
                stt += k * t * t;
                str += k * t * e.row;
                first = Math.min(first, e.time);
                latest = Math.max(latest, e.time);
            }
            double det = w * stt - st * st;
            if (on.size() < 3 || latest - first < 0.06 || det < 1e-9) break;
            double slope = (w * str - st * sr) / det, row = (sr - slope * st) / w;
            u = -slope;
            if (u < SLOWEST * 0.9 || u > FASTEST) break;
            due = now + (row - feet) / u;
        }
        double seen = 0;
        for (Edge e : on) {
            seen += e.weight;
            e.used = true;
            vote(e, now, -1);
        }
        if (on.isEmpty()) {
            // votes without edges are left-overs of rounding; make sure the search moves on
            for (int k = 0; k < SPEEDS; k++) votes[slot((long) Math.floor(due / BIN))][k] = 0;
            return null;
        }
        // any speed fits two sightings
        if (on.size() < 3 || seen < ENOUGH || latest - first < 0.06 || u < SLOWEST * 0.9 || u > FASTEST || due < now - 0.1) return null;
        // it should be found again in most pictures and still be in sight
        double looked = 0;
        for (int i = 0; i < Math.min(LOOKS, looks[lane]); i++) {
            double t = lookTime[lane][i], row = feet + u * (due - t);
            if (t >= first && t <= now && row > lookFrom[lane][i] && row < lookTo[lane][i]) looked += lookWeight[lane][i];
        }
        if (seen < STEADY * looked) return null;
        int newest = (looks[lane] - 1) % LOOKS;
        double here = feet + u * (due - last[lane]);
        if (here > lookFrom[lane][newest] + WIN && here < lookTo[lane][newest] && last[lane] - latest > 0.15) return null;
        Arrival a = new Arrival();
        a.time = due;
        a.speed = u;
        a.strength = seen;
        a.thick = thickness(on, latest);
        rise(on, latest, a);
        int n = on.size();
        a.offs = new float[n];
        a.reaches = new float[n];
        a.weights = new float[n];
        for (int i = 0; i < n; i++) {
            Edge e = on.get(i);
            a.offs[i] = (float) e.off;
            a.reaches[i] = (float) e.reach;
            a.weights[i] = (float) e.weight;
        }
        a.off = LaneStrips.median(a.offs.clone(), n);
        return a;
    }

    /**
     * What a thing hides ends at rise * (distance + length) from the camera: something that stands up hides
     * more road than it is long, a pattern on the floor does not. A line through the ends seen at different
     * distances tells both.
     */
    private static void rise(List<Edge> on, double latest, Arrival a) {
        double w = 0, x = 0, y = 0, xx = 0, xy = 0, yy = 0;
        int n = 0;
        for (Edge e : on) {
            if (e.open || latest - e.time > 0.5) continue;
            double d = e.row - LaneStrips.ZERO, end = e.thick * d, k = e.weight;
            w += k;
            x += k * d;
            y += k * end;
            xx += k * d * d;
            xy += k * d * end;
            yy += k * end * end;
            n++;
        }
        if (n < ENDS) return;
        double sxx = xx - x * x / w, sxy = xy - x * y / w, syy = yy - y * y / w;
        if (sxx < 1) return;
        a.rise = sxy / sxx;
        a.length = (y - a.rise * x) / w / a.rise;
        a.unsure = Math.sqrt(Math.max(0, syy - a.rise * sxy) / sxx / (n - 2));
    }

    /** From the latest sightings; where the far end was out of sight, only a minimum is known. */
    private static double thickness(List<Edge> on, double latest) {
        float[] whole = new float[on.size()];
        int n = 0;
        double least = 1;
        for (Edge e : on) {
            if (e.open) least = Math.max(least, e.thick);
            else if (latest - e.time < 0.2) whole[n++] = (float) e.thick;
        }
        return n == 0 ? least : Math.max(least, LaneStrips.median(whole, n));
    }
}
