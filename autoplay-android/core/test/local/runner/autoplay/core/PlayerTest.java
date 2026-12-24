package local.runner.autoplay.core;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import local.runner.autoplay.sim.*;
import org.junit.Test;

public class PlayerTest {
    static final int W = 240, H = 520;
    final Camera cam = Camera.likeClip(W, H, 30);
    final Renderer paint = new Renderer(cam);
    final World world = World.game(3);
    final Player player = new Player(new Autopilot(GroundMotionTest.truth(cam), new Settings()));
    final List<Action> swipes = new ArrayList<Action>();
    double t;

    /** Runs towards a block in the middle lane and into it. */
    void run(double seconds) {
        world.runnerZ = 3;
        world.boxes.clear();
        world.add(Box.Kind.TALL, -.43, .43, 0, 1.6, 21, 22, 0xe03020, .3);
        for (double end = t + seconds; t < end; t += 1 / 30.0) {
            player.picture(paint.render(world, (long) (t * 1e9)), new Player.Hands() {
                @Override public boolean swipe(Action a) { return swipes.add(a); }
            });
            world.runnerZ += 9 / 30.0;
        }
    }

    @Test public void playsTheGameWhenSwitchedOn() {
        player.front(Player.GAME, null);
        player.setOn(true);
        run(1.9);
        assertEquals(swipes.toString(), 1, swipes.size());
        assertTrue(swipes.toString(), swipes.get(0) == Action.LEFT || swipes.get(0) == Action.RIGHT);
    }

    @Test public void keepsItsHandsOffWhenSwitchedOff() {
        player.front(Player.GAME, null);
        assertFalse(player.isOn());
        run(1.9);
        assertTrue(swipes.isEmpty());
        assertTrue(player.trace(), player.trace().contains("run=1"));
    }

    @Test public void keepsItsHandsOffOtherApps() {
        player.setOn(true);
        run(1.9);
        for (String app : new String[] {"com.android.chrome", "com.gameloft.android.ANMP.GloftDMHM", "local.runner.autoplay", null}) {
            player.front(Player.GAME, null);
            player.front(app, "local.runner.autoplay".equals(app) ? app + ".MainActivity" : null);
            assertFalse(player.gameInFront());
            run(1.9);
        }
        assertTrue(swipes.isEmpty());
        assertEquals("", player.trace());
    }

    /** Volume, notifications and the keyboard show windows of their own while the game goes on. */
    @Test public void systemWindowsDoNotCountAsLeavingTheGame() {
        player.front(Player.GAME, null);
        player.front("com.android.systemui", null);
        player.front("android", null);
        assertTrue(player.gameInFront());
    }

    /** The autopilot's own button lies over the game, but its screens really cover it. */
    @Test public void ownButtonDoesNotCountAsLeavingTheGame() {
        player.front(Player.GAME, "com.gameloft.Main");
        player.front("local.runner.autoplay", "android.widget.TextView");
        assertTrue(player.gameInFront());
        player.front("local.runner.autoplay", null);
        assertTrue(player.gameInFront());
        player.front("local.runner.autoplay", "local.runner.autoplay.MainActivity");
        assertFalse(player.gameInFront());
    }

    @Test public void knowsWhenItsOwnScreensAreInFront() {
        assertFalse(player.home());
        assertTrue(player.front("local.runner.autoplay", "local.runner.autoplay.MainActivity"));
        assertTrue(player.home());
        assertFalse("its button is no window of note", player.front("local.runner.autoplay", "android.widget.TextView"));
        assertTrue(player.home());
        assertTrue(player.front(Player.GAME, null));
        assertFalse(player.home());
        assertFalse(player.front("local.runner.autoplay", "android.widget.TextView"));
        assertFalse(player.home());
    }

    @Test public void comingBackToTheGameGoesOn() {
        player.setOn(true);
        player.front(Player.GAME, null);
        player.front("com.android.chrome", null);
        run(1.9);
        assertTrue(swipes.isEmpty());
        player.front(Player.GAME, null);
        t += 2;
        run(1.9);
        assertEquals(swipes.toString(), 1, swipes.size());
    }

    /** Until the lanes are fitted the autopilot may see no road at all, and the fit needs pictures. */
    @Test public void beforeTheFitEveryPictureOfTheGameIsWorthKeeping() {
        assertFalse(player.worthKeeping(false));
        player.front(Player.GAME, null);
        player.picture(new Frame(W, H), null);
        assertTrue(player.worthKeeping(false));
        assertFalse("nothing runs", player.worthKeeping(true));
        run(1.5);
        assertTrue(player.worthKeeping(true));
        player.front("com.android.chrome", null);
        player.picture(new Frame(W, H), null);
        assertFalse(player.worthKeeping(false));
        assertFalse(player.worthKeeping(true));
    }

    /** A move made by hand counts, so the user may switch the autopilot on in the middle of a run. */
    @Test public void watchesLaneChangesMadeByHand() {
        player.front(Player.GAME, null);
        world.runnerZ = 3;
        for (int i = 0; i < 60; i++, t += 1 / 30.0) {
            if (i > 40) world.cameraX = world.runnerX = Math.min(1, world.runnerX + .17);
            player.picture(paint.render(world, (long) (t * 1e9)), null);
            world.runnerZ += 9 / 30.0;
        }
        assertTrue(player.trace(), player.trace().contains("lane=1"));
    }
}
