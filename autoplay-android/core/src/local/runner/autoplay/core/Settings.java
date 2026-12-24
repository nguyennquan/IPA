package local.runner.autoplay.core;

/** Timing of the game and of the phone, in seconds. The defaults are estimates; the app lets the user change them. */
public final class Settings {
    /** From a picture being shown to the runner reacting to the swipe it caused. */
    public double latency = 0.12;
    /** From a picture to the one that shows clearly that the lane change it caused has begun. */
    public double confirm = 0.29;
    /** How long a lane change takes. */
    public double change = 0.22;
    public double jump = 0.65;
    public double slide = 0.55;
    /** Best moment to leave the floor, before the obstacle arrives. */
    public double jumpLead = 0.26;
    /** Best moment to go down, before the obstacle arrives. */
    public double slideLead = 0.22;
    /** Share of a lane width that the camera moves along when the runner changes lanes. */
    public double follow = 1;

    public Settings copy() {
        Settings s = new Settings();
        s.latency = latency;
        s.confirm = confirm;
        s.change = change;
        s.jump = jump;
        s.slide = slide;
        s.jumpLead = jumpLead;
        s.slideLead = slideLead;
        s.follow = follow;
        return s;
    }
}
