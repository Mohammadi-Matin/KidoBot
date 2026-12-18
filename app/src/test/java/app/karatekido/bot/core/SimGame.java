package app.karatekido.bot.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Small model of Karate Kido in the 1920x1080 reference frame: a tree of segments with branches on
 * the left/right lane, a chop animation, tap latency, occasionally dropped taps, and flying logs
 * that cross the sensor columns near the player (the problem the planner must survive).
 */
final class SimGame {
    static final double Y_D = TreePlanner.DANGER_CENTER_Y;
    static final int WOOD = (163 << 16) | (90 << 8) | 47;
    static final int MARKER = (44 << 16) | (55 << 8) | 64;
    static final int[] LANE_X = {OriginalConstants.LEFT_COLUMN_X, OriginalConstants.RIGHT_COLUMN_X};

    static final class Params {
        double seg = 75;
        double branchOffset = 9;       // branch centre vs slot centre (px)
        double branchThickness = 14;
        long animMs = 40;
        long tapLatencyMs = 20;
        double dropTapProb = 0.02;
        double debrisProb = 0.1;       // chance a chop throws logs across the lanes
        double debrisHighProb = 0.04;  // chance a piece flies up into slot 2
    }

    private static final class Debris {
        long until;
        int x0, x1;
        double y0, y1;
    }

    private final Params p;
    private final Random rnd;
    final int[] labels = new int[14]; // index = slot, 0 = next tap's segment
    int side = 0;
    boolean dead;
    long chops;
    private long lastChopAt = -100000;
    private final List<Debris> debris = new ArrayList<>();
    private final List<long[]> pendingTaps = new ArrayList<>(); // {effectTime, side}

    SimGame(Params p, long seed) {
        this.p = p;
        this.rnd = new Random(seed);
        for (int i = 0; i < labels.length; i++) {
            labels[i] = i < 2 ? 0 : spawn(i > 0 ? labels[i - 1] : 0);
        }
    }

    /** As in the real game (screenshot: branches exactly 2 segments apart) a branch never touches another. */
    private int spawn(int below) {
        if (below != 0) {
            return 0;
        }
        final double r = rnd.nextDouble();
        return r < 0.5 ? 0 : r < 0.75 ? 1 : 2;
    }

    void scheduleTap(long now, int tapSide) {
        pendingTaps.add(new long[]{now + p.tapLatencyMs, tapSide});
    }

    void advance(long now) {
        for (int i = 0; i < pendingTaps.size(); i++) {
            final long[] t = pendingTaps.get(i);
            if (t[0] <= now) {
                pendingTaps.remove(i--);
                if (rnd.nextDouble() < p.dropTapProb) {
                    continue; // the game ignored this tap
                }
                applyTap(now, (int) t[1]);
            }
        }
        debris.removeIf(d -> d.until < now);
    }

    private void applyTap(long now, int tapSide) {
        if (dead) {
            return;
        }
        final int l0 = labels[0];
        if ((tapSide == 0 && (l0 & 1) != 0) || (tapSide == 1 && (l0 & 2) != 0)) {
            dead = true;
            return;
        }
        side = tapSide;
        System.arraycopy(labels, 1, labels, 0, labels.length - 1);
        labels[labels.length - 1] = spawn(labels[labels.length - 2]);
        chops++;
        lastChopAt = now;
        if (rnd.nextDouble() < p.debrisProb) {
            final int n = 1 + rnd.nextInt(4);
            for (int i = 0; i < n; i++) {
                final Debris d = new Debris();
                d.until = now + 80 + rnd.nextInt(200);
                final int lane = rnd.nextInt(2);
                d.x0 = LANE_X[lane] - 5 - rnd.nextInt(40);
                d.x1 = LANE_X[lane] + 5 + rnd.nextInt(40);
                final double len = 50 + rnd.nextInt(30);
                final double top = rnd.nextDouble() < p.debrisHighProb
                        ? Y_D - 2.3 * p.seg + rnd.nextInt(30)
                        : Y_D - 1.4 * p.seg + rnd.nextDouble() * (1.4 * p.seg + 60);
                d.y0 = top;
                d.y1 = top + len;
                debris.add(d);
            }
        }
    }

    /** Frozen copy of what is on screen at time {@code now}. */
    PixelSource snapshot(long now) {
        final int[] lab = labels.clone();
        final double off = Math.max(0.0, 1.0 - (now - lastChopAt) / (double) p.animMs);
        final List<Debris> dbr = new ArrayList<>(debris);
        final boolean alive = !dead;
        return (x, y) -> {
            if (x == OriginalConstants.VALID_X && y == OriginalConstants.VALID_Y) {
                return alive ? MARKER : 0;
            }
            int lane = -1;
            if (x == LANE_X[0]) {
                lane = 0;
            } else if (x == LANE_X[1]) {
                lane = 1;
            }
            if (lane < 0) {
                return 0x336699;
            }
            for (Debris d : dbr) {
                if (x >= d.x0 && x <= d.x1 && y >= d.y0 && y <= d.y1 && d.until >= now) {
                    return WOOD;
                }
            }
            if (y < Y_D - 5.9 * p.seg) {
                return 0x336699; // HUD / timer bar hides the top of the tree
            }
            for (int j = 0; j < 8; j++) {
                if ((lab[j] & (lane == 0 ? 1 : 2)) != 0) {
                    final double yc = Y_D - (j + off) * p.seg + p.branchOffset;
                    if (Math.abs(y - yc) <= p.branchThickness / 2) {
                        return WOOD;
                    }
                }
            }
            return 0x336699;
        };
    }
}
