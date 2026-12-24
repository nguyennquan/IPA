import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;
import local.runner.autoplay.core.*;

/**
 * Runs the autopilot again on the pictures of a saved tape, on a desktop.
 *   java -cp build/core:build/tools Replay tape.zip [out-folder] [name=value ...]
 * Names are those in info.txt. The road does not react, so only what is seen can be judged, not the whole play.
 */
public final class Replay {
    static double number(Properties p, String name) { return Double.parseDouble(p.getProperty(name)); }

    public static void main(String[] args) throws Exception {
        Properties info = new Properties();
        List<String[]> log = new ArrayList<String[]>();
        List<Frame> frames = new ArrayList<Frame>();
        List<Integer> at = new ArrayList<Integer>();
        try (ZipFile z = new ZipFile(args[0])) {
            info.load(z.getInputStream(z.getEntry("info.txt")));
            java.util.Scanner s = new java.util.Scanner(z.getInputStream(z.getEntry("log.csv")), "UTF-8");
            while (s.hasNextLine()) log.add(s.nextLine().split(",", 3));
            for (int i = 0; i < log.size(); i++) {
                java.util.zip.ZipEntry e = log.get(i)[0].matches("\\d+") ? z.getEntry(String.format("%05d.jpg", Integer.parseInt(log.get(i)[0]))) : null;
                if (e == null) continue;
                BufferedImage b = ImageIO.read(z.getInputStream(e));
                Frame f = new Frame(Math.min(b.getWidth(), Integer.parseInt(info.getProperty("picture", "" + b.getWidth()))), b.getHeight());
                for (int y = 0, k = 0; y < f.h; y++) for (int x = 0; x < f.w; x++, k++) { int c = b.getRGB(x, y); f.set(k, c >> 16 & 255, c >> 8 & 255, c & 255); }
                f.tNanos = (long) (Double.parseDouble(log.get(i)[1]) * 1e9);
                frames.add(f);
                at.add(i);
            }
        }
        File out = args.length > 1 && !args[1].contains("=") ? new File(args[1]) : null;
        for (String a : args) if (a.contains("=")) info.setProperty(a.substring(0, a.indexOf('=')), a.substring(a.indexOf('=') + 1));
        System.out.println(info);
        RoadGeometry g = new RoadGeometry();
        g.horizon = number(info, "horizon"); g.feet = number(info, "feet"); g.lane = number(info, "lane"); g.center = number(info, "center");
        Settings set = new Settings();
        set.latency = number(info, "latency"); set.confirm = Double.parseDouble(info.getProperty("confirm", "" + set.confirm)); set.follow = number(info, "follow"); set.jumpLead = number(info, "jumpLead"); set.slideLead = number(info, "slideLead");
        double gap = frames.size() < 2 ? 0 : (frames.get(frames.size() - 1).tNanos - frames.get(0).tNanos) / 1e9 / (frames.size() - 1);
        System.out.printf(Locale.US, "%d lines, %d pictures, %.0f ms apart%n", log.size(), frames.size(), gap * 1000);

        HorizonFinder h = new HorizonFinder(-0.4, 0.9);
        int pairs = 0;
        for (int i = 0, last = -99; i < frames.size() && pairs < 20; i++) {
            if (last >= 0 && frames.get(i).tNanos - frames.get(last).tNanos < 500000000L) continue;
            for (int k = i + 1; k < frames.size(); k++) {
                long d = frames.get(k).tNanos - frames.get(i).tNanos;
                if (d < 84000000L) continue;
                if (d < 135000000L) { h.add(frames.get(i), frames.get(k)); pairs++; last = i; }
                break;
            }
        }
        System.out.printf(Locale.US, "horizon from %d pairs: ready=%b %.3f (fitted %.3f)%n", pairs, h.ready(), h.ready() ? h.horizon() : Double.NaN, g.horizon);

        Autopilot p = new Autopilot(g, set, number(info, "rate"));
        for (int i = 0; i < frames.size(); i++) {
            Frame f = frames.get(i);
            p.onFrame(f);
            String then = log.get(at.get(i))[2], now = p.trace();
            System.out.printf(Locale.US, "%05d %8.3f then %s%n                now  %s%n", Integer.parseInt(log.get(at.get(i))[0]), f.tNanos / 1e9, then, now);
            if (out != null) {
                out.mkdirs();
                BufferedImage b = new BufferedImage(f.w, f.h, BufferedImage.TYPE_INT_RGB);
                for (int k = 0; k < f.w * f.h; k++) b.setRGB(k % f.w, k / f.w, f.rgb(k));
                ImageIO.write(b, "png", new File(out, log.get(at.get(i))[0] + ".png"));
            }
        }
    }
}
