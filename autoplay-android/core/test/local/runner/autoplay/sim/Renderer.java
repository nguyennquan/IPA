package local.runner.autoplay.sim;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import local.runner.autoplay.core.Frame;

/** Small ray caster. It only has to look plausible to a motion detector, not to a person. */
public final class Renderer {
    final Camera cam;
    public final int[] rgb;
    int tick;

    public Renderer(Camera cam) { this.cam = cam; rgb = new int[cam.w * cam.h]; }

    public Frame render(final World wd, long tNanos) {
        tick++;
        final double camZ = wd.runnerZ - cam.back, camX = wd.cameraX;
        final List<Box> vis = new ArrayList<Box>();
        for (Box b : wd.boxes) if (b.z2 > camZ + 0.2 && b.z1 < camZ + 34) vis.add(b);
        final int n = vis.size();
        final int[] vx0 = new int[n], vx1 = new int[n], vy0 = new int[n], vy1 = new int[n];
        for (int i = 0; i < n; i++) {
            Box b = vis.get(i);
            double u0 = 1e9, u1 = -1e9, v0 = 1e9, v1 = -1e9; boolean near = false;
            for (int k = 0; k < 8; k++) {
                double[] p = cam.project(((k & 1) == 0 ? b.x1 : b.x2) - camX, (k & 2) == 0 ? b.y1 : b.y2, ((k & 4) == 0 ? b.z1 : b.z2) - camZ);
                if (p[2] < 0.15) { near = true; continue; }
                u0 = Math.min(u0, p[0]); u1 = Math.max(u1, p[0]); v0 = Math.min(v0, p[1]); v1 = Math.max(v1, p[1]);
            }
            double pad = 2 + (wd.bend > 0 ? cam.h * 0.1 : 0);
            vx0[i] = near ? 0 : (int) (u0 - 2); vx1[i] = near ? cam.w : (int) (u1 + 3);
            vy0[i] = near ? 0 : (int) (v0 - 2); vy1[i] = near ? cam.h : (int) (v1 + pad);
        }
        final double rx = wd.runnerX - camX, rh = wd.runnerH;
        final double[] rf = cam.project(rx, wd.runnerY, cam.back), rt = cam.project(rx, wd.runnerY + rh, cam.back);
        final double rw = cam.f * 0.22 / rf[2];
        IntStream.range(0, cam.h).parallel().forEach(new java.util.function.IntConsumer() {
            public void accept(int v) {
                for (int u = 0; u < cam.w; u++) {
                    double x = (u + 0.5 - cam.w / 2.0) / cam.f, y = (v + 0.5 - cam.h / 2.0) / cam.f;
                    double dz = cam.cos - y * cam.sin, down = cam.sin + y * cam.cos, best = 1e9;
                    int col = 0x9fb4c8;
                    if (down <= 0.02) {
                        // sky: nothing the player looks at
                    } else {
                        double t = cam.height / down;
                        if (wd.bend > 0) for (int k = 0; k < 4; k++) t = (cam.height + wd.bend * t * t) / down;
                        if (t < 60) {
                            best = t;
                            col = floor(wd, camX + t * x, camZ + t * dz, t, tNanos / 1e9);
                            if (wd.deep > 0 && Math.abs(camX + t * x) > 1.6) {
                                double q = t * (cam.height + wd.deep) / cam.height;
                                col = deep(wd, camX + q * x, camZ + q * dz);
                            }
                        }
                    }
                    for (int i = 0; i < n; i++) {
                        if (u < vx0[i] || u >= vx1[i] || v < vy0[i] || v >= vy1[i]) continue;
                        Box b = vis.get(i);
                        double t0 = 0.05, t1 = best; int face = 0;
                        double lo = (b.x1 - camX) / x, hi = (b.x2 - camX) / x;
                        if (lo > hi) { double q = lo; lo = hi; hi = q; }
                        if (lo > t0) { t0 = lo; face = 1; } t1 = Math.min(t1, hi);
                        lo = (cam.height - b.y2) / down; hi = (cam.height - b.y1) / down;
                        if (lo > hi) { double q = lo; lo = hi; hi = q; }
                        if (lo > t0) { t0 = lo; face = 2; } t1 = Math.min(t1, hi);
                        lo = (b.z1 - camZ) / dz; hi = (b.z2 - camZ) / dz;
                        if (lo > hi) { double q = lo; lo = hi; hi = q; }
                        if (lo > t0) { t0 = lo; face = 3; } t1 = Math.min(t1, hi);
                        if (t0 >= t1) continue;
                        best = t0;
                        double px = camX + t0 * x, py = cam.height - t0 * down, pz = camZ + t0 * dz;
                        double a = face == 1 ? pz : px, c = face == 2 ? pz : py;
                        double s = (face == 3 ? 1.0 : face == 2 ? 1.2 : 0.75)
                                * (1 + b.tex * (0.7 * World.noise(a * 4, c * 4, b.seed) + 0.3 * World.noise(a * 11, c * 11, b.seed + 3) - 0.5) * 1.4);
                        col = fog(shade(b.rgb, s), t0);
                    }
                    // the runner: always at the same place on screen, legs moving a little
                    double cy = (v - rt[1]) / (rf[1] - rt[1]);
                    if (cy >= 0 && cy <= 1 && Math.abs(u - rf[0]) < rw) {
                        col = cy < 0.12 ? 0xc8b08a : cy < 0.22 ? 0x202020 : cy < 0.55 ? 0xf0c020 : 0x2040c0;
                        if (cy > 0.85 && Math.sin(tick * 0.9 + (u > rf[0] ? 3 : 0)) > 0) col = 0x101010;
                        if (cy > 0.3 && cy < 0.45 && Math.abs(u - rf[0]) < rw * 0.3) col = 0x303030;
                    }
                    int e = (int) ((World.hash(u + tick * 31, v, tick) - 0.5) * 2 * wd.noise);
                    rgb[v * cam.w + u] = add(col, e);
                }
            }
        });
        Frame fr = new Frame(cam.w, cam.h);
        fr.tNanos = tNanos;
        for (int i = 0; i < rgb.length; i++) fr.set(i, rgb[i] >> 16 & 255, rgb[i] >> 8 & 255, rgb[i] & 255);
        return fr;
    }

    /** Big soft shapes far below the road. */
    static int deep(World wd, double x, double z) {
        double a = World.noise(x * 0.5, z * 0.25, wd.seed + 21), b = World.noise(x * 0.8, z * 0.4, wd.seed + 22);
        return a > 0.55 ? shade(0xc08020, 0.5 + b) : shade(0x2080d0, 0.3 + b);
    }

    int floor(World wd, double x, double z, double t, double time) {
        double light = wd.floor == World.Floor.GAME ? Math.max(0.55, 1.35 - 0.07 * t) : 1;
        int col = shade(wd.floorRgb, light * wd.floorShade(x, z));
        double ax = Math.abs(x);
        for (World.Pad p : wd.pads) {
            if (x < p.x1 || x > p.x2 || z < p.z1 || z > p.z2) continue;
            double q = (z - time * p.crawl) * 1.0 + 0.6 * Math.abs(x - (p.x1 + p.x2) / 2);
            col = p.stripe != 0 && q - Math.floor(q) < 0.3 ? p.stripe : shade(p.rgb, light);
        }
        if (ax > 1.62) col = shade(0x808890, 0.6 + 0.5 * World.noise(x * 2, z * 2, wd.seed + 9));
        else if (wd.laneLines && Math.abs(ax - 0.5) < 0.035) col = 0xd8dce4;
        else if (wd.laneLines && ax > 1.5 && ax < 1.55 && ((int) Math.floor(z * 2) & 1) == 0) col = 0xe0c020;
        return fog(col, t);
    }

    static int fog(int c, double t) {
        double k = Math.max(0, Math.min(0.75, (t - 6) / 40));
        return mix(c, 0x9fb4c8, k);
    }

    static int mix(int a, int b, double k) {
        int r = (int) ((a >> 16 & 255) * (1 - k) + (b >> 16 & 255) * k), g = (int) ((a >> 8 & 255) * (1 - k) + (b >> 8 & 255) * k);
        return World.rgb(r, g, (int) ((a & 255) * (1 - k) + (b & 255) * k));
    }

    static int shade(int c, double s) {
        return World.rgb(clip((c >> 16 & 255) * s), clip((c >> 8 & 255) * s), clip((c & 255) * s));
    }

    static int add(int c, int e) { return World.rgb(clip((c >> 16 & 255) + e), clip((c >> 8 & 255) + e), clip((c & 255) + e)); }

    static int clip(double v) { return v < 0 ? 0 : v > 255 ? 255 : (int) v; }
}
