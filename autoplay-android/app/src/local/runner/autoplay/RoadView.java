package local.runner.autoplay;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import local.runner.autoplay.core.Fit;
import local.runner.autoplay.core.Frame;

/** A picture of the road with the grid on top. Dragging anywhere moves the part of the grid that is chosen. */
final class RoadView extends View {
    static final int FEET = 0;
    static final int LANE = 1;
    static final int HORIZON = 2;
    /** The grid moves less than the finger, for a steadier hand. */
    private static final double SLOWER = 0.5;

    int mode = FEET;
    Fit fit;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF where = new RectF();
    private Bitmap picture;
    private float x0;
    private float y0;

    RoadView(Context c) { super(c); }

    void show(Frame f) {
        int[] p = new int[f.w * f.h];
        for (int i = 0; i < p.length; i++) p[i] = f.rgb(i);
        picture = Bitmap.createBitmap(p, f.w, f.h, Bitmap.Config.ARGB_8888);
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        if (picture == null || fit == null) return;
        float s = Math.min(getWidth() / (float) picture.getWidth(), getHeight() / (float) picture.getHeight());
        float w = picture.getWidth() * s, h = picture.getHeight() * s, left = (getWidth() - w) / 2, top = (getHeight() - h) / 2;
        where.set(left, top, left + w, top + h);
        c.save();
        c.clipRect(where);
        c.drawBitmap(picture, null, where, paint);
        paint.setStrokeWidth(Math.max(2, w / 200));
        for (int k = 0; k < 4; k++) {
            double lanes = k - 1.5, end = h / w;
            paint.setColor(k == 1 || k == 2 ? 0xe000ffff : 0xc0ff9000);
            line(c, lanes, fit.horizon(), end);
        }
        paint.setColor(0xf0ff2020);
        float y = (float) (top + fit.feetRow() * w);
        c.drawLine((float) (left + fit.border(-1.5, fit.feetRow()) * w), y, (float) (left + fit.border(1.5, fit.feetRow()) * w), y, paint);
        c.restore();
    }

    private void line(Canvas c, double lanes, double from, double to) {
        float w = where.width();
        c.drawLine((float) (where.left + fit.border(lanes, from) * w), (float) (where.top + from * w), (float) (where.left + fit.border(lanes, to) * w), (float) (where.top + to * w), paint);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (fit == null || where.width() == 0) return false;
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
            double dx = SLOWER * (e.getX() - x0) / where.width(), dy = SLOWER * (e.getY() - y0) / where.width();
            if (mode == FEET) fit.moveFeet(dy);
            else if (mode == LANE) fit.widen(2 * dx);
            else fit.moveHorizon(dy);
            invalidate();
        }
        x0 = e.getX();
        y0 = e.getY();
        return true;
    }
}
