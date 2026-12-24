package local.runner.autoplay.core;

/** Something in a lane that the runner must react to. */
public final class Obstacle {
    public enum Kind {
        /** Low enough to jump over. */
        LOW,
        /** Hangs above the floor: slide under it. */
        BAR,
        /** Must be avoided. */
        TALL,
        /** Most likely only a pattern on the floor. */
        FLAT
    }

    public final Kind kind;
    /** When the runner reaches it, on the clock of the pictures, in seconds. */
    public final double time;
    /** How surely it is there: thirtieths of a second in clear sight. */
    public final double strength;

    public Obstacle(Kind kind, double time, double strength) {
        this.kind = kind;
        this.time = time;
        this.strength = strength;
    }

    @Override public String toString() { return kind + String.format("@%.2f(%.0f)", time, strength); }
}
