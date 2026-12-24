package local.runner.autoplay.sim;

/** Axis-aligned block on the track. */
public final class Box {
    public enum Kind { TALL, LOW, BAR, BANANA, WALL }

    public final Kind kind;
    public final double x1, x2, y1, y2;
    public double z1, z2;
    public final int rgb, seed;
    /** Texture strength 0..1; 0 = plain colour. */
    public final double tex;
    /** Set once the runner has run into it. */
    public boolean hit;

    public Box(Kind kind, double x1, double x2, double y1, double y2, double z1, double z2, int rgb, double tex, int seed) {
        this.kind = kind; this.x1 = x1; this.x2 = x2; this.y1 = y1; this.y2 = y2; this.z1 = z1; this.z2 = z2;
        this.rgb = rgb; this.tex = tex; this.seed = seed;
    }

    public boolean solid() { return kind == Kind.TALL || kind == Kind.LOW || kind == Kind.BAR; }
}
