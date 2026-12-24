package local.runner.autoplay.core;

/** Where the finger goes for an action, in pixels. */
public final class Swipe {
    /**
     * Seconds from touching the screen to letting go. Android hands the whole way over at the end of a
     * short gesture, so this adds to the delay; but a game that draws thirty pictures a second must still
     * see the finger go down and come up in different pictures.
     */
    public static final double SECONDS = 0.05;
    private static final float WAY = 0.30f;
    private static final float ROW = 0.62f;

    public final float x1;
    public final float y1;
    public final float x2;
    public final float y2;

    private Swipe(float x, float y, float dx, float dy) {
        x1 = x - dx / 2;
        y1 = y - dy / 2;
        x2 = x + dx / 2;
        y2 = y + dy / 2;
    }

    /** @return the way across a screen of this size, or null when there is nothing to do */
    public static Swipe of(Action a, int width, int height) {
        float x = width / 2f, y = height * ROW, way = width * WAY;
        switch (a) {
            case LEFT:
                return new Swipe(x, y, -way, 0);
            case RIGHT:
                return new Swipe(x, y, way, 0);
            case JUMP:
                return new Swipe(x, y, 0, -way);
            case SLIDE:
                return new Swipe(x, y, 0, way);
            default:
                return null;
        }
    }
}
