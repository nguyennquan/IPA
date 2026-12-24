package local.runner.autoplay.core;

/** Something that will reach the runner's feet in one lane. */
public final class Arrival {
    /** Same clock as the pictures, in seconds. */
    public double time;
    /** Apparent speed in strip rows per second: the floor's own speed, or more for raised things. */
    public double speed;
    /** How far the hidden road reaches: 1 = thin line, 2 = up to twice the distance. */
    public double thick;
    /**
     * How much farther the top of the thing seems to be than its foot: 1 for a pattern on the floor, more
     * for whatever stands up from it. NaN when the far end was not seen well enough.
     */
    public double rise = Double.NaN;
    /** Standard error of {@link #rise}. */
    public double unsure;
    /** Length along the road in strip rows; known together with {@link #rise}. */
    public double length = Double.NaN;
    /** From how many lanes away it was seen, usually; negative when it was to the left. */
    public double off;
    public double strength;
    /** For each sighting: from how many lanes away, how far outwards the thing stretched on screen, how much it counts. */
    float[] offs;
    float[] reaches;
    float[] weights;

    @Override public String toString() { return String.format("[t=%.2f v=%.0f thick=%.2f rise=%.2f+-%.2f off=%.0f e=%.1f]", time, speed, thick, rise, unsure, off, strength); }
}
