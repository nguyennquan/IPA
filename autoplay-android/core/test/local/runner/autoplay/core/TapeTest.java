package local.runner.autoplay.core;

import static org.junit.Assert.*;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.junit.Test;

public class TapeTest {
    static Map<String, byte[]> read(Tape t, String info) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        t.write(out, info);
        Map<String, byte[]> files = new LinkedHashMap<String, byte[]>();
        ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(out.toByteArray()));
        for (ZipEntry e; (e = in.getNextEntry()) != null; ) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            for (int c; (c = in.read()) >= 0; ) b.write(c);
            files.put(e.getName(), b.toByteArray());
        }
        return files;
    }

    @Test public void writesPicturesAndThoughts() throws Exception {
        Tape t = new Tape(30, 1 << 20);
        for (int i = 0; i < 5; i++) t.add(100 + i / 30.0, new byte[] {(byte) i, 7}, "line " + i);
        Map<String, byte[]> f = read(t, "horizon=0.3");
        assertEquals("horizon=0.3", new String(f.get("info.txt"), "UTF-8"));
        assertArrayEquals(new byte[] {3, 7}, f.get("00003.jpg"));
        String[] log = new String(f.get("log.csv"), "UTF-8").split("\n");
        assertEquals(5, log.length);
        assertEquals("3,100.100,line 3", log[3]);
    }

    @Test public void forgetsWhatIsOlderThanItsLength() throws Exception {
        Tape t = new Tape(2, 1 << 20);
        for (int i = 0; i < 300; i++) t.add(i / 30.0, new byte[10], "x");
        assertEquals(61, t.size(), 2);
    }

    @Test public void neverHoldsMoreBytesThanAllowed() throws Exception {
        Tape t = new Tape(1000, 5000);
        for (int i = 0; i < 300; i++) t.add(i / 30.0, new byte[100], "x");
        assertTrue(t.size() <= 50 && t.size() > 40);
    }

    /** A thought without a picture is kept too: pictures may be dropped when the phone is busy. */
    @Test public void picturesMayBeMissing() throws Exception {
        Tape t = new Tape(30, 1 << 20);
        t.add(1, null, "a");
        t.add(2, new byte[] {1}, "b");
        Map<String, byte[]> f = read(t, "");
        assertEquals(new HashSet<String>(Arrays.asList("info.txt", "log.csv", "00001.jpg")), f.keySet());
    }

    @Test public void clearForgetsEverything() {
        Tape t = new Tape(30, 1 << 20);
        t.add(1, new byte[9], "a");
        t.clear();
        assertEquals(0, t.size());
    }
}
