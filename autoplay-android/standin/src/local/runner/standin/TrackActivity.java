package local.runner.standin;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Bundle;
import android.util.Log;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import local.runner.autoplay.core.Action;
import local.runner.autoplay.core.Frame;
import local.runner.autoplay.sim.Camera;
import local.runner.autoplay.sim.Game;
import local.runner.autoplay.sim.World;

/**
 * The made-up road on a real screen, steered by real swipes. How it goes is written to the log (tag Track).
 * Extras: seed, speed (lanes per second), width (of the picture in pixels).
 */
public final class TrackActivity extends Activity implements SurfaceHolder.Callback, Runnable {
    private static final String TAG = "Track";
    private SurfaceView view;
    private volatile boolean running;
    private Thread painter;
    private Game game;
    private int w;
    private int h;
    private float downX;
    private float downY;
    private boolean used;
    private volatile Action asked = Action.NONE;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        view = new SurfaceView(this);
        setContentView(view);
        view.getHolder().addCallback(this);
    }

    @Override public void surfaceCreated(SurfaceHolder s) { }

    @Override public void surfaceChanged(SurfaceHolder s, int format, int width, int height) {
        if (running) return;
        w = getIntent().getIntExtra("width", 160);
        h = Math.round(w * (float) height / width / 2) * 2;
        double speed = getIntent().getFloatExtra("speed", 9);
        Camera c = Camera.likeClip(w, h, 30);
        game = new Game(getIntent().getIntExtra("seed", 1), World.game(getIntent().getIntExtra("seed", 1)), c, speed);
        game.latency = 0.03;
        Log.i(TAG, String.format("start %dx%d horizon=%.3f feet=%.3f speed=%.1f", w, h, c.horizon(), c.feet(), speed));
        running = true;
        painter = new Thread(this, "painter");
        painter.start();
    }

    @Override public void surfaceDestroyed(SurfaceHolder s) {
        running = false;
        try {
            painter.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override public void run() {
        int[] p = new int[w * h];
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint();
        Rect all = new Rect(0, 0, view.getWidth(), view.getHeight());
        long start = System.nanoTime(), second = start;
        int pictures = 0, told = 0;
        while (running) {
            long now = System.nanoTime();
            Action a = asked;
            if (a != Action.NONE) {
                asked = Action.NONE;
                game.swipe(a);
            }
            Frame f = game.at((now - start) / 1e9);
            for (int i = 0; i < p.length; i++) p[i] = f.rgb(i);
            b.setPixels(p, 0, w, 0, 0, w, h);
            Canvas c = view.getHolder().lockCanvas();
            if (c == null) break;
            c.drawBitmap(b, null, all, paint);
            view.getHolder().unlockCanvasAndPost(c);
            pictures++;
            for (; told < game.log.size(); told++) Log.i(TAG, game.log.get(told));
            if (now - second > 2000000000L) {
                Log.i(TAG, String.format("t=%.1f fps=%.1f speed=%.1f lane=%d rows=%d crashes=%d moves=%d jumps=%d slides=%d", game.time, pictures * 1e9 / (now - second), game.speed, game.lane(), game.rows, game.crashes, game.moves, game.jumps, game.slides));
                second = now;
                pictures = 0;
            }
        }
    }

    /** One swipe for each touch, told as soon as the finger has gone far enough. */
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            used = false;
        } else if (!used) {
            float dx = e.getX() - downX, dy = e.getY() - downY, far = Math.max(Math.abs(dx), Math.abs(dy));
            if (far > view.getWidth() * 0.08f) {
                used = true;
                Action a = Math.abs(dx) > Math.abs(dy) ? (dx < 0 ? Action.LEFT : Action.RIGHT) : (dy < 0 ? Action.JUMP : Action.SLIDE);
                Log.i(TAG, "swipe " + a + " " + (e.getEventTime() - e.getDownTime()) + " ms after touching down");
                asked = a;
            }
        }
        return true;
    }
}
