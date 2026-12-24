package local.runner.autoplay.core;

/**
 * Joins eyes, autopilot and hands. It swipes only while the user has switched it on and the game is in
 * front; otherwise it just watches the game, and ignores everything else on the screen.
 */
public final class Player {
    /** The one game this was made for. */
    public static final String GAME = "com.gameloft.android.REFO.GloftDMHM";

    private static final String SELF = "local.runner.autoplay";

    /** Something that can swipe. */
    public interface Hands {
        /** @return false when the swipe could not be made */
        boolean swipe(Action a);
    }

    private final Autopilot pilot;
    private volatile boolean on;
    private volatile boolean game;
    private volatile boolean home;
    private volatile String trace = "";

    public Player(Autopilot a) { pilot = a; }

    /** To be called from one thread only. */
    public void picture(Frame f, Hands h) {
        if (!game) {
            trace = "";
            return;
        }
        if (on && h != null) {
            Action a = pilot.onFrame(f);
            // a swipe that fails moves nothing, which the autopilot notices by itself
            if (a != Action.NONE) h.swipe(a);
        } else {
            pilot.watch(f);
        }
        trace = pilot.trace();
    }

    /**
     * @param app the application whose window has come to the front
     * @param what the kind of window: the name of the screen or of the view
     * @return false when the window says nothing about which application the user sees
     */
    public boolean front(String app, String what) {
        // these show small windows of their own, like the volume bar, while the game goes on
        if ("com.android.systemui".equals(app) || "android".equals(app)) return false;
        // so does this app: its button lies over the game
        if (SELF.equals(app) && (what == null || !what.startsWith(SELF))) return false;
        game = GAME.equals(app);
        home = SELF.equals(app);
        return true;
    }

    /** One of this app's own screens is in front. */
    public boolean home() { return home; }

    public boolean gameInFront() { return game; }

    public void setOn(boolean yes) { on = yes; }

    public boolean isOn() { return on; }

    /** What was made of the last picture; empty when the game is not in front. */
    public String trace() { return trace; }

    /** Whether the last picture may help to fit the lanes: a road that moves, or before the first fit anything of the game. */
    public boolean worthKeeping(boolean fitted) { return !trace.isEmpty() && (!fitted || pilot.vision().running()); }

    public Autopilot pilot() { return pilot; }
}
