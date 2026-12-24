package local.runner.autoplay.core;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * The last seconds of play for later study: small pictures and what the autopilot thought. It stays in
 * memory until somebody asks for it. Pictures come from one thread, saving may run on another.
 */
public final class Tape {
    private static final class Shot {
        int number;
        double time;
        byte[] jpeg;
        String line;
    }

    private final double seconds;
    private final int most;
    private final ArrayDeque<Shot> shots = new ArrayDeque<Shot>();
    private int next;
    private int held;

    public Tape(double seconds, int bytes) {
        this.seconds = seconds;
        most = bytes;
    }

    /** @param jpeg may be null when there was no time to pack the picture */
    public synchronized void add(double time, byte[] jpeg, String line) {
        Shot s = new Shot();
        s.number = next++;
        s.time = time;
        s.jpeg = jpeg;
        s.line = line;
        shots.add(s);
        held += size(s);
        while (!shots.isEmpty() && (held > most || shots.peek().time < time - seconds || shots.peek().time > time)) held -= size(shots.poll());
    }

    private static int size(Shot s) { return s.jpeg == null ? 0 : s.jpeg.length; }

    public synchronized int size() { return shots.size(); }

    public synchronized void clear() {
        shots.clear();
        held = 0;
    }

    private synchronized List<Shot> copy() { return new ArrayList<Shot>(shots); }

    /** Writes a zip file: info.txt, log.csv (number, time, thought) and one picture per number. */
    public void write(OutputStream out, String info) throws IOException {
        List<Shot> all = copy();
        ZipOutputStream zip = new ZipOutputStream(out);
        zip.setLevel(1);
        put(zip, "info.txt", info.getBytes("UTF-8"));
        StringBuilder log = new StringBuilder();
        for (Shot s : all) log.append(s.number).append(String.format(Locale.US, ",%.3f,", s.time)).append(s.line).append('\n');
        put(zip, "log.csv", log.toString().getBytes("UTF-8"));
        for (Shot s : all) if (s.jpeg != null) put(zip, String.format(Locale.US, "%05d.jpg", s.number), s.jpeg);
        zip.finish();
        zip.flush();
    }

    private static void put(ZipOutputStream zip, String name, byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }
}
