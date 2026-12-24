package local.runner.autoplay.core;

import static org.junit.Assert.*;

import org.junit.Test;

public class FitTest {
    static RoadGeometry phone() {
        RoadGeometry g = new RoadGeometry();
        g.horizon = .4;
        g.feet = .9;
        g.lane = .33;
        g.center = .49;
        return g;
    }

    @Test public void keepsAGeometryAsItIs() {
        RoadGeometry g = Fit.of(phone()).geometry();
        assertEquals(.4, g.horizon, 1e-9);
        assertEquals(.9, g.feet, 1e-9);
        assertEquals(.33, g.lane, 1e-9);
        assertEquals(.49, g.center, 1e-9);
    }

    /** What the user has already put right must not move again. */
    @Test public void movingTheHorizonLeavesTheRoadAtTheFeetAlone() {
        Fit f = Fit.of(phone());
        double row = f.feetRow(), left = f.border(-.5, row), right = f.border(1.5, row);
        f.moveHorizon(-.2);
        assertEquals(.2, f.geometry().horizon, 1e-9);
        assertEquals(row, f.geometry().horizon + f.geometry().feet, 1e-9);
        assertEquals(left, f.border(-.5, row), 1e-9);
        assertEquals(right, f.border(1.5, row), 1e-9);
    }

    @Test public void bordersMeetInTheVanishingPoint() {
        Fit f = Fit.of(phone());
        assertEquals(.49, f.border(-1.5, .4), 1e-9);
        assertEquals(.49, f.border(1.5, .4), 1e-9);
        assertEquals(.33 * .9, f.border(.5, 1.3) - f.border(-.5, 1.3), 1e-9);
    }

    @Test public void movingTheFeetKeepsTheSlopeOfTheLanes() {
        Fit f = Fit.of(phone());
        double x = f.border(.5, 1);
        f.moveFeet(.15);
        assertEquals(1.05, f.geometry().feet, 1e-9);
        assertEquals(x, f.border(.5, 1), 1e-9);
    }

    @Test public void wideningChangesOnlyTheLanes() {
        Fit f = Fit.of(phone());
        f.widen(.03);
        assertEquals(.4, f.geometry().horizon, 1e-9);
        assertEquals(.9, f.geometry().feet, 1e-9);
        assertEquals(.33 * .9 + .03, f.border(.5, 1.3) - f.border(-.5, 1.3), 1e-9);
    }

    @Test public void aMeasuredHorizonBringsTheUsualLaneWidth() {
        Fit f = Fit.of(phone());
        f.setHorizon(.1);
        assertEquals(.1, f.geometry().horizon, 1e-9);
        assertEquals(1.3, f.feetRow(), 1e-9);
        assertEquals(new RoadGeometry().lane, f.geometry().lane, 1e-9);
    }

    @Test public void theFeetStayBelowTheHorizon() {
        Fit f = Fit.of(phone());
        f.moveFeet(-5);
        assertTrue(f.geometry().feet > .299);
        f.moveHorizon(9);
        assertTrue(f.geometry().feet > .299);
        f.widen(-9);
        assertTrue(f.geometry().lane > .05);
    }
}
