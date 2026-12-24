package local.runner.autoplay;

import android.content.Context;
import local.runner.autoplay.core.Album;
import local.runner.autoplay.core.Autopilot;
import local.runner.autoplay.core.Player;
import local.runner.autoplay.core.RoadGeometry;
import local.runner.autoplay.core.Tape;

/** The parts that both services and the screens use. They all live in one process. */
final class Shared {
    static final int TAPE_SECONDS = 40;
    static final Album ALBUM = new Album(30);
    static final Tape TAPE = new Tape(TAPE_SECONDS, 32 << 20);

    private static Player player;
    private static String front;
    private static String window;

    private Shared() { }

    static synchronized Player player(Context c) {
        if (player == null) player = new Player(new Autopilot(Prefs.road(c), Prefs.settings(c), Prefs.rate(c)));
        return player;
    }

    /** After the user has changed something: the same player with the new numbers. */
    static synchronized void renew(Context c) { renew(c, null); }

    /** @param fit new lines, or null when the old ones stay */
    static synchronized void renew(Context c, RoadGeometry fit) {
        boolean on = player != null && player.isOn();
        if (player != null) Prefs.learn(c, player.pilot());
        if (fit != null) Prefs.save(c, fit);
        player = null;
        player(c).setOn(on);
        player.front(front, window);
    }

    static synchronized void front(Context c, String app, String what) {
        if (!player(c).front(app, what)) return;
        front = app;
        window = what;
    }
}
