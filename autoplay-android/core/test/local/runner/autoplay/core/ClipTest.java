package local.runner.autoplay.core;

import static org.junit.Assert.*;

import java.io.IOException;
import java.util.List;
import org.junit.Test;

/** What the autopilot makes of the real clip. */
public class ClipTest {
    static RoadGeometry road() {
        RoadGeometry g = new RoadGeometry();
        g.horizon = Clip.HORIZON;
        g.center = .513;
        return g;
    }

    /** A blue pillar on a red foot comes down the left lane and passes the runner about 0.6 s into the clip. */
    @Test public void doesNotCallTheLaneWithThePillarFree() throws IOException {
        Vision v = new Vision(road());
        for (Frame f : Clip.frames(1, 14)) {
            v.onFrame(f, 0);
            double t = f.tNanos / 1e9;
            if (t < .3) continue;
            assertTrue(String.format("%.2f s: %s", t, v.ahead(-1)), v.beside(-1) || v.unseen(-1, 0, .7) || !v.ahead(-1).isEmpty());
        }
    }

    /** There is a flash where bananas are picked up and a strip with arrows on the floor, but nothing to slide under. */
    @Test public void doesNotSlideForFlashesOrArrowsOnTheFloor() throws IOException {
        Autopilot p = new Autopilot(road(), new Settings());
        for (Frame f : Clip.frames(1, 37)) {
            Action a = p.onFrame(f);
            assertNotEquals(String.format("%.2f s: %s", f.tNanos / 1e9, p.trace()), Action.SLIDE, a);
        }
    }
}
