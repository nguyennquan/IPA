package local.runner.autoplay.core;

import static org.junit.Assert.*;

import org.junit.Test;

public class RoadGeometryTest {
    static RoadGeometry road(double horizon, double feet, double lane, double center) {
        RoadGeometry g = new RoadGeometry();
        g.horizon = horizon;
        g.feet = feet;
        g.lane = lane;
        g.center = center;
        return g;
    }

    /** What was measured with one fit can be used with another one only if they hardly differ. */
    @Test public void tellsANewFitFromASmallCorrection() {
        RoadGeometry g = road(.434, 1.408, .354, .5);
        assertTrue(g.alike(g.copy()));
        assertTrue(g.alike(road(.438, 1.40, .356, .503)));
        assertFalse("before the first fit", g.alike(road(.40, 1.0, .342, .5)));
        assertFalse("feet", g.alike(road(.434, 1.30, .354, .5)));
        assertFalse("horizon", g.alike(road(.48, 1.408, .354, .5)));
        assertFalse("lane", g.alike(road(.434, 1.408, .32, .5)));
    }
}
