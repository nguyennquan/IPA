package local.runner.autoplay.sim;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Everything there is to draw: floor look, boxes and the runner. */
public final class World {
    /** GAME copies what the real clip shows: smooth floor, light near the runner, scenery far below. */
    public enum Floor { NOISE, TILES, PLANKS, PLAIN, GAME }

    /** Flat patch of another colour; stripes may crawl forward, like the arrows on a speed pad. */
    public static final class Pad {
        final double x1, x2, z1, z2, crawl;
        final int rgb, stripe;

        Pad(double x1, double x2, double z1, double z2, int rgb, int stripe, double crawl) {
            this.x1 = x1; this.x2 = x2; this.z1 = z1; this.z2 = z2; this.rgb = rgb; this.stripe = stripe; this.crawl = crawl;
        }
    }

    public final List<Pad> pads = new ArrayList<Pad>();
    /** Depth of the scenery below the road. */
    public double deep = 0;

    public final List<Box> boxes = new ArrayList<Box>();
    public Floor floor = Floor.NOISE;
    public int floorRgb = 0x30507a;
    public double floorContrast = 0.35;
    public boolean laneLines = true;
    /** Bends the far track down, as the game's curvature shader does. */
    public double bend = 0;
    public int noise = 3;
    public int seed = 1;

    // runner state, in lane units
    public double runnerX, runnerY, runnerZ, runnerH = 1.3;
    public double cameraX;

    public World() { }

    public World(int seed) {
        this.seed = seed;
        Random r = new Random(seed);
        floor = Floor.values()[r.nextInt(3)];
        floorRgb = rgb(40 + r.nextInt(150), 40 + r.nextInt(150), 40 + r.nextInt(150));
        floorContrast = 0.2 + 0.3 * r.nextDouble();
        laneLines = r.nextInt(4) != 0;
        noise = 2 + r.nextInt(3);
    }

    /** A track that looks like the clip. */
    public static World game(int seed) {
        World w = new World(seed);
        Random r = new Random(seed * 31L + 7);
        w.floor = Floor.GAME;
        w.floorContrast = 0.05;
        w.floorRgb = rgb(20 + r.nextInt(110), 30 + r.nextInt(110), 30 + r.nextInt(130));
        w.laneLines = r.nextInt(5) != 0;
        w.deep = 1 + 2 * r.nextDouble();
        w.noise = 3 + r.nextInt(3);
        return w;
    }

    public void pad(double x1, double x2, double z1, double z2, int rgb, int stripe, double crawl) {
        pads.add(new Pad(x1, x2, z1, z2, rgb, stripe, crawl));
    }

    public static int rgb(int r, int g, int b) { return (r << 16) | (g << 8) | b; }

    public Box add(Box.Kind k, double x1, double x2, double y1, double y2, double z1, double z2, int rgb, double tex) {
        Box b = new Box(k, x1, x2, y1, y2, z1, z2, rgb, tex, boxes.size() * 7919 + seed);
        boxes.add(b);
        return b;
    }

    private static final float[] TABLE = new float[1 << 16];

    static {
        Random r = new Random(12345);
        for (int i = 0; i < TABLE.length; i++) TABLE[i] = r.nextFloat();
    }

    static double hash(int x, int y, int s) {
        int n = x * 374761393 + y * 668265263 + s * 1274126177;
        return TABLE[(n ^ (n >>> 15)) & 0xffff];
    }

    private static int down(double v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }

    /** Smooth noise, 0..1. */
    static double noise(double x, double y, int s) {
        int xi = down(x), yi = down(y);
        double fx = x - xi, fy = y - yi;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        double a = hash(xi, yi, s) * (1 - fx) + hash(xi + 1, yi, s) * fx;
        double b = hash(xi, yi + 1, s) * (1 - fx) + hash(xi + 1, yi + 1, s) * fx;
        return a * (1 - fy) + b * fy;
    }

    double floorShade(double x, double z) {
        double n = 0.6 * noise(x * 3.1, z * 3.1, seed) + 0.4 * noise(x * 8.3, z * 8.3, seed + 5);
        double v = 1 + floorContrast * (n - 0.5) * 2;
        if (floor == Floor.TILES) {
            double a = z * 1.25 - Math.floor(z * 1.25), b = x * 2 - Math.floor(x * 2);
            if (a < 0.08 || b < 0.05) v *= 1 - floorContrast;
        } else if (floor == Floor.PLANKS) {
            int p = (int) Math.floor(z * 2.2);
            v *= 1 + floorContrast * (hash(p, 0, seed) - 0.5);
            if (z * 2.2 - p < 0.1) v *= 1 - floorContrast;
        } else if (floor == Floor.GAME) {
            v *= (x < -0.5 ? 0.92 : x > 0.5 ? 0.8 : 1);
        } else if (floor == Floor.PLAIN) {
            v = 1;
        }
        return v;
    }
}
