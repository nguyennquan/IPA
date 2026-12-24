package local.runner.autoplay.core;

/**
 * Where the road is on screen. Lengths are in frame widths, so they do not depend on the capture size.
 * Distances along the road are given as s, which grows evenly with the distance from the camera and is
 * scaled by the runner's feet: phones that show more or less of the road get the same numbers.
 */
public final class RoadGeometry {
    /** Row of the feet below the horizon in the real clip; s is 1 / FEET at the runner's feet. */
    static final double FEET = 1.44;

    /** Row of the vanishing point; may be negative when the capture is cropped. */
    public double horizon = 0.3;
    /** Column of the vanishing point. */
    public double center = 0.5;
    /** How much one lane widens per row, measured in the real clip: (0.198 + 0.144) px per px. */
    public double lane = 0.342;
    /** Rows from the horizon down to the runner's feet. */
    public double feet = FEET;

    public RoadGeometry copy() {
        RoadGeometry g = new RoadGeometry();
        g.horizon = horizon;
        g.center = center;
        g.lane = lane;
        g.feet = feet;
        return g;
    }

    /** True when what was measured with one of the two still holds for the other. */
    public boolean alike(RoadGeometry g) {
        return Math.abs(horizon - g.horizon) < 0.03 && Math.abs(feet / g.feet - 1) < 0.05 && Math.abs(lane / g.lane - 1) < 0.05;
    }

    /** Rows below the horizon at which the floor at s is seen. */
    double below(double s) { return feet / FEET / s; }

    /** Picture row of the floor at s. */
    double row(double s) { return horizon + below(s); }

    /** Picture column of a floor point so many lanes to the right of the camera. */
    double column(double lanes, double s) { return center + lanes * lane * below(s); }
}
