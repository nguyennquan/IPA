package local.runner.autoplay;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Typeface;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import local.runner.autoplay.core.Autopilot;
import local.runner.autoplay.core.Player;
import local.runner.autoplay.core.RoadGeometry;
import local.runner.autoplay.core.Settings;

/** Leads through the three steps before the first run, and keeps the few settings. */
public final class MainActivity extends Activity {
    private static final int CONSENT = 1;
    private static final int FILE = 2;

    private final Handler clock = new Handler(Looper.getMainLooper());
    private LinearLayout page;
    private TextView hands;
    private TextView eyes;
    private TextView fit;
    private TextView learned;
    private TextView message;
    private Button eyesButton;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            describe();
            clock.postDelayed(this, 500);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int edge = dp(20);
        page.setPadding(edge, dp(36), edge, edge);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(page);
        setContentView(scroll);

        text(R.string.app, 24, true);
        text(R.string.about, 14, false);

        text(R.string.step_hands, 17, true);
        hands = text(R.string.no, 14, false);
        button(R.string.open_hands, new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
        });

        text(R.string.step_eyes, 17, true);
        eyes = text(R.string.no, 14, false);
        eyesButton = button(R.string.open_eyes, new View.OnClickListener() {
            @Override public void onClick(View v) { toggleEyes(); }
        });

        text(R.string.step_fit, 17, true);
        fit = text(R.string.no, 14, false);
        button(R.string.open_fit, new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(MainActivity.this, FitActivity.class)); }
        });

        button(R.string.open_game, new View.OnClickListener() {
            @Override public void onClick(View v) { openGame(); }
        });
        message = text(R.string.tape_text, 14, false);
        button(R.string.save_tape, new View.OnClickListener() {
            @Override public void onClick(View v) { save(); }
        }).setText(getString(R.string.save_tape, Shared.TAPE_SECONDS));

        final Settings s = Prefs.settings(this);
        lead(R.string.jump_lead, s.jumpLead, new Lead() {
            @Override public void set(double v) { s.jumpLead = v; }
        }, s);
        lead(R.string.slide_lead, s.slideLead, new Lead() {
            @Override public void set(double v) { s.slideLead = v; }
        }, s);
        learned = text(R.string.learned, 14, false);
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private TextView text(int words, int size, boolean head) {
        TextView t = new TextView(this);
        t.setText(words);
        t.setTextSize(size);
        t.setPadding(0, dp(head ? 16 : 4), 0, dp(4));
        if (head) t.setTypeface(Typeface.DEFAULT_BOLD);
        page.addView(t);
        return t;
    }

    private Button button(int words, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(words);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        page.addView(b, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return b;
    }

    private interface Lead {
        void set(double seconds);
    }

    /** A slider from 0.05 to 0.55 seconds. */
    private void lead(final int words, double now, final Lead l, final Settings all) {
        final TextView t = text(words, 14, false);
        t.setText(getString(words, now));
        SeekBar bar = new SeekBar(this);
        bar.setMax(50);
        bar.setProgress((int) Math.round(now * 100) - 5);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int v, boolean byHand) { t.setText(getString(words, (v + 5) / 100.0)); }

            @Override public void onStartTrackingTouch(SeekBar b) { }

            @Override public void onStopTrackingTouch(SeekBar b) {
                l.set((b.getProgress() + 5) / 100.0);
                Prefs.save(MainActivity.this, all);
                Shared.renew(MainActivity.this);
            }
        });
        page.addView(bar);
    }

    @Override protected void onResume() {
        super.onResume();
        clock.post(tick);
    }

    @Override protected void onPause() {
        super.onPause();
        clock.removeCallbacks(tick);
    }

    private void describe() {
        // from Android 13 on, apps that do not come from a store must be let in first
        hands.setText(HandsService.self != null ? R.string.yes : Build.VERSION.SDK_INT >= 33 ? R.string.no_hands_13 : R.string.no);
        eyes.setText(EyesService.self != null ? R.string.yes : R.string.no);
        eyesButton.setText(EyesService.self != null ? R.string.close_eyes : R.string.open_eyes);
        fit.setText(Prefs.fitted(this) ? getString(R.string.fit_yes) : getString(R.string.fit_no, Shared.ALBUM.count()));
        Autopilot a = Shared.player(this).pilot();
        learned.setText(getString(R.string.learned, a.latency(), a.vision().rate()));
    }

    private void toggleEyes() {
        if (EyesService.self != null) {
            stopService(new Intent(this, EyesService.class));
            return;
        }
        MediaProjectionManager m = getSystemService(MediaProjectionManager.class);
        startActivityForResult(Build.VERSION.SDK_INT >= 34 ? m.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()) : m.createScreenCaptureIntent(), CONSENT);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (result != RESULT_OK || data == null) return;
        if (request == FILE && data.getData() != null) write(data.getData());
        if (request != CONSENT) return;
        Intent i = new Intent(this, EyesService.class).putExtra(EyesService.CODE, result).putExtra(EyesService.DATA, data);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
        else startService(i);
    }

    private void openGame() {
        Intent i = getPackageManager().getLaunchIntentForPackage(Player.GAME);
        if (i == null) message.setText(R.string.no_game);
        else startActivity(i);
    }

    /** Asks where to put the file; that needs no permission on any version. */
    private void save() {
        if (Shared.TAPE.size() == 0) {
            message.setText(R.string.empty_tape);
            return;
        }
        String name = "autoplay-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".zip";
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip").putExtra(Intent.EXTRA_TITLE, name);
        try {
            startActivityForResult(i, FILE);
        } catch (ActivityNotFoundException e) {
            message.setText(getString(R.string.not_saved, e.getMessage()));
        }
    }

    private void write(final Uri to) {
        message.setText(R.string.saving);
        Prefs.learn(this, Shared.player(this).pilot());
        final String info = info();
        new Thread("save") {
            @Override public void run() {
                String done;
                try {
                    OutputStream out = getContentResolver().openOutputStream(to);
                    if (out == null) throw new IOException(to.toString());
                    try {
                        Shared.TAPE.write(out, info);
                    } finally {
                        out.close();
                    }
                    done = getString(R.string.saved);
                } catch (IOException e) {
                    done = getString(R.string.not_saved, e.getMessage());
                }
                final String words = done;
                clock.post(new Runnable() {
                    @Override public void run() { message.setText(words); }
                });
            }
        }.start();
    }

    /** What is needed to replay the tape: no names, no identifiers. */
    private String info() {
        RoadGeometry g = Prefs.road(this);
        Settings s = Prefs.settings(this);
        DisplayMetrics m = EyesService.screen(this);
        return String.format(Locale.US, "version=1\nandroid=%d\nscreen=%dx%d\npicture=%d\nfitted=%b\nhorizon=%.4f\nfeet=%.4f\nlane=%.4f\ncenter=%.4f\nlatency=%.3f\nconfirm=%.3f\nfollow=%.2f\njumpLead=%.2f\nslideLead=%.2f\nrate=%.1f\n",
                Build.VERSION.SDK_INT, m.widthPixels, m.heightPixels, EyesService.WIDTH, Prefs.fitted(this), g.horizon, g.feet, g.lane, g.center, s.latency, s.confirm, s.follow, s.jumpLead, s.slideLead, Prefs.rate(this));
    }
}
