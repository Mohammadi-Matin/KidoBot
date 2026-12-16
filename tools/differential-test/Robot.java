import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.*;
public class Robot {
    public static BufferedImage image;
    public static int frames = 0, maxFrames = 0;
    public static Random rnd;
    public static Runnable sceneUpdater;
    public static List<long[]> frameLog = new ArrayList<>();   // {frameIndex, simTime}
    public static List<long[]> keyLog = new ArrayList<>();     // {simTime, keyCode}
    public Robot() {}
    public BufferedImage createScreenCapture(Rectangle r) {
        if (frames >= maxFrames) throw new StopSim();
        SimClock.ms += 1 + rnd.nextInt(60);           // capture takes 1..60 ms
        sceneUpdater.run();
        frameLog.add(new long[]{frames, SimClock.ms});
        frames++;
        return image;
    }
    public void keyPress(int k) { keyLog.add(new long[]{SimClock.ms, k}); }
    public void keyRelease(int k) {}
}
