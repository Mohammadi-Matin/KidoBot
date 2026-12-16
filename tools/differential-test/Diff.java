import java.awt.image.BufferedImage;
import java.awt.event.KeyEvent;
import java.io.*;
import java.util.*;
import app.karatekido.bot.core.*;

public class Diff {
    static final int WOOD = (163<<16)|(90<<8)|47, MARKER = (44<<16)|(55<<8)|64;
    static final int[] COLS = {920, 994};

    public static void main(String[] a) throws Exception {
        PrintStream realOut = System.out;
        long totalTaps = 0, totalSwitchesApprox = 0;
        for (int seed = 1; seed <= 300; seed++) {
            System.setOut(new PrintStream(new ByteArrayOutputStream()));  // silence original's println
            BufferedImage img = new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_RGB);
            final Random sr = new Random(seed * 7919L);
            Robot.rnd = new Random(seed);
            Robot.image = img; Robot.frames = 0; Robot.maxFrames = 2000;
            Robot.frameLog.clear(); Robot.keyLog.clear();
            SimClock.ms = 1_000_000 + seed * 1000L;
            final long startMs = SimClock.ms;
            final List<int[][]> scenes = new ArrayList<>();   // per frame: wood runs + marker, recorded for replay
            // Scene generator: sticky random wood runs on both columns, marker mostly on.
            final int[][] runs = new int[2][2];               // per column: {yStart, len}
            Robot.sceneUpdater = () -> {
                // clear region
                for (int c = 0; c < 2; c++) for (int y = 380; y < 720; y++) img.setRGB(COLS[c], y, 0);
                for (int c = 0; c < 2; c++) {
                    if (sr.nextInt(4) == 0) { // change the run now and then
                        if (sr.nextInt(3) == 0) { runs[c][0] = 0; runs[c][1] = 0; }
                        else { runs[c][0] = 380 + sr.nextInt(300); runs[c][1] = 1 + sr.nextInt(60); }
                    }
                    for (int y = runs[c][0]; y < runs[c][0] + runs[c][1] && y < 720; y++) img.setRGB(COLS[c], y, WOOD);
                }
                img.setRGB(1000, 133, sr.nextInt(12) == 0 ? 0x123456 : MARKER);
                // record the scene as a copy for replay on the port
                int[][] snap = new int[2][];
                int[] col0 = new int[340], col1 = new int[340];
                for (int y = 380; y < 720; y++) { col0[y-380] = img.getRGB(920, y); col1[y-380] = img.getRGB(994, y); }
                snap[0] = col0; snap[1] = col1;
                scenes.add(new int[][]{col0, col1, {img.getRGB(1000,133)}});
            };
            try { OriginalBot.main(new String[0]); } catch (StopSim e) { /* done */ }
            System.setOut(realOut);

            // Replay the SAME frames at the SAME simulated times through the port.
            KarateKidoLogic logic = new KarateKidoLogic(0);
            logic.reset(startMs);
            List<long[]> portTaps = new ArrayList<>();
            for (int i = 0; i < scenes.size(); i++) {
                final int[][] s = scenes.get(i);
                PixelSource px = (x, y) -> {
                    if (x == 1000 && y == 133) return s[2][0];
                    if (y >= 380 && y < 720) { if (x == 920) return s[0][y-380]; if (x == 994) return s[1][y-380]; }
                    return 0;
                };
                long now = Robot.frameLog.get(i)[1];
                KarateKidoLogic.Decision d = logic.step(px, now);
                if (d.action == KarateKidoLogic.Action.TAP_LEFT)  portTaps.add(new long[]{now, KeyEvent.VK_LEFT});
                if (d.action == KarateKidoLogic.Action.TAP_RIGHT) portTaps.add(new long[]{now, KeyEvent.VK_RIGHT});
            }
            List<long[]> orig = Robot.keyLog;
            boolean same = orig.size() == portTaps.size();
            for (int i = 0; same && i < orig.size(); i++)
                same = orig.get(i)[0] == portTaps.get(i)[0] && orig.get(i)[1] == portTaps.get(i)[1];
            totalTaps += orig.size();
            if (!same) {
                int i = 0; while (i < Math.min(orig.size(), portTaps.size()) && orig.get(i)[0]==portTaps.get(i)[0] && orig.get(i)[1]==portTaps.get(i)[1]) i++;
                System.out.println("MISMATCH seed=" + seed + " origTaps=" + orig.size() + " portTaps=" + portTaps.size()
                    + " firstDiffAt=" + i
                    + (i < orig.size() ? " orig=(" + (orig.get(i)[0]-startMs) + "," + orig.get(i)[1] + ")" : "")
                    + (i < portTaps.size() ? " port=(" + (portTaps.get(i)[0]-startMs) + "," + portTaps.get(i)[1] + ")" : ""));
                System.exit(1);
            }
        }
        System.out.println("IDENTICAL on 300 random runs x 2000 frames; total taps compared = " + totalTaps);
    }
}
