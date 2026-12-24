package local.runner.autoplay.core;

import static org.junit.Assert.*;

import java.util.Random;
import local.runner.autoplay.sim.*;
import org.junit.Test;

public class GroundMotionTest {
    static final int W = 240, H = 520;

    static RoadGeometry truth(Camera c) {
        RoadGeometry g = new RoadGeometry();
        g.horizon = c.horizon();
        g.feet = c.feet();
        return g;
    }

    /** Raster rows per lane width of travel. */
    static double rowsPerUnit(Camera c) {
        return Math.pow(Math.cos(c.pitch), 2) / (c.f / W * c.height) / RoadRaster.DS;
    }

    static World track(int seed) {
        World w = new World(seed);
        w.add(Box.Kind.WALL, -2.4, -1.9, 0, 2.2, 0, 200, 0x6fa8d8, .5);
        w.add(Box.Kind.WALL, 1.9, 2.4, 0, 1.5, 0, 200, 0x8a6a50, .5);
        Random r = new Random(seed);
        for (int i = 0; i < 12; i++) {
            int l = r.nextInt(3) - 1;
            w.add(Box.Kind.TALL, l - .4, l + .4, 0, 1.6, 6 + i * 5, 7 + i * 5, r.nextInt(0xffffff), .4);
        }
        return w;
    }

    @Test public void measuresForwardSpeed() {
        for (int seed = 1; seed <= 8; seed++) {
            Camera c = Camera.likeClip(W, H, seed % 2 == 0 ? 25 : 34);
            World w = track(seed);
            double speed = 5 + seed * 1.3, dz = speed * 0.0333;
            Renderer r = new Renderer(c);
            RoadGeometry g = truth(c);
            RoadRaster a = new RoadRaster(), b = new RoadRaster();
            w.runnerZ = 3; a.fill(r.render(w, 0), g);
            w.runnerZ += dz; b.fill(r.render(w, 33300000), g);
            GroundMotion m = new GroundMotion();
            assertTrue("seed " + seed + " score " + m.score, m.measure(a, b));
            assertEquals("seed " + seed, dz * rowsPerUnit(c), m.shift, 0.06 * dz * rowsPerUnit(c) + 0.1);
        }
    }

    @Test public void standingStillGivesNoShift() {
        Camera c = Camera.likeClip(W, H, 30);
        World w = track(4);
        Renderer r = new Renderer(c);
        RoadRaster a = new RoadRaster(), b = new RoadRaster();
        a.fill(r.render(w, 0), truth(c)); b.fill(r.render(w, 1), truth(c));
        GroundMotion m = new GroundMotion();
        assertTrue(m.measure(a, b));
        assertEquals(0, m.shift, 0.15);
    }

    @Test public void unrelatedPicturesAreRejected() {
        Camera c = Camera.likeClip(W, H, 30);
        RoadRaster a = new RoadRaster(), b = new RoadRaster();
        World u = track(5), v = track(6);
        u.laneLines = v.laneLines = false;
        a.fill(new Renderer(c).render(u, 0), truth(c)); b.fill(new Renderer(c).render(v, 1), truth(c));
        assertFalse(new GroundMotion().measure(a, b));
    }

    @Test public void seesTheCameraMoveSideways() {
        Camera c = Camera.likeClip(W, H, 30);
        World w = track(7);
        Renderer r = new Renderer(c);
        RoadRaster a = new RoadRaster(), b = new RoadRaster();
        w.runnerZ = 3; a.fill(r.render(w, 0), truth(c));
        w.runnerZ += 0.3; w.cameraX = 0.12; b.fill(r.render(w, 1), truth(c));
        GroundMotion m = new GroundMotion();
        assertTrue(m.measure(a, b));
        assertEquals(-0.12 * 0.342 / RoadRaster.DX, m.side, 0.6);
    }
}
