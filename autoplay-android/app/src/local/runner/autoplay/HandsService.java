package local.runner.autoplay;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.TextView;
import local.runner.autoplay.core.Action;
import local.runner.autoplay.core.Autopilot;
import local.runner.autoplay.core.Player;
import local.runner.autoplay.core.Swipe;

/** Swipes for the player, knows which app is in front, and shows the button that starts and stops it all. */
public final class HandsService extends AccessibilityService implements Player.Hands {
    /** The running service, or null while the user has not allowed it. */
    static volatile HandsService self;

    private static final int GREEN = 0xd0208040;
    private static final int GREY = 0xc0303030;

    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView pill;
    private GradientDrawable skin;
    private WindowManager.LayoutParams place;
    private int shown;
    private volatile int width;
    private volatile int height;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (pill == null) return;
            describe();
            main.postDelayed(this, 300);
        }
    };

    /** Shows or hides the button after the eyes were opened or closed. */
    static void refresh() {
        final HandsService s = self;
        if (s == null) return;
        s.main.post(new Runnable() {
            @Override public void run() {
                if (EyesService.self != null) s.show();
                else s.hide();
            }
        });
    }

    @Override protected void onServiceConnected() {
        self = this;
        refresh();
        Log.i(EyesService.TAG, "hands ready");
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || e.getPackageName() == null) return;
        Shared.front(this, e.getPackageName().toString(), e.getClassName() == null ? null : e.getClassName().toString());
    }

    @Override public void onInterrupt() { }

    @Override public boolean onUnbind(Intent i) {
        self = null;
        hide();
        return super.onUnbind(i);
    }

    @Override public boolean swipe(Action a) {
        if (width == 0) return false;
        Swipe s = Swipe.of(a, width, height);
        if (s == null) return false;
        Path way = new Path();
        way.moveTo(s.x1, s.y1);
        way.lineTo(s.x2, s.y2);
        GestureDescription.StrokeDescription stroke = new GestureDescription.StrokeDescription(way, 0, Math.round(1000 * Swipe.SECONDS));
        boolean sent = dispatchGesture(new GestureDescription.Builder().addStroke(stroke).build(), null, null);
        Log.i(EyesService.TAG, a + (sent ? "" : " not sent"));
        return sent;
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private void show() {
        measure();
        if (pill != null) return;
        shown = 0;
        pill = new TextView(this);
        pill.setTextColor(Color.WHITE);
        pill.setTextSize(14);
        pill.setPadding(dp(12), dp(8), dp(12), dp(8));
        skin = new GradientDrawable();
        skin.setCornerRadius(dp(20));
        pill.setBackground(skin);
        pill.setOnTouchListener(new Finger());
        place = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT);
        place.gravity = Gravity.TOP | Gravity.START;
        place.x = dp(4);
        place.y = height / 5;
        getSystemService(WindowManager.class).addView(pill, place);
        main.post(tick);
    }

    private void hide() {
        if (pill == null) return;
        main.removeCallbacks(tick);
        getSystemService(WindowManager.class).removeView(pill);
        pill = null;
    }

    private void measure() {
        DisplayMetrics m = EyesService.screen(this);
        width = m.widthPixels;
        height = m.heightPixels;
    }

    private void describe() {
        measure();
        Player p = Shared.player(this);
        // on the app's own screens the button would only be in the way
        pill.setVisibility(p.home() ? View.INVISIBLE : View.VISIBLE);
        Autopilot a = p.pilot();
        int text;
        if (!Prefs.fitted(this)) text = R.string.pill_unfit;
        else if (!p.isOn()) text = R.string.pill_off;
        else if (!p.gameInFront()) text = R.string.pill_away;
        else if (!a.vision().running()) text = R.string.pill_wait;
        else text = a.lane() < 0 ? R.string.pill_left : a.lane() > 0 ? R.string.pill_right : R.string.pill_middle;
        if (text == shown) return;
        shown = text;
        pill.setText(text);
        skin.setColor(p.isOn() ? GREEN : GREY);
    }

    private void openApp() { startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }

    /** Tap: start or stop. Drag: move the button. Hold: open the app. Before the lanes are fitted a tap opens the app too. */
    private final class Finger implements View.OnTouchListener {
        private float x0;
        private float y0;
        private int left;
        private int top;
        private boolean moved;
        private boolean held;

        private final Runnable hold = new Runnable() {
            @Override public void run() {
                held = true;
                openApp();
            }
        };

        @Override public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x0 = e.getRawX();
                    y0 = e.getRawY();
                    left = place.x;
                    top = place.y;
                    moved = false;
                    held = false;
                    main.postDelayed(hold, ViewConfiguration.getLongPressTimeout());
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
                    if (Math.hypot(dx, dy) > ViewConfiguration.get(HandsService.this).getScaledTouchSlop()) moved = true;
                    if (moved) {
                        main.removeCallbacks(hold);
                        place.x = left + Math.round(dx);
                        place.y = top + Math.round(dy);
                        getSystemService(WindowManager.class).updateViewLayout(v, place);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    main.removeCallbacks(hold);
                    if (moved || held) return true;
                    if (!Prefs.fitted(HandsService.this)) {
                        openApp();
                        return true;
                    }
                    Player p = Shared.player(HandsService.this);
                    p.setOn(!p.isOn());
                    if (!p.isOn()) Prefs.learn(HandsService.this, p.pilot());
                    describe();
                    return true;
                default:
                    main.removeCallbacks(hold);
                    return false;
            }
        }
    }
}
