package app.karatekido.bot.core;

import static app.karatekido.bot.core.OriginalConstants.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Look-ahead for the tree: reads the branches high up (where chopped, flying logs never reach),
 * remembers which side each upcoming segment has a branch on, and tells the bot which side to
 * chop from when each segment arrives, instead of trusting the danger window right next to the
 * player where flying debris causes false alarms.
 *
 * <p>Vocabulary: "slot 0" is the segment at the original danger window, i.e. the one the NEXT tap
 * will chop; slot j is j segments higher. Segments are addressed by <i>tap index</i>: the segment
 * the n-th tap chops. An observation made after {@code T} taps that sees a branch in slot j
 * describes tap index {@code T + j}. Labels: bit 1 = branch on the left lane, bit 2 = right lane.
 *
 * <p>Everything is measured, not assumed: the segment height is derived from how far the branches
 * move per tap, the vertical phase from where they rest, and a possible constant visibility lag from
 * comparing the memory with the original danger window during the warm-up taps.
 */
public final class TreePlanner {
    public static final int UNKNOWN = -1;
    public static final double DANGER_CENTER_Y = 602.5; // middle of the original window y=583..622
    public static final double DEFAULT_SEG = 75.0;      // starting guess (= lane distance 74 + margin)
    public static final int J_CLEAN = 2;                // first slot considered free of flying debris
    public static final int J_MAX = 5;                  // highest slot read
    public static final int WARMUP_TAPS = 6;
    public static final long SETTLE_MS = 100;           // tap effect fully visible after this
    public static final long LONG_SETTLE_MS = 200;      // ... always settled after this

    public static final class Plan {
        public final int side;
        public final boolean fast;

        Plan(int side, boolean fast) {
            this.side = side;
            this.fast = fast;
        }
    }

    private final KarateKidoLogic wood;

    private long tapCount;
    private long lastTapAt = Long.MIN_VALUE / 4;

    private double seg = DEFAULT_SEG;
    private boolean segLocked;
    private final double[] segSamples = new double[12];
    private int segSampleCount;
    private double phase;
    private boolean phaseLocked;

    private List<double[]> prevRuns;
    private List<double[]> refRuns;
    private long refTap = -1;
    private long lastAcceptedAt = Long.MIN_VALUE / 4;

    private final long[] stamp = new long[128];
    private final int[][] votes = new int[128][3];

    private boolean offsetKnown;
    private int offset;
    private final int[] score = new int[4]; // offsets -2..+1
    private int informativeSamples;
    private long calibrationStartTap;
    private int conflictLevel;
    private int resets;
    private int shifts;

    public TreePlanner(KarateKidoLogic woodMatcher) {
        this.wood = woodMatcher;
        Arrays.fill(stamp, Long.MIN_VALUE);
    }

    /** Forget everything (new run). */
    public void reset() {
        tapCount = 0;
        lastTapAt = Long.MIN_VALUE / 4;
        seg = DEFAULT_SEG;
        segLocked = false;
        segSampleCount = 0;
        phase = 0;
        phaseLocked = false;
        prevRuns = null;
        refRuns = null;
        refTap = -1;
        lastAcceptedAt = Long.MIN_VALUE / 4;
        resets = 0;
        shifts = 0;
        clearMemoryAndCalibration(true);
    }

    private void clearMemoryAndCalibration(boolean restartWarmup) {
        Arrays.fill(stamp, Long.MIN_VALUE);
        for (int[] v : votes) {
            Arrays.fill(v, 0);
        }
        offsetKnown = false;
        offset = 0;
        Arrays.fill(score, 0);
        informativeSamples = 0;
        if (restartWarmup) {
            calibrationStartTap = tapCount;
        }
        conflictLevel = 0;
    }

    public void onTap(long nowMs) {
        tapCount++;
        lastTapAt = nowMs;
        if (!offsetKnown && segLocked) {
            maybeFinishCalibration();
        }
    }

    // ---- perception -------------------------------------------------------------------

    private int bandTop() {
        return (int) Math.floor(DANGER_CENTER_Y - (J_MAX + 0.9) * seg);
    }

    private int bandBottom() {
        return (int) Math.ceil(DANGER_CENTER_Y - (J_CLEAN - 0.9) * seg);
    }

    /** Reference y range scanned for branches (for the calibration overlay). */
    public static int[] defaultBand() {
        return new int[]{(int) Math.floor(DANGER_CENTER_Y - (J_MAX + 0.9) * DEFAULT_SEG),
                (int) Math.ceil(DANGER_CENTER_Y - (J_CLEAN - 0.9) * DEFAULT_SEG)};
    }

    /** Branch runs {lane, centreY} on both lane columns inside the clean band. */
    private List<double[]> scanRuns(PixelSource px) {
        final List<double[]> out = new ArrayList<>();
        final int top = bandTop();
        final int bottom = bandBottom();
        final double minLen = 0.08 * seg;
        final double maxLen = 0.38 * seg; // flying logs give much longer runs than a branch
        for (int lane = 0; lane < 2; lane++) {
            final int x = lane == 0 ? LEFT_COLUMN_X : RIGHT_COLUMN_X;
            int start = -1;
            int last = -1;
            for (int y = top; y <= bottom + 3; y++) {
                final boolean w = y <= bottom && wood.isWood(px.getRgb(x, y));
                if (w) {
                    if (start < 0) {
                        start = y;
                    }
                    last = y;
                } else if (start >= 0 && y - last > 2) {
                    final int len = last - start + 1;
                    final boolean clipped = start <= top || last >= bottom;
                    if (!clipped && len >= minLen && len <= maxLen) {
                        out.add(new double[]{lane, (start + last) / 2.0});
                    }
                    start = -1;
                }
            }
        }
        return out;
    }

    private static boolean sameRuns(List<double[]> a, List<double[]> b) {
        if (a == null || b == null || a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (a.get(i)[0] != b.get(i)[0] || Math.abs(a.get(i)[1] - b.get(i)[1]) > 2.5) {
                return false;
            }
        }
        return true;
    }

    private static double wrap(double v) {
        return v - Math.rint(v);
    }

    /**
     * Feed a FRESH frame. Returns true if the frame was a settled, consistent observation that
     * has been added to the memory.
     */
    public boolean observe(PixelSource px, long nowMs) {
        final List<double[]> runs = scanRuns(px);
        final boolean same = sameRuns(runs, prevRuns);
        prevRuns = runs;

        final long since = nowMs - lastTapAt;
        final boolean settled = tapCount == 0 || since >= LONG_SETTLE_MS || (since >= SETTLE_MS && same);
        if (!settled) {
            return false;
        }

        // 1. learn the segment height from how far branches moved between settled frames
        if (refRuns != null) {
            final long between = tapCount - refTap;
            if (between >= 1 && between <= 2) {
                measureSegment(refRuns, runs, (int) between);
            }
        }
        if (refRuns == null || tapCount - refTap >= 1) {
            refRuns = runs;
            refTap = tapCount;
        }
        if (!segLocked) {
            return false;
        }

        // 2. vertical phase of the resting branches
        if (!runs.isEmpty()) {
            final double first = wrap((DANGER_CENTER_Y - runs.get(0)[1]) / seg);
            final double ref = phaseLocked ? phase : first;
            double sum = 0;
            for (double[] r : runs) {
                sum += wrap(wrap((DANGER_CENTER_Y - r[1]) / seg) - ref);
            }
            final double mean = ref + sum / runs.size();
            for (double[] r : runs) {
                if (Math.abs(wrap(wrap((DANGER_CENTER_Y - r[1]) / seg) - mean)) > 0.25) {
                    return false; // runs do not sit on one lattice: debris or mid-animation
                }
            }
            phase = phaseLocked ? 0.8 * phase + 0.2 * wrap(mean) : wrap(mean);
            phaseLocked = true;
        }

        // 3. label slots J_CLEAN..J_MAX
        final int[] bits = new int[J_MAX + 1];
        for (double[] r : runs) {
            final int slot = (int) Math.rint((DANGER_CENTER_Y - r[1]) / seg - phase);
            if (slot >= J_CLEAN && slot <= J_MAX) {
                bits[slot] |= (r[0] == 0 ? 1 : 2);
            }
        }

        // 4. consistency with what we remembered. A dropped (or doubled) tap shows up as the frame
        //    matching the memory shifted by whole chops: correct the count instead of giving up.
        int[] now0 = evaluate(bits, 0);
        if (now0[1] >= 1) {
            int shift = 0;
            int candidates = 0;
            for (int d : new int[]{-1, 1, -2, 2}) {
                final int[] c = evaluate(bits, d);
                if (c[1] == 0 && c[2] >= 1) {
                    shift = d;
                    candidates++;
                }
            }
            if (candidates == 1) {
                tapCount += shift;
                shifts++;
                now0 = evaluate(bits, 0);
            }
        }
        if (now0[1] >= 2 && now0[1] > now0[0]) {
            conflictLevel += 2;
        } else if (conflictLevel > 0) {
            conflictLevel--;
        }
        if (conflictLevel >= 6) {
            resets++;
            clearMemoryAndCalibration(true) ; // lost alignment: fall back to the original logic and re-learn
            return false;
        }
        for (int j = J_CLEAN; j <= J_MAX; j++) {
            if (bits[j] != 3) {
                vote(tapCount + j, bits[j]);
            }
        }
        lastAcceptedAt = nowMs;
        return true;
    }

    /** @return {matches, mismatches, matched non-empty labels} of the observation against memory shifted by d. */
    private int[] evaluate(int[] bits, int d) {
        int matches = 0;
        int mismatches = 0;
        int informative = 0;
        for (int j = J_CLEAN; j <= J_MAX; j++) {
            if (bits[j] == 3) {
                continue;
            }
            final int known = label(tapCount + d + j, 2);
            if (known == UNKNOWN) {
                continue;
            }
            if (known == bits[j]) {
                matches++;
                if (bits[j] != 0) {
                    informative++;
                }
            } else {
                mismatches++;
            }
        }
        return new int[]{matches, mismatches, informative};
    }

    private void measureSegment(List<double[]> prev, List<double[]> cur, int taps) {
        final double expect = seg * taps;
        for (double[] c : cur) {
            double best = Double.NaN;
            for (double[] p : prev) {
                if (p[0] != c[0]) {
                    continue;
                }
                final double d = c[1] - p[1];
                if (d >= 0.6 * expect && d <= 1.5 * expect
                        && (Double.isNaN(best) || Math.abs(d - expect) < Math.abs(best - expect))) {
                    best = d;
                }
            }
            if (!Double.isNaN(best)) {
                segSamples[segSampleCount % segSamples.length] = best / taps;
                segSampleCount++;
            }
        }
        if (!segLocked && segSampleCount >= 4) {
            final int n = Math.min(segSampleCount, segSamples.length);
            final double[] sorted = Arrays.copyOf(segSamples, n);
            Arrays.sort(sorted);
            final double median = sorted[n / 2];
            if (sorted[n - 1] - sorted[0] <= 0.12 * median && median >= 40 && median <= 130) {
                seg = median;
                segLocked = true;
                clearMemoryAndCalibration(false); // earlier labels used a guessed height; warm-up keeps counting
            }
        }
    }

    // ---- memory ------------------------------------------------------------------------

    private void vote(long key, int lab) {
        final int i = (int) (key & 127);
        if (stamp[i] != key) {
            stamp[i] = key;
            Arrays.fill(votes[i], 0);
        }
        votes[i][lab]++;
    }

    /** Majority label for a tap index, or UNKNOWN (too few votes / tie). */
    private int label(long key, int minVotes) {
        final int i = (int) (key & 127);
        if (stamp[i] != key) {
            return UNKNOWN;
        }
        final int[] v = votes[i];
        final int total = v[0] + v[1] + v[2];
        if (total < minVotes) {
            return UNKNOWN;
        }
        int best = 0;
        for (int k = 1; k < 3; k++) {
            if (v[k] > v[best]) {
                best = k;
            }
        }
        for (int k = 0; k < 3; k++) {
            if (k != best && v[k] == v[best]) {
                return UNKNOWN;
            }
        }
        return best;
    }

    // ---- warm-up calibration against the original danger window ------------------------------

    /**
     * During the reactive warm-up taps: compare what the original danger window sees at slot 0
     * (bits: 1 left, 2 right) with the memory for a few candidate alignments. The right alignment
     * absorbs any constant visibility lag.
     */
    public void calibrate(int dangerBits, long nowMs) {
        if (offsetKnown || !segLocked || nowMs - lastAcceptedAt > 40) {
            return;
        }
        boolean informative = false;
        for (int o = -2; o <= 1; o++) {
            final int lab = label(tapCount + o, 1);
            if (lab == UNKNOWN) {
                continue;
            }
            if (dangerBits != 0) {
                score[o + 2] += (lab == dangerBits) ? 3 : -1;
                informative = true;
            } else {
                score[o + 2] += (lab == 0) ? 1 : -2;
            }
        }
        if (informative) {
            informativeSamples++;
        }
    }

    private void maybeFinishCalibration() {
        final long taps = tapCount - calibrationStartTap;
        if (taps < WARMUP_TAPS || informativeSamples < 2) {
            if (taps > 40) { // no usable evidence: start over rather than guess
                Arrays.fill(score, 0);
                informativeSamples = 0;
                calibrationStartTap = tapCount;
            }
            return;
        }
        int best = 0;
        for (int i = 1; i < score.length; i++) {
            if (score[i] > score[best]) {
                best = i;
            }
        }
        int second = Integer.MIN_VALUE;
        for (int i = 0; i < score.length; i++) {
            if (i != best && score[i] > second) {
                second = score[i];
            }
        }
        if (score[best] - second >= 3) {
            offset = best - 2;
            offsetKnown = true;
        } else if (taps > 40) {
            Arrays.fill(score, 0);
            informativeSamples = 0;
            calibrationStartTap = tapCount;
        }
    }

    // ---- planning ----------------------------------------------------------------------

    private int labelAhead(int k) {
        return label(tapCount + offset + k, 1);
    }

    public boolean ready() {
        if (!segLocked || !offsetKnown) {
            return false;
        }
        final int l0 = labelAhead(0);
        return l0 != UNKNOWN && l0 != 3;
    }

    private static boolean endangers(int side, int lab) {
        return (side == SIDE_LEFT && (lab & 1) != 0) || (side == SIDE_RIGHT && (lab & 2) != 0);
    }

    /** Side to chop from for the next tap, and whether the next two segments are clear (fast). */
    public Plan plan(int currentSide) {
        final int l0 = labelAhead(0);
        // Preferred: stand on the safe side of the nearest branch arriving within two taps.
        int side = currentSide;
        for (int k = 1; k <= 2; k++) {
            final int l = labelAhead(k);
            if (l == UNKNOWN) {
                break;
            }
            if (l == 1 || l == 2) {
                side = (l == 1) ? SIDE_RIGHT : SIDE_LEFT;
                break;
            }
        }
        // Hard rule, applied last so it always wins: never chop from the side of the arriving branch.
        if (endangers(side, l0)) {
            side = 1 - side;
        }
        final int l1 = labelAhead(1);
        final int l2 = labelAhead(2);
        final boolean fast = l1 != UNKNOWN && l2 != UNKNOWN && !endangers(side, l1) && !endangers(side, l2);
        return new Plan(side, fast);
    }

    // ---- diagnostics ---------------------------------------------------------------------

    public double segmentHeight() {
        return seg;
    }

    public boolean isSegmentLocked() {
        return segLocked;
    }

    public int resyncCount() {
        return resets;
    }

    /** Times the chop count was corrected after a dropped/doubled tap. */
    public int shiftCount() {
        return shifts;
    }

    public String describe() {
        if (!segLocked) {
            return "learning tree size (" + Math.min(segSampleCount, 4) + "/4)";
        }
        if (!offsetKnown) {
            return "warm-up " + Math.min(tapCount - calibrationStartTap, WARMUP_TAPS) + "/" + WARMUP_TAPS;
        }
        final StringBuilder sb = new StringBuilder("PREDICTIVE next: ");
        for (int k = 0; k < 6; k++) {
            final int l = labelAhead(k);
            sb.append(l == UNKNOWN ? '?' : l == 0 ? '.' : l == 1 ? 'L' : l == 2 ? 'R' : 'X');
        }
        return sb.toString();
    }
}
