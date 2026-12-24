package local.runner.autoplay.sim;

/** Pinhole camera behind and above the runner. World unit = one lane width; X right, Y up, Z forward. */
public final class Camera {
    public final int w, h;
    public final double pitch, f, height, back;
    final double sin, cos;

    /** f, in frame widths. */
    public Camera(int w, int h, double pitchDeg, double fWidths, double height, double back) {
        this.w = w; this.h = h; this.height = height; this.back = back;
        pitch = Math.toRadians(pitchDeg); f = fWidths * w; sin = Math.sin(pitch); cos = Math.cos(pitch);
    }

    /** Matches what was measured in the real clip: lane slope 0.342, feet 1.44 widths below the horizon. */
    public static Camera likeClip(int w, int h, double pitchDeg) {
        double p = Math.toRadians(pitchDeg), fw = 1.07, height = Math.cos(p) / 0.342;
        double zc = fw * height / (Math.cos(p) * 1.44);
        return new Camera(w, h, pitchDeg, fw, height, (zc - height * Math.sin(p)) / Math.cos(p));
    }

    /** The same camera with a wider lens, as on a phone that shows more of the road. */
    public Camera wider(double times) { return new Camera(w, h, Math.toDegrees(pitch), f / w / times, height, back); }

    /** Rows from the horizon down to the runner's feet, in frame widths. */
    public double feet() { return project(0, 0, back)[1] / w - horizon(); }

    /** Row of the horizon, in frame widths from the top. */
    public double horizon() { return (h / 2.0 - f * Math.tan(pitch)) / w; }

    /** Screen position of a world point relative to the camera foot point. */
    public double[] project(double dx, double y, double dz) {
        double down = height - y, zc = dz * cos + down * sin, yc = down * cos - dz * sin;
        return new double[] {w / 2.0 + f * dx / zc, h / 2.0 + f * yc / zc, zc};
    }
}
