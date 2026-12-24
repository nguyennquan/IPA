package local.runner.autoplay.core;

import static org.junit.Assert.*;

import java.util.List;
import org.junit.Test;

public class ArrivalMapTest {
    static final double DT = 1 / 30.0;

    /** Something odd covering rows from its near edge up to {@code thick} times as far. */
    static void paint(float[] odd, double near, double thick) {
        double far = LaneStrips.ZERO + (near - LaneStrips.ZERO) * thick;
        for (int i = 0; i < odd.length; i++) if (i >= near && i < far) odd[i] = 1;
    }

    static double row(double feet, double speed, double left) { return feet + speed * left; }

    @Test public void tellsWhenAnEdgeWillArriveAndHowFastItMoves() {
        for (double speed = 90; speed < 330; speed *= 1.35) {
            ArrivalMap m = new ArrivalMap();
            double feet = m.feet, due = 2.0, now = 0;
            for (int k = 0; now < due - 0.35; k++) {
                now = k * DT + (k % 3) * .004;
                float[] odd = new float[LaneStrips.ROWS];
                paint(odd, row(feet, speed, due - now), 2);
                m.add(now, 1, odd);
            }
            List<Arrival> a = m.arrivals(1, now);
            assertEquals("speed " + speed + " " + a, 1, a.size());
            assertEquals("speed " + speed, due, a.get(0).time, .03);
            assertEquals(1, a.get(0).speed / speed, .1);
        }
    }

    @Test public void seesTwoThingsOneBehindTheOther() {
        ArrivalMap m = new ArrivalMap();
        double now = 0;
        for (int k = 0; k < 24; k++) {
            now = k * DT;
            float[] odd = new float[LaneStrips.ROWS];
            paint(odd, row(m.feet, 130, 1.2 - now), 1.15);
            paint(odd, row(m.feet, 130, 1.65 - now), 1.15);
            m.add(now, 0, odd);
        }
        List<Arrival> a = m.arrivals(0, now);
        assertEquals(a.toString(), 2, a.size());
        assertEquals(1.2, a.get(0).time, .03);
        assertEquals(1.65, a.get(1).time, .03);
    }

    /** Any speed fits two sightings, so they do not tell when something arrives. */
    @Test public void twoSightingsAreNotEnough() {
        ArrivalMap m = new ArrivalMap();
        for (int k = 0; k < 6; k++) {
            double now = k / 12.0;
            float[] odd = new float[LaneStrips.ROWS];
            if (k > 2) paint(odd, row(m.feet, 130, .6 - (k - 3) / 12.0), 1.2);
            m.add(now, 1, odd);
            assertEquals("picture " + k, k < 5 ? 0 : 1, m.arrivals(1, now).size());
        }
    }

    @Test public void ignoresWhatStandsStillOnScreen() {
        ArrivalMap m = new ArrivalMap();
        for (int k = 0; k < 40; k++) {
            float[] odd = new float[LaneStrips.ROWS];
            paint(odd, 80, 1.5);
            m.add(k * DT, 0, odd);
            assertEquals(0, m.arrivals(0, k * DT).size());
        }
    }

    @Test public void ignoresFlicker() {
        ArrivalMap m = new ArrivalMap();
        java.util.Random r = new java.util.Random(4);
        int wrong = 0;
        for (int k = 0; k < 200; k++) {
            float[] odd = new float[LaneStrips.ROWS];
            if (k % 2 == 0) paint(odd, 20 + r.nextInt(150), 1.2);
            m.add(k * DT, 0, odd);
            wrong += m.arrivals(0, k * DT).size();
        }
        assertTrue("false arrivals: " + wrong, wrong <= 6);
    }

    @Test public void measuresHowMuchRoadIsHidden() {
        for (double thick : new double[] {1.25, 2.1}) {
            ArrivalMap m = new ArrivalMap();
            double now = 0;
            for (int k = 0; k < 20; k++) {
                now = k * DT;
                float[] odd = new float[LaneStrips.ROWS];
                paint(odd, row(m.feet, 130, 1.0 - now), thick);
                m.add(now, 2, odd);
            }
            assertEquals(thick, m.arrivals(2, now).get(0).thick, .15);
        }
    }

    /** While the runner jumps, only the near part of the lanes beside it is in sight. */
    @Test public void whatCannotBeSeenIsNotGone() {
        for (double thick : new double[] {1.25, 2.1}) {
            ArrivalMap m = new ArrivalMap();
            double now = 0;
            for (int k = 0; k < 42; k++) {
                now = k * DT;
                boolean high = k >= 12 && k < 31;
                int to = high ? 38 : LaneStrips.ROWS;
                float[] odd = new float[LaneStrips.ROWS];
                paint(odd, row(m.feet, 130, 1.45 - now), thick);
                for (int i = to; i < odd.length; i++) odd[i] = 0;
                m.add(now, 2, odd, 4, to, 1, null);
                if (k < 8) continue;
                List<Arrival> a = m.arrivals(2, now);
                String s = String.format("thick %.2f, picture %d: ", thick, k) + a;
                assertEquals(s, 1, a.size());
                assertEquals(s, 1.45, a.get(0).time, .05);
                // the far end of the tall one comes into view when it is near
                if (thick < 1.6 || k > 32) assertEquals(s, thick, a.get(0).thick, .15);
            }
        }
    }
}
