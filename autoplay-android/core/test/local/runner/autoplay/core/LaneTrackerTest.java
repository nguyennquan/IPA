package local.runner.autoplay.core;

import static org.junit.Assert.*;

import java.util.Random;
import org.junit.Test;

public class LaneTrackerTest {
    static final double DT = 1 / 30.0;
    final Settings set = new Settings();
    final LaneTracker track = new LaneTracker(set);
    double t = 5;

    void still(double seconds) { for (double end = t + seconds; t < end; t += DT) track.onFrame(t, 0); }

    /** The camera moves by so many lanes within 0.2 s. */
    void slide(double lanes) { for (int i = 0; i < 6; i++, t += DT) track.onFrame(t, lanes / 6); }

    /** Swipes; the camera answers after a while. */
    void swipe(int side, double after, double lanes) {
        track.onFrame(t, 0);
        track.swiped(t, side);
        t += DT;
        still(after - DT);
        slide(lanes);
        still(.3);
    }

    /** Swipes and nothing happens. */
    void lose(int side) {
        track.onFrame(t, 0);
        track.swiped(t, side);
        t += DT;
        still(.6);
    }

    void at(int lane, double camera) {
        assertEquals(lane, track.lane());
        assertEquals(camera, track.camera(), .02);
        assertFalse(track.waiting());
    }

    @Test public void startsInTheMiddle() {
        still(.5);
        at(0, 0);
    }

    @Test public void aSwipeThatMovedThePictureCounts() {
        swipe(-1, .12, -1);
        at(-1, -1);
        swipe(1, .12, 1.1);
        at(0, 0);
        swipe(1, .15, .9);
        at(1, 1);
    }

    @Test public void theNewLaneIsKnownBeforeTheCameraHasSettled() {
        track.swiped(t, -1);
        t += DT;
        still(.1);
        assertTrue(track.waiting());
        for (int i = 0; i < 4; i++, t += DT) track.onFrame(t, -1 / 6.0);
        assertEquals(-1, track.lane());
        assertFalse(track.waiting());
        assertTrue(track.camera() < -.3 && track.camera() > -1);
    }

    @Test public void aSwipeWithoutMotionWasLost() {
        swipe(-1, .12, -1);
        lose(1);
        at(-1, -1);
    }

    @Test public void aCameraThatNeverMovesStandsStill() {
        lose(-1);
        at(0, 0);
        lose(-1);
        at(-1, 0);
        lose(1);
        at(0, 0);
        lose(1);
        at(1, 0);
    }

    @Test public void motionWithoutASwipeCountsToo() {
        still(.3);
        slide(1);
        still(.3);
        at(1, 1);
        slide(-1);
        still(.3);
        at(0, 0);
    }

    @Test public void jitterIsIgnored() {
        Random r = new Random(4);
        for (int i = 0; i < 900; i++, t += DT) {
            track.onFrame(t, r.nextInt(5) == 0 ? .1 * r.nextGaussian() : 0);
            assertEquals("picture " + i, 0, track.lane());
        }
        still(.3);
        at(0, 0);
    }

    @Test public void learnsHowFarTheCameraFollows() {
        swipe(-1, .12, -.55);
        assertEquals("one measurement is not enough", .78, track.follow(), .02);
        swipe(1, .12, .45);
        at(0, 0);
        swipe(1, .12, .5);
        at(1, .5);
    }

    /** Part of a move can be missed. That must not turn the next one into a move of two lanes. */
    @Test public void oneBadMeasurementDoesNoHarm() {
        swipe(-1, .12, -.47);
        assertEquals(-1, track.lane());
        assertTrue("camera " + track.camera(), track.camera() < -.65);
        swipe(1, .12, 1.05);
        at(0, 0);
        swipe(1, .12, .95);
        at(1, 1);
        assertEquals(1, track.follow(), .01);
    }

    /** Adding up the steps from picture to picture misses some; comparing the picture before and after does not. */
    @Test public void theWayMeasuredAtRestCountsMore() {
        swipe(-1, .12, -.65);
        track.settled(-1.01);
        assertEquals(1, track.follow(), .01);
        swipe(1, .12, .62);
        swipe(1, .12, .66);
        track.settled(1);
        swipe(-1, .12, -.6);
        assertEquals(1, track.follow(), .01);
        at(0, 0);
    }

    @Test public void aHalfwayCameraIsKnownAfterOneLaneChange() {
        swipe(-1, .12, -.7);
        track.settled(-.6);
        assertEquals(.65, track.follow(), .06);
        swipe(1, .12, .5);
        track.settled(.6);
        assertEquals(.6, track.follow(), .03);
    }

    /** One wrong measurement at rest is outvoted. */
    @Test public void aWrongWayAtRestDoesLittleHarm() {
        swipe(-1, .12, -.95);
        track.settled(-.35);
        assertTrue("follow " + track.follow(), track.follow() > .9);
    }

    @Test public void theCameraDriftingWithoutALaneChangeTeachesNothing() {
        still(.5);
        track.settled(.3);
        assertEquals(1, track.follow(), .01);
        swipe(1, .12, 1);
        track.settled(1);
        track.settled(.4);
        assertEquals(1, track.follow(), .01);
    }

    /** Steps from picture to picture are sometimes measured too long. */
    @Test public void oneSwipeIsOneLane() {
        swipe(-1, .12, -1);
        swipe(1, .12, 1.5);
        at(0, 0);
    }

    /** No camera goes that far for one lane: something pushed the runner on its way. */
    @Test public void aPushOnTheWayMakesItTwoLanes() {
        swipe(-1, .12, -1);
        swipe(1, .12, 1.95);
        at(1, 1);
    }

    @Test public void aPushIsNoticedWithAHalfwayCameraToo() {
        for (int i = 0; i < 2; i++) {
            swipe(i == 0 ? -1 : 1, .12, i == 0 ? -.6 : .6);
            track.settled(i == 0 ? -.6 : .6);
        }
        swipe(-1, .12, -.6);
        swipe(1, .12, 1.2);
        at(1, .6);
    }

    @Test public void neverLeavesTheRoad() {
        swipe(1, .12, 1);
        slide(1);
        still(.3);
        at(1, 1);
    }

    /** The start of a run shows the runner from all sides; that is no lane change. */
    @Test public void aLongCameraRideIsNoLaneChange() {
        for (int i = 0; i < 45; i++, t += DT) track.onFrame(t, .04);
        still(.3);
        at(0, 0);
    }

    @Test public void twoLostSwipesInARowMeanTheEdgeOfTheRoad() {
        swipe(1, .12, 1);
        swipe(-1, .12, -1);
        // the runner is really on the left already
        lose(-1);
        at(0, 0);
        lose(-1);
        at(-1, -1);
    }

    @Test public void lostSwipesFarApartAreJustLost() {
        swipe(1, .12, 1);
        swipe(-1, .12, -1);
        lose(-1);
        still(6);
        lose(-1);
        at(0, 0);
    }

    @Test public void learnsTheLatency() {
        for (int i = 0; i < 4; i++) swipe(i % 2 == 0 ? 1 : -1, .30, i % 2 == 0 ? 1 : -1);
        assertEquals(.30, track.latency(), .05);
        assertEquals(0, track.lane());
    }

    /** Until a swipe has shown clearly, no second lane change can be made. */
    @Test public void learnsWhenASwipeIsConfirmed() {
        assertEquals(set.confirm, track.confirm(), .001);
        // the camera moves a sixth of a lane per picture, so it is clear after three
        for (int i = 0; i < 4; i++) swipe(i % 2 == 0 ? 1 : -1, .30, i % 2 == 0 ? 1 : -1);
        assertEquals(.30 + 3 * DT, track.confirm(), .04);
    }

    @Test public void clearGoesBackToTheMiddleButKeepsWhatWasLearned() {
        swipe(1, .12, .5);
        track.clear();
        still(.2);
        at(0, 0);
        swipe(-1, .12, -.5);
        at(-1, -.5);
    }

    /** Swipes; when the camera is two thirds of the way over, a second swipe follows. */
    void swipeOnTheMove(int first, int second) {
        track.swiped(t, first);
        t += DT;
        still(.1);
        for (int i = 0; i < 4; i++, t += DT) track.onFrame(t, first / 6.0);
        int lane = track.lane();
        double camera = track.camera();
        assertFalse(track.waiting());
        track.swiped(t, second);
        for (int i = 0; i < 2; i++, t += DT) {
            assertTrue("the second one has not shown yet", track.waiting());
            assertEquals(lane, track.lane());
            assertEquals(camera + i * first / 6.0, track.camera(), .02);
            track.onFrame(t, first / 6.0);
        }
        still(.05);
        assertTrue(track.waiting());
        assertEquals(lane, track.lane());
        assertEquals(lane, track.camera(), .02);
    }

    @Test public void crossesTwoLanesWithTwoSwipes() {
        for (int side = -1; side <= 1; side += 2) {
            swipe(-side, .12, -side);
            swipeOnTheMove(side, side);
            slide(side);
            still(.3);
            at(side, side);
            swipe(-side, .12, -side);
            assertEquals("follow", 1, track.follow(), .01);
        }
    }

    @Test public void turnsBackOnTheWay() {
        for (int side = -1; side <= 1; side += 2) {
            swipeOnTheMove(side, -side);
            slide(-side);
            still(.3);
            at(0, 0);
        }
    }

    @Test public void aSecondSwipeOnTheMoveCanBeLostToo() {
        swipe(-1, .12, -1);
        swipeOnTheMove(1, 1);
        still(.6);
        at(0, 0);
    }
}
