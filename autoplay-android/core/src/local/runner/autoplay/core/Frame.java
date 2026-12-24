package local.runner.autoplay.core;

/** One captured picture, one byte per pixel and plane: brightness (y), red-minus-blue (c), green-minus-magenta (d). */
public final class Frame {
    public final int w;
    public final int h;
    public final byte[] y;
    public final byte[] c;
    public final byte[] d;
    public long tNanos;

    public Frame(int w, int h) {
        this.w = w;
        this.h = h;
        y = new byte[w * h];
        c = new byte[w * h];
        d = new byte[w * h];
    }

    public void set(int i, int r, int g, int b) {
        y[i] = (byte) ((r * 77 + g * 150 + b * 29) >> 8);
        c[i] = (byte) ((r - b + 255) >> 1);
        d[i] = (byte) ((2 * g - r - b + 510) >> 2);
    }

    /** The colour of pixel i again, as 0xAARRGGBB. */
    public int rgb(int i) {
        double p = 2 * (c[i] & 255) - 254.5, q = 4 * (d[i] & 255) - 508.5;
        double blue = (y[i] & 255) + 0.5 - (152 * p + 75 * q) / 256;
        return 0xff000000 | clip(blue + p) << 16 | clip(blue + (p + q) / 2) << 8 | clip(blue);
    }

    private static int clip(double v) { return v < 0 ? 0 : v > 255 ? 255 : (int) Math.round(v); }

    /** Takes over a picture of 4 bytes per pixel (R, G, B, unused) whose rows are {@code stride} bytes apart. */
    public void read(byte[] rgba, int stride) {
        for (int v = 0, i = 0; v < h; v++) {
            for (int p = v * stride, end = p + 4 * w; p < end; p += 4, i++) set(i, rgba[p] & 255, rgba[p + 1] & 255, rgba[p + 2] & 255);
        }
    }
}
