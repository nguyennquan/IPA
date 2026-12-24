package local.runner.autoplay.core;

/**
 * The road grid as the user drags it into place: first the feet and the lanes next to them, then the
 * vanishing point. Lengths are in picture widths.
 */
public final class Fit {
    /** The feet are at least this far below the horizon. */
    private static final double LEAST = 0.3;
    private static final double NARROWEST = 0.06;

    private double horizon;
    private final double center;
    private double feetRow;
    private double laneAtFeet;

    private Fit(RoadGeometry g) {
        horizon = g.horizon;
        center = g.center;
        feetRow = g.horizon + g.feet;
        laneAtFeet = g.lane * g.feet;
    }

    public static Fit of(RoadGeometry g) { return new Fit(g); }

    private double feet() { return feetRow - horizon; }

    public double horizon() { return horizon; }

    public double feetRow() { return feetRow; }

    public RoadGeometry geometry() {
        RoadGeometry g = new RoadGeometry();
        g.horizon = horizon;
        g.center = center;
        g.feet = feet();
        g.lane = laneAtFeet / g.feet;
        return g;
    }

    /** Turns the lanes about their place at the feet. */
    public void moveHorizon(double by) { horizon = Math.min(horizon + by, feetRow - LEAST); }

    /** Slides the line of the feet along the lanes. */
    public void moveFeet(double by) {
        double slope = laneAtFeet / feet();
        feetRow = Math.max(feetRow + by, horizon + LEAST);
        laneAtFeet = slope * feet();
    }

    public void widen(double by) { laneAtFeet = Math.max(laneAtFeet + by, NARROWEST * feet()); }

    /** Sets a horizon that was measured; the lane width then follows from the usual camera. */
    public void setHorizon(double h) {
        horizon = Math.min(h, feetRow - LEAST);
        laneAtFeet = new RoadGeometry().lane * feet();
    }

    /** Column at some row of a point so many lanes from the middle; lane borders lie at -1.5, -0.5, 0.5, 1.5. */
    public double border(double lanes, double row) { return center + lanes * laneAtFeet * (row - horizon) / feet(); }
}
