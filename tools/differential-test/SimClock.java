import java.time.Instant;
public class SimClock {
    public static long ms = 1_000_000;
    public static Instant now() { return Instant.ofEpochMilli(ms); }
    public static void sleep(long d) { ms += d; }
}
