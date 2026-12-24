package local.runner.autoplay;

import android.content.Context;
import android.content.SharedPreferences;
import local.runner.autoplay.core.Autopilot;
import local.runner.autoplay.core.RoadGeometry;
import local.runner.autoplay.core.Settings;
import local.runner.autoplay.core.Vision;

/** What the user has set and what was learned in earlier runs. */
final class Prefs {
    private Prefs() { }

    private static SharedPreferences all(Context c) { return c.getSharedPreferences("auto", Context.MODE_PRIVATE); }

    static boolean fitted(Context c) { return all(c).contains("feet"); }

    static RoadGeometry road(Context c) {
        SharedPreferences p = all(c);
        RoadGeometry g = new RoadGeometry();
        // before the first fit: what a phone screen is most likely to show
        g.horizon = p.getFloat("horizon", 0.40f);
        g.feet = p.getFloat("feet", 1.0f);
        g.lane = p.getFloat("lane", (float) g.lane);
        g.center = p.getFloat("center", (float) g.center);
        return g;
    }

    /** The speed of the road and what the camera does were measured with the old lines; other lines, other numbers. */
    static void save(Context c, RoadGeometry g) {
        SharedPreferences.Editor e = all(c).edit();
        if (!road(c).alike(g)) e.remove("rate").remove("follow");
        e.putFloat("horizon", (float) g.horizon).putFloat("feet", (float) g.feet).putFloat("lane", (float) g.lane).putFloat("center", (float) g.center).apply();
    }

    static Settings settings(Context c) {
        SharedPreferences p = all(c);
        Settings s = new Settings();
        s.latency = p.getFloat("latency", (float) s.latency);
        s.confirm = p.getFloat("confirm", (float) s.confirm);
        s.follow = p.getFloat("follow", (float) s.follow);
        s.jumpLead = p.getFloat("jumpLead", (float) s.jumpLead);
        s.slideLead = p.getFloat("slideLead", (float) s.slideLead);
        return s;
    }

    static void save(Context c, Settings s) {
        all(c).edit().putFloat("jumpLead", (float) s.jumpLead).putFloat("slideLead", (float) s.slideLead).apply();
    }

    static double rate(Context c) { return all(c).getFloat("rate", (float) Vision.USUAL_RATE); }

    /** Keeps what the autopilot has measured for the next time. */
    static void learn(Context c, Autopilot a) {
        SharedPreferences.Editor e = all(c).edit().putFloat("rate", (float) a.vision().rate()).putFloat("latency", (float) a.latency()).putFloat("confirm", (float) a.confirm());
        // a camera that seemed to stand still may just have been a bad day
        if (a.follow() > 0.2) e.putFloat("follow", (float) a.follow());
        e.apply();
    }
}
