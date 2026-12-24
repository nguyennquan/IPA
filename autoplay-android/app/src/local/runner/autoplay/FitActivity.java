package local.runner.autoplay;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.List;
import local.runner.autoplay.core.Fit;
import local.runner.autoplay.core.Frame;
import local.runner.autoplay.core.HorizonFinder;

/** The user lays the lane grid over a picture of the road. */
public final class FitActivity extends Activity {
    private List<Frame> pictures;
    private RoadView road;
    private TextView help;
    private final Button[] modes = new Button[3];
    private Button auto;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        pictures = Shared.ALBUM.pictures();
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(8), dp(28), dp(8), dp(8));
        page.setBackgroundColor(Color.BLACK);
        setContentView(page);
        help = new TextView(this);
        help.setTextColor(Color.WHITE);
        help.setTextSize(13);
        // so that the picture keeps its place when the words change
        help.setMinLines(4);
        help.setText(pictures.isEmpty() ? R.string.fit_empty : R.string.fit_help);
        page.addView(help);
        if (pictures.isEmpty()) return;

        road = new RoadView(this);
        road.fit = Fit.of(Prefs.road(this));
        page.addView(road, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        SeekBar which = new SeekBar(this);
        which.setMax(pictures.size() - 1);
        which.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int k, boolean byHand) { road.show(pictures.get(k)); }

            @Override public void onStartTrackingTouch(SeekBar b) { }

            @Override public void onStopTrackingTouch(SeekBar b) { }
        });
        page.addView(which);
        LinearLayout row = row(page);
        int[] words = {R.string.fit_feet, R.string.fit_lane, R.string.fit_horizon};
        for (int k = 0; k < 3; k++) {
            final int mode = k;
            modes[k] = button(row, words[k], new View.OnClickListener() {
                @Override public void onClick(View v) { choose(mode); }
            });
        }
        row = row(page);
        auto = button(row, R.string.fit_auto, new View.OnClickListener() {
            @Override public void onClick(View v) { search(); }
        });
        button(row, R.string.fit_save, new View.OnClickListener() {
            @Override public void onClick(View v) {
                Shared.renew(FitActivity.this, road.fit.geometry());
                finish();
            }
        });
        // the first ones may show how the run began, the last ones how it ended
        int middle = pictures.size() / 2;
        which.setProgress(middle);
        road.show(pictures.get(middle));
        choose(RoadView.FEET);
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private LinearLayout row(LinearLayout page) {
        LinearLayout r = new LinearLayout(this);
        page.addView(r);
        return r;
    }

    private Button button(LinearLayout row, int words, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(words);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        row.addView(b, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        return b;
    }

    private void choose(int mode) {
        road.mode = mode;
        for (int k = 0; k < 3; k++) modes[k].setSelected(k == mode);
        for (int k = 0; k < 3; k++) modes[k].setAlpha(k == mode ? 1 : 0.5f);
    }

    /** Takes some seconds, so it runs beside the screen. */
    private void search() {
        auto.setEnabled(false);
        help.setText(R.string.fit_searching);
        new Thread("horizon") {
            @Override public void run() {
                final HorizonFinder f = new HorizonFinder(-0.4, 0.9);
                for (int k = 0; k + 1 < pictures.size(); k += 2) f.add(pictures.get(k), pictures.get(k + 1));
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        auto.setEnabled(true);
                        help.setText(f.ready() ? R.string.fit_found : R.string.fit_not_found);
                        if (!f.ready()) return;
                        road.fit.setHorizon(f.horizon());
                        road.invalidate();
                    }
                });
            }
        }.start();
    }
}
