package local.runner.autoplay;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import local.runner.autoplay.core.Frame;
import local.runner.autoplay.core.Player;

/** Looks at the screen while the user allows it, and shows every picture to the player. */
public final class EyesService extends Service {
    static final String STOP = "local.runner.autoplay.STOP";
    static final String CODE = "code";
    static final String DATA = "data";
    static final String TAG = "AutoPlay";
    /** Wide enough to see a far barrier, small enough for thirty pictures a second. */
    static final int WIDTH = 320;
    private static final long LEAST_GAP = 28000000L;
    private static final int NOTICE = 1;

    /** The running service, or null. */
    static volatile EyesService self;

    private final Handler main = new Handler(Looper.getMainLooper());
    private HandlerThread eyesThread;
    private HandlerThread tapeThread;
    private Handler eyes;
    private Handler tape;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private byte[] bytes = new byte[0];
    private long last;
    private final Bitmap[] negatives = new Bitmap[2];
    private final boolean[] busy = new boolean[2];

    private final MediaProjection.Callback ended = new MediaProjection.Callback() {
        @Override public void onStop() {
            Log.i(TAG, "screen sharing ended");
            stopSelf();
        }
    };

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (i == null || STOP.equals(i.getAction()) || !i.hasExtra(DATA)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTICE, notice(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(NOTICE, notice());
        close();
        Intent data = i.getParcelableExtra(DATA);
        projection = getSystemService(MediaProjectionManager.class).getMediaProjection(i.getIntExtra(CODE, 0), data);
        if (projection == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        projection.registerCallback(ended, main);
        eyesThread = new HandlerThread("eyes", Process.THREAD_PRIORITY_DISPLAY);
        eyesThread.start();
        eyes = new Handler(eyesThread.getLooper());
        tapeThread = new HandlerThread("tape", Process.THREAD_PRIORITY_BACKGROUND);
        tapeThread.start();
        tape = new Handler(tapeThread.getLooper());
        DisplayMetrics m = screen(this);
        reader = open(m);
        display = projection.createVirtualDisplay("autoplay", reader.getWidth(), reader.getHeight(), m.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.getSurface(), null, eyes);
        self = this;
        HandsService.refresh();
        Log.i(TAG, "looking at " + m.widthPixels + "x" + m.heightPixels + " as " + reader.getWidth() + "x" + reader.getHeight());
        return START_NOT_STICKY;
    }

    /** The whole screen as it is held right now. */
    static DisplayMetrics screen(Context c) {
        DisplayMetrics m = new DisplayMetrics();
        c.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(m);
        return m;
    }

    private ImageReader open(DisplayMetrics m) {
        int h = Math.round(WIDTH * (float) m.heightPixels / m.widthPixels / 2) * 2;
        ImageReader r = ImageReader.newInstance(WIDTH, h, PixelFormat.RGBA_8888, 3);
        r.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
            @Override public void onImageAvailable(ImageReader from) { look(from); }
        }, eyes);
        return r;
    }

    /** The phone was turned: the pictures need another shape. */
    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (display == null) return;
        DisplayMetrics m = screen(this);
        ImageReader fresh = open(m), old = reader;
        if (fresh.getHeight() == old.getHeight()) {
            fresh.close();
            return;
        }
        reader = fresh;
        display.resize(fresh.getWidth(), fresh.getHeight(), m.densityDpi);
        display.setSurface(fresh.getSurface());
        shut(old);
    }

    /** On the thread that reads the pictures, so that none is taken away while it is being read. */
    private void shut(final ImageReader r) {
        eyes.post(new Runnable() {
            @Override public void run() { r.close(); }
        });
    }

    private void look(ImageReader from) {
        Image im = null;
        Frame f;
        int stride;
        try {
            im = from.acquireLatestImage();
            if (im == null) return;
            long now = System.nanoTime(), t = im.getTimestamp();
            if (t <= 0 || Math.abs(now - t) > 1000000000L) t = now;
            if (t >= last && t - last < LEAST_GAP) return;
            last = t;
            Image.Plane p = im.getPlanes()[0];
            ByteBuffer b = p.getBuffer();
            stride = p.getRowStride();
            // the last row may come without its padding
            if (bytes.length != stride * im.getHeight()) bytes = new byte[stride * im.getHeight()];
            b.get(bytes, 0, Math.min(b.remaining(), bytes.length));
            f = Shared.ALBUM.take(im.getWidth(), im.getHeight());
            f.tNanos = t;
        } catch (IllegalStateException closed) {
            // the reader was closed under our hands: the phone is being turned or sharing has ended
            return;
        } finally {
            if (im != null) im.close();
        }
        f.read(bytes, stride);
        Player player = Shared.player(this);
        player.picture(f, HandsService.self);
        String thought = player.trace();
        if (!thought.isEmpty()) record(f.tNanos / 1e9, thought, stride, f.h);
        Shared.ALBUM.give(f, player.worthKeeping(Prefs.fitted(this)));
    }

    /** Hands the picture to the slower thread; when that is behind, only the thought is kept. */
    private void record(final double time, final String thought, int stride, int h) {
        int free = -1;
        synchronized (busy) {
            for (int k = 0; k < 2; k++) if (!busy[k]) free = k;
            if (free >= 0) busy[free] = true;
        }
        final int k = free;
        if (k >= 0) {
            Bitmap b = negatives[k];
            if (b == null || b.getWidth() != stride / 4 || b.getHeight() != h) {
                b = Bitmap.createBitmap(stride / 4, h, Bitmap.Config.ARGB_8888);
                negatives[k] = b;
            }
            b.copyPixelsFromBuffer(ByteBuffer.wrap(bytes));
        }
        tape.post(new Runnable() {
            @Override public void run() {
                byte[] jpeg = null;
                if (k >= 0) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream(32768);
                    negatives[k].compress(Bitmap.CompressFormat.JPEG, 50, out);
                    jpeg = out.toByteArray();
                    synchronized (busy) { busy[k] = false; }
                }
                Shared.TAPE.add(time, jpeg, thought);
            }
        });
    }

    private Notification notice() {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("eyes", getString(R.string.channel), NotificationManager.IMPORTANCE_LOW));
            b = new Notification.Builder(this, "eyes");
        } else {
            b = new Notification.Builder(this);
        }
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, EyesService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        return b.setSmallIcon(R.drawable.notice).setContentTitle(getString(R.string.notice)).setContentIntent(open).setOngoing(true)
                .addAction(new Notification.Action.Builder(null, getString(R.string.notice_stop), stop).build()).build();
    }

    private void close() {
        if (projection == null) return;
        projection.unregisterCallback(ended);
        if (display != null) display.release();
        projection.stop();
        if (reader != null) shut(reader);
        eyesThread.quitSafely();
        tapeThread.quitSafely();
        projection = null;
        display = null;
        reader = null;
    }

    @Override public void onDestroy() {
        self = null;
        Shared.player(this).setOn(false);
        close();
        Prefs.learn(this, Shared.player(this).pilot());
        HandsService.refresh();
        super.onDestroy();
    }
}
