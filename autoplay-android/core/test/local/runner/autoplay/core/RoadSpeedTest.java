package local.runner.autoplay.core;

import static org.junit.Assert.*;

import org.junit.Test;

public class RoadSpeedTest {
    @Test public void startsWithTheGivenGuess() { assertEquals(130, new RoadSpeed(130).rate(), 1); }

    @Test public void learnsFromThingsThatStandOnTheFloor() {
        for (double real : new double[] {80, 130, 200}) {
            RoadSpeed s = new RoadSpeed(130);
            for (int i = 0; i < 4; i++) s.observe(real * (1 + .02 * (i % 3 - 1)), 2.1);
            assertEquals(real, s.rate(), real * .05);
        }
    }

    @Test public void isNotFooledByHangingBars() {
        RoadSpeed s = new RoadSpeed(130);
        for (int i = 0; i < 12; i++) s.observe(i % 3 == 0 ? 120 : 120 * 1.65, i % 3 == 0 ? 1.25 : 1.1);
        assertEquals(120, s.rate(), 8);
    }

    @Test public void followsARunThatGetsFaster() {
        RoadSpeed s = new RoadSpeed(110);
        double v = 110;
        for (int i = 0; i < 40; i++, v *= 1.015) s.observe(i % 4 == 0 ? v * 1.6 : v, i % 4 == 0 ? 1.1 : i % 2 == 0 ? 2 : 1.25);
        assertEquals(v, s.rate(), v * .08);
    }
}
