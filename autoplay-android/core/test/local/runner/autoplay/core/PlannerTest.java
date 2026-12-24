package local.runner.autoplay.core;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import local.runner.autoplay.core.Obstacle.Kind;
import org.junit.Before;
import org.junit.Test;

public class PlannerTest {
    static final double NOW = 10;
    final List<List<Obstacle>> road = new ArrayList<List<Obstacle>>();
    final boolean[] beside = new boolean[3];
    final boolean[] unseen = new boolean[3];
    final Settings set = new Settings();
    /** Seconds from NOW until another lane change is possible. */
    double hold;

    @Before public void clear() {
        road.clear();
        for (int l = 0; l < 3; l++) road.add(new ArrayList<Obstacle>());
        java.util.Arrays.fill(beside, false);
        java.util.Arrays.fill(unseen, false);
    }

    void put(int lane, Kind k, double left) { road.get(lane + 1).add(new Obstacle(k, NOW + left, 10)); }

    Action at(double later, int lane) {
        Planner p = new Planner(set);
        p.ahead = road;
        p.beside = beside;
        p.unseen = unseen;
        return p.decide(NOW + later, lane, NOW + hold);
    }

    /** First action when nothing else changes, and when it comes. */
    String first(int lane) {
        for (double t = 0; t < 2; t += 1 / 30.0) if (at(t, lane) != Action.NONE) return at(t, lane) + String.format("@%.2f", t);
        return "none";
    }

    static double when(String s) { return Double.parseDouble(s.substring(s.indexOf('@') + 1).replace(',', '.')); }

    @Test public void leavesAnEmptyRoadAlone() { assertEquals("none", first(0)); }

    @Test public void leavesObstaclesInOtherLanesAlone() {
        put(-1, Kind.TALL, .8);
        put(1, Kind.LOW, .5);
        assertEquals("none", first(0));
    }

    @Test public void stepsAsideInGoodTime() {
        put(0, Kind.TALL, 1.2);
        put(1, Kind.TALL, 1.2);
        String s = first(0);
        assertTrue(s, s.startsWith("LEFT"));
        assertTrue(s, 1.2 - when(s) > set.latency + set.change + .1);
        assertTrue(s, 1.2 - when(s) < 1.0);
    }

    @Test public void takesTheLaneThatStaysFree() {
        put(0, Kind.TALL, .7);
        put(-1, Kind.TALL, 1.15);
        assertEquals(Action.RIGHT, at(0, 0));
    }

    @Test public void doesNotStepIntoSomethingBesideIt() {
        put(0, Kind.TALL, .6);
        beside[0] = true;
        put(1, Kind.TALL, 1.6);
        assertEquals(Action.RIGHT, at(0, 0));
    }

    @Test public void jumpsOverALowBarrierAcrossAllLanes() {
        for (int l = -1; l <= 1; l++) put(l, Kind.LOW, 1);
        String s = first(0);
        assertTrue(s, s.startsWith("JUMP"));
        assertEquals(s, set.latency + set.jumpLead, 1 - when(s), .06);
    }

    @Test public void slidesUnderABarAcrossAllLanes() {
        for (int l = -1; l <= 1; l++) put(l, Kind.BAR, 1);
        String s = first(1);
        assertTrue(s, s.startsWith("SLIDE"));
        assertEquals(s, set.latency + set.slideLead, 1 - when(s), .06);
    }

    @Test public void crossesTwoLanesWhenOnlyTheFarOneIsFree() {
        put(-1, Kind.TALL, 1);
        put(0, Kind.TALL, 1);
        assertTrue(first(-1), first(-1).startsWith("RIGHT"));
        assertTrue(first(-1), 1 - when(first(-1)) > set.latency + 2 * set.change);
    }

    @Test public void stepsAsideAndThenSlides() {
        // every lane is closed, but the left one only by a bar
        put(0, Kind.TALL, .9);
        put(1, Kind.TALL, .9);
        put(-1, Kind.BAR, .9);
        String s = first(0);
        assertTrue(s, s.startsWith("LEFT"));
        assertTrue(s, .9 - when(s) > set.latency + set.change + set.slideLead - .06);
    }

    @Test public void neverLeavesTheRoad() {
        put(-1, Kind.TALL, .8);
        for (double t = 0; t < .8; t += .03) assertNotEquals(Action.LEFT, at(t, -1));
        put(1, Kind.TALL, .8);
        for (double t = 0; t < .8; t += .03) assertNotEquals(Action.RIGHT, at(t, 1));
    }

    @Test public void triesAJumpWhenThereIsNoWayOut() {
        for (int l = -1; l <= 1; l++) put(l, Kind.TALL, .8);
        assertTrue(first(0), first(0).startsWith("JUMP"));
    }

    /** The second swipe has to wait until the first one shows on screen, and that takes the longer the slower the phone is. */
    @Test public void leavesTimeBetweenTwoLaneChanges() {
        set.latency = .3;
        set.confirm = .45;
        put(1, Kind.TALL, 1.5);
        put(0, Kind.TALL, 1.5);
        put(-1, Kind.LOW, 1.5);
        String s = first(1);
        assertTrue(s, s.startsWith("LEFT"));
        assertTrue(s, 1.5 - when(s) >= set.confirm + set.latency + set.change + set.jumpLead - .16);
    }

    /** What has to follow a lane change cannot wait until the screen shows it. */
    @Test public void jumpsWhileTheLaneChangeIsNotConfirmed() {
        hold = .2;
        put(-1, Kind.LOW, set.latency + set.jumpLead);
        assertEquals(Action.JUMP, at(0, -1));
        clear();
        put(-1, Kind.BAR, set.latency + set.slideLead);
        assertEquals(Action.SLIDE, at(0, -1));
    }

    @Test public void makesNoSecondLaneChangeBeforeTheFirstIsConfirmed() {
        put(0, Kind.TALL, .6);
        hold = .25;
        for (double t = 0; t < .24; t += .03) assertEquals("after " + t, Action.NONE, at(t, 0));
        assertNotEquals(Action.NONE, at(.26, 0));
    }

    /** Whatever blocks the lanes beside may be gone in a moment. Jumping at a tall thing is the last thing to do. */
    @Test public void keepsTheWayOutOpenAsLongAsPossible() {
        put(0, Kind.TALL, .8);
        beside[0] = beside[2] = true;
        String s = first(0);
        assertTrue(s, s.startsWith("JUMP"));
        double left = .8 - when(s) - set.latency;
        assertTrue(s + " leaves " + left, left < .5 * set.change + .1 && left > .06);
    }

    @Test public void prefersAJumpToALaneItHasNotSeen() {
        put(0, Kind.LOW, .9);
        unseen[0] = unseen[2] = true;
        assertTrue(first(0), first(0).startsWith("JUMP"));
    }

    @Test public void prefersALaneItHasNotSeenToACrash() {
        put(0, Kind.TALL, .6);
        put(1, Kind.TALL, .6);
        unseen[0] = true;
        assertTrue(first(0), first(0).startsWith("LEFT"));
    }

    @Test public void runsOverAPatchOnTheFloor() {
        for (int l = -1; l <= 1; l++) put(l, Kind.FLAT, .6);
        assertEquals("none", first(0));
        clear();
        put(0, Kind.FLAT, .6);
        put(-1, Kind.TALL, .5);
        put(1, Kind.TALL, .7);
        assertEquals("none", first(0));
    }

    /** It might be more than a patch after all. */
    @Test public void avoidsAPatchWhenThatCostsNothing() {
        put(0, Kind.FLAT, .9);
        assertTrue(first(0), first(0).startsWith("LEFT") || first(0).startsWith("RIGHT"));
    }
}
