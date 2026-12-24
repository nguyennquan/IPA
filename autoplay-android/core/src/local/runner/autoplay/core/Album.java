package local.runner.autoplay.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * A few pictures of the road, in pairs, to fit the lanes on. Pictures are big, so those no longer needed
 * are filled again instead of being thrown away thirty times a second.
 */
public final class Album {
    /** Nanoseconds between the pictures of a pair, at least and at most. */
    private static final long CLOSE = 84000000L;
    private static final long FAR = 135000000L;
    /** Nanoseconds from pair to pair. */
    private static final long EVERY = 1000000000L;
    private static final int SPARE = 3;
    /** A road that runs changes the picture by far more than this, a menu by less. */
    private static final double STILL = 3;

    private static final class Pair {
        final Frame a;
        final Frame b;
        /** Somebody may still be looking at it. */
        boolean lent;

        Pair(Frame a, Frame b) {
            this.a = a;
            this.b = b;
        }
    }

    private final int most;
    private final ArrayDeque<Pair> pairs = new ArrayDeque<Pair>();
    private final ArrayDeque<Frame> spare = new ArrayDeque<Frame>();
    private Frame first;
    private int w;
    private int h;

    public Album(int pairs) { most = pairs; }

    /** An empty picture to fill; old ones are used again. */
    public synchronized Frame take(int width, int height) {
        if (width != w || height != h) {
            pairs.clear();
            spare.clear();
            first = null;
            w = width;
            h = height;
        }
        Frame f = spare.poll();
        return f != null ? f : new Frame(w, h);
    }

    /** Gives a picture back. The album keeps it when it is worth keeping. */
    public synchronized void give(Frame f, boolean keep) {
        if (f.w != w || f.h != h) return;
        if (first != null && (!keep || f.tNanos <= first.tNanos || f.tNanos - first.tNanos > FAR)) {
            recycle(first);
            first = null;
        }
        if (!keep) {
            recycle(f);
        } else if (first == null) {
            Pair last = pairs.peekLast();
            if (last != null && f.tNanos > last.a.tNanos && f.tNanos - last.a.tNanos < EVERY) recycle(f);
            else first = f;
        } else if (f.tNanos - first.tNanos < CLOSE) {
            recycle(f);
        } else if (change(first, f) < STILL) {
            recycle(first);
            recycle(f);
            first = null;
        } else {
            pairs.add(new Pair(first, f));
            first = null;
            if (pairs.size() > most) {
                Pair old = pairs.poll();
                if (!old.lent) {
                    recycle(old.a);
                    recycle(old.b);
                }
            }
        }
    }

    /** Mean change of brightness from one picture to the other. */
    private static double change(Frame a, Frame b) {
        long sum = 0;
        int n = 0;
        for (int i = 0; i < a.y.length; i += 7, n++) sum += Math.abs((a.y[i] & 255) - (b.y[i] & 255));
        return sum / (double) n;
    }

    private void recycle(Frame f) { if (spare.size() < SPARE) spare.add(f); }

    public synchronized int count() { return 2 * pairs.size(); }

    /** Pictures 2k and 2k + 1 lie a tenth of a second apart, oldest first. */
    public synchronized List<Frame> pictures() {
        List<Frame> out = new ArrayList<Frame>();
        for (Pair p : pairs) {
            p.lent = true;
            out.add(p.a);
            out.add(p.b);
        }
        return out;
    }
}
