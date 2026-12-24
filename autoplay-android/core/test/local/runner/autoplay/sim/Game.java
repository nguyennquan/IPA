package local.runner.autoplay.sim;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import local.runner.autoplay.core.Action;
import local.runner.autoplay.core.Frame;

/**
 * A made-up runner with a random track. It exercises the autopilot's logic; it is not the real game and
 * says nothing about how well the real game is played.
 */
public final class Game {
    public final World world;
    public final Camera camera;
    public double time;
    /** Lanes per second. */
    public double speed;
    public double faster = 0.05;
    public double latency = 0.10, change = 0.20, jump = 0.65, slide = 0.55, follow = 1;
    /** Seconds from picture to picture, on average. */
    public double pace = 1 / 30.0;
    /** No obstacles but those put there by hand. */
    public boolean bare;
    /** Share of swipes the game does not notice. */
    public double lost;
    public int rows, crashes, moves, jumps, slides;
    public final List<String> log = new ArrayList<String>();

    private final Renderer renderer;
    private final Random random;
    private double nextRow;
    private int lane;
    private double fromX, moveAt = -9, jumpAt = -9, slideAt = -9;
    private Action pending = Action.NONE;
    private double pendingAt;
    private double pictureAt;
    private int pictures;

    public Game(int seed, World w, Camera c, double speed) {
        world = w;
        camera = c;
        renderer = new Renderer(c);
        random = new Random(seed * 1000003L);
        this.speed = speed;
        nextRow = 3 + 2.2 * speed;
    }

    /** Moves on to the next picture; the gaps differ by 30 percent. */
    public Frame next() {
        pictureAt += (1 + 0.3 * (pictures % 3 - 1)) * pace;
        pictures++;
        return at(pictureAt);
    }

    /** Moves on to a moment, in seconds from the start. */
    public Frame at(double until) {
        while (time < until) step(Math.min(0.004, until - time));
        return renderer.render(world, (long) (until * 1e9));
    }

    public void swipe(Action a) {
        if (a == Action.NONE) return;
        if (random.nextDouble() < lost) {
            log.add(String.format("%.2f %s lost", time, a));
            return;
        }
        pending = a;
        pendingAt = time + latency;
    }

    /** Where the runner really is, or is going to. */
    public int lane() { return lane; }

    /** Pushes the runner over, as some things on the road do. */
    public void push(int side) {
        fromX = world.runnerX;
        lane = Math.max(-1, Math.min(1, lane + side));
        moveAt = time;
    }

    private void step(double dt) {
        time += dt;
        speed += faster * dt;
        if (pending != Action.NONE && time >= pendingAt) {
            if (pending == Action.LEFT || pending == Action.RIGHT) {
                int to = Math.max(-1, Math.min(1, lane + (pending == Action.LEFT ? -1 : 1)));
                if (to != lane) {
                    fromX = world.runnerX;
                    lane = to;
                    moveAt = time;
                    moves++;
                }
            } else if (time > jumpAt + jump && time > slideAt + slide) {
                if (pending == Action.JUMP) {
                    jumpAt = time;
                    jumps++;
                } else {
                    slideAt = time;
                    slides++;
                }
            }
            pending = Action.NONE;
        }
        double p = Math.min(1, (time - moveAt) / change), q = (time - jumpAt) / jump;
        world.runnerX = moveAt < 0 ? lane : fromX + (lane - fromX) * p * p * (3 - 2 * p);
        world.runnerY = q >= 0 && q < 1 ? 1.3 * 4 * q * (1 - q) : 0;
        world.runnerH = time < slideAt + slide ? 0.6 : 1.3;
        world.cameraX += (follow * world.runnerX - world.cameraX) * Math.min(1, dt / 0.05);
        double before = world.runnerZ;
        world.runnerZ += speed * dt;
        for (int i = world.boxes.size() - 1; i >= 0; i--) {
            Box b = world.boxes.get(i);
            if (b.z2 < world.runnerZ - 6) {
                world.boxes.remove(i);
                continue;
            }
            if (b.hit || !b.solid() || b.z1 > world.runnerZ || b.z2 < before) continue;
            if (world.runnerX + 0.2 < b.x1 || world.runnerX - 0.2 > b.x2) continue;
            if (world.runnerY >= b.y2 * 0.8 || world.runnerY + world.runnerH <= b.y1) continue;
            b.hit = true;
            crashes++;
            log.add(String.format("%.2f CRASH %s lane %d x %.2f y %.2f", time, b.kind, lane, world.runnerX, world.runnerY));
        }
        while (!bare && nextRow < world.runnerZ + 30) build();
    }

    private int colour() {
        for (;;) {
            int c = World.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256)), f = world.floorRgb, d = 0;
            for (int k = 0; k < 24; k += 8) d += Math.abs((c >> k & 255) - (f >> k & 255));
            if (d > 180) return c;
        }
    }

    private void tall(int l, double z, double length) {
        world.add(Box.Kind.TALL, l - 0.43, l + 0.43, 0, 1.4 + 0.5 * random.nextDouble(), z, z + length, colour(), 0.3 * random.nextDouble());
    }

    private void low(int from, int to, double z, int c) { world.add(Box.Kind.LOW, from - 0.45, to + 0.45, 0, 0.5, z, z + 0.4, c, 0.25); }

    private void bar(int from, int to, double z, int c) { world.add(Box.Kind.BAR, from - 0.5, to + 0.5, 0.85, 1.1, z, z + 0.12, c, 0.2); }

    private void build() {
        double z = nextRow;
        int l = random.nextInt(3) - 1, kind = random.nextInt(100), c = colour();
        rows++;
        if (kind < 28) tall(l, z, 1);
        else if (kind < 50) for (int i = -1; i <= 1; i++) { if (i != l) tall(i, z, 1); }
        else if (kind < 62) low(-1, 1, z, c);
        else if (kind < 74) bar(-1, 1, z, c);
        else if (kind < 86) {
            for (int i = -1; i <= 1; i++) if (i != l) tall(i, z, 1);
            if (random.nextBoolean()) low(l, l, z, c); else bar(l, l, z, c);
        } else if (kind < 94) low(l, l, z, c);
        else tall(l, z, 6);
        double gap = (1.0 + 0.6 * random.nextDouble()) * speed;
        if (random.nextInt(3) == 0) {
            int b = random.nextInt(3) - 1;
            for (int i = 0; i < 8; i++) world.add(Box.Kind.BANANA, b - 0.14, b + 0.14, 0.3, 0.6, z + 1.5 + i * 0.9, z + 1.6 + i * 0.9, 0xe6aa28, 0.2);
        }
        if (random.nextInt(9) == 0) world.pad(l - 0.48, l + 0.48, z + 0.3 * gap, z + 0.8 * gap, 0x18302c, 0x90c0a0, 3);
        nextRow += gap;
    }
}
