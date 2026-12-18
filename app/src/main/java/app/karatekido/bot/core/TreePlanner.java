package app.karatekido.bot.core;

import static app.karatekido.bot.core.OriginalConstants.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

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
 * <p>Robustness comes from redundancy, not from trusting one reading: every segment is read in
 * slots 7..2 as it travels down and the readings vote; a frame only counts once the tree has
 * stopped moving (judged from the image itself, not from timing); and the memory is cross-checked
 * against every new frame.
 */
public final class TreePlanner {
    public static final int UNKNOWN = -1;
    public static final double DANGER_CENTER_Y = 602.5; // middle of the original window y=583..622
    public static final double DEFAULT_SEG = 75.0;      // starting guess (= lane distance 74 + margin)
    public static final int J_CLEAN = 2;                // first slot considered free of flying debris
    public static final int J_MAX = 7;                  // highest slot read (8 segments are on screen)
    /** From this slot up the HUD/timer bar may hide branches: only "branch seen" counts, never "none". */
    public static final int J_SOFT = 6;
    public static final int WARMUP_TAPS = 6;
    public static final long SETTLE_MS = 100;           // fallback when no branch is visible to watch
    public static final long LONG_SETTLE_MS = 200;      // always settled (or the tap was dropped) after this

    public static final class Plan {
        public final int side;
        public final boolean fast;

        Plan(int side, boolean fast) {
            this.side = side;
            this.fast = fast;
        }
    }

    private final KarateKidoLogic wood;
    private TraceSink sink;

    private long tapCount;
    private long tapsIssued;
    private long lastTapAt = Long.MIN_VALUE / 4;

    private double seg = DEFAULT_SEG;
    private boolean segLocked;
    private final double[] segSamples = new double[12];
    private int segSampleCount;
    private double phase;
    private boolean phaseLocked;

    // calm detection (from the image): after a tap wait until the branches moved and stopped again
    private List<double[]> prevRuns;
    private List<double[]> runsAtTap;
    private boolean awaitingEffect;
    private boolean effectSeen;
    private boolean lastFrameCalm;

    private List<double[]> refRuns;
    private long refTap = -1;
    private long lastAcceptedAt = Long.MIN_VALUE / 4;

    private final long[] stamp = new long[128];
    private final int[][] votes = new int[128][3];

    private boolean offsetKnown;
    private int offset;
    private final double[] score = new double[4]; // offsets -2..+1
    private int informativeSamples;
    private long calibrationStartTap;
    private int conflictLevel;
    private int resets;
    private int shifts;

    public TreePlanner(KarateKidoLogic woodMatcher) {
        this.wood = woodMatcher;
        Arrays.fill(stamp, Long.MIN_VALUE);
    }

    public void setTraceSink(TraceSink sink) {
        this.sink = sink;
    }

    private void event(long nowMs, String text) {
        if (sink != null) {
            sink.line(String.format(Locale.US, "E %d %s", nowMs, text));
        }
    }

    /** Forget everything (new run). */
    public void reset() {
        tapCount = 0;
        tapsIssued = 0;
        lastTapAt = Long.MIN_VALUE / 4;
        seg = DEFAULT_SEG;
        segLocked = false;
        segSampleCount = 0;
        phase = 0;
        phaseLocked = false;
        prevRuns = null;
        runsAtTap = null;
        awaitingEffect = false;
        effectSeen = false;
        lastFrameCalm = true;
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
        tapsIssued++;
        lastTapAt = nowMs;
        awaitingEffect = true;
        effectSeen = false;
        runsAtTap = prevRuns;
        if (!offsetKnown && segLocked) {
            maybeFinishCalibration(nowMs);
        }
    }

    public long lastTapAt() {
        return lastTapAt;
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
     * Calm = the tree has finished reacting to the last tap, judged from the image: its branches
     * moved (the tap took effect) and then stopped. Independent of frame rate and latency. If there
     * is nothing to watch, or nothing happened for a long time, time decides.
     */
    private boolean judgeCalm(List<double[]> runs, boolean same, long nowMs) {
        if (!awaitingEffect) {
            return true;
        }
        final long since = nowMs - lastTapAt;
        if (!effectSeen && runsAtTap != null && !sameRuns(runs, runsAtTap)) {
            effectSeen = true;
        }
        final boolean blind = (runsAtTap == null || runsAtTap.isEmpty()) && runs.isEmpty();
        final boolean calm = (effectSeen && same)
                || (blind && since >= SETTLE_MS)
                || since >= LONG_SETTLE_MS;
        if (calm) {
            awaitingEffect = false;
        }
        return calm;
    }

    /**
     * Feed a FRESH frame. Returns true if the frame was a calm, consistent observation that
     * has been added to the memory.
     */
    public boolean observe(PixelSource px, long nowMs) {
        final List<double[]> runs = scanRuns(px);
        final boolean same = sameRuns(runs, prevRuns);
        prevRuns = runs;

        lastFrameCalm = judgeCalm(runs, same, nowMs);
        if (!lastFrameCalm) {
            return false;
        }

        // 1. learn the segment height from how far branches moved between calm frames
        if (refRuns != null) {
            final long between = tapCount - refTap;
            if (between >= 1 && between <= 2) {
                measureSegment(refRuns, runs, (int) between, nowMs);
            }
        }
        if (refRuns == null || tapCount - refTap >= 1) {
            refRuns = runs;
            refTap = tapCount;
        }
        if (!segLocked) {
            return false;
        }

        // 2. vertical phase of the resting branches, from the reliable slots only
        final List<double[]> core = new ArrayList<>();
        for (double[] r : runs) {
            final double pos = (DANGER_CENTER_Y - r[1]) / seg;
            final double ref = phaseLocked ? phase : 0.0;
            if (Math.rint(pos - ref) < J_SOFT) {
                core.add(r);
            }
        }
        if (!core.isEmpty()) {
            final double first = wrap((DANGER_CENTER_Y - core.get(0)[1]) / seg);
            final double ref = phaseLocked ? phase : first;
            double sum = 0;
            for (double[] r : core) {
                sum += wrap(wrap((DANGER_CENTER_Y - r[1]) / seg) - ref);
            }
            final double mean = ref + sum / core.size();
            for (double[] r : core) {
                if (Math.abs(wrap(wrap((DANGER_CENTER_Y - r[1]) / seg) - mean)) > 0.25) {
                    return false; // runs do not sit on one lattice: debris or mid-animation
                }
            }
            phase = phaseLocked ? 0.8 * phase + 0.2 * wrap(mean) : wrap(mean);
            phaseLocked = true;
        }

        // 3. label slots J_CLEAN..J_MAX (runs off the lattice, e.g. HUD, are ignored)
        final int[] bits = new int[J_MAX + 1];
        for (double[] r : runs) {
            final double pos = (DANGER_CENTER_Y - r[1]) / seg - phase;
            final int slot = (int) Math.rint(pos);
            if (slot >= J_CLEAN && slot <= J_MAX && Math.abs(pos - slot) <= 0.25) {
                bits[slot] |= (r[0] == 0 ? 1 : 2);
            }
        }

        // 4. consistency with what we remembered. A dropped (or doubled) tap shows up as the frame
        //    matching the memory shifted by whole chops: correct the count instead of giving up.
        int[] now0 = evaluate(bits, 0);
        if (now0[1] >= 1) {
            // The tree never advances by itself, so the only way to be out of step is a tap that did
            // not happen: try one missed tap first, then two. (Forward shifts are not plausible, and
            // with a repeating branch pattern they would look just as good, so they are never tried.)
            for (int d = -1; d >= -2; d--) {
                final int[] c = evaluate(bits, d);
                if (c[1] == 0 && c[2] >= 1) {
                    tapCount += d;
                    shifts++;
                    event(nowMs, "SHIFT " + d + " (a tap was ignored by the game) -> tree index " + tapCount);
                    now0 = evaluate(bits, 0);
                    break;
                }
            }
        }
        if (now0[1] >= 2 && now0[1] > now0[0]) {
            conflictLevel += 2;
        } else if (conflictLevel > 0) {
            conflictLevel--;
        }
        if (conflictLevel >= 6) {
            resets++;
            event(nowMs, "RESET memory contradicted the screen -> back to the original logic");
            clearMemoryAndCalibration(true);
            return false;
        }
        for (int j = J_CLEAN; j <= J_MAX; j++) {
            if (bits[j] == 3 || (j >= J_SOFT && bits[j] == 0)) {
                continue; // up high only "branch seen" is evidence; "nothing" may be the HUD
            }
            vote(tapCount + j, bits[j]);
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
            if (bits[j] == 3 || (j >= J_SOFT && bits[j] == 0)) {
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

    private void measureSegment(List<double[]> prev, List<double[]> cur, int taps, long nowMs) {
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
                event(nowMs, String.format(Locale.US, "SEG locked at %.1f ref px", seg));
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

    private int votesFor(long key) {
        final int i = (int) (key & 127);
        return stamp[i] == key ? votes[i][0] + votes[i][1] + votes[i][2] : 0;
    }

    // ---- warm-up calibration against the original danger window ------------------------------

    /**
     * During the reactive warm-up taps: compare what the original danger window sees at slot 0
     * (bits: 1 left, 2 right) with the memory for a few candidate alignments. The right alignment
     * absorbs any constant visibility lag.
     */
    public void calibrate(int dangerBits, long nowMs) {
        if (!segLocked || nowMs - lastAcceptedAt > 40) {
            return;
        }
        if (offsetKnown) {
            for (int i = 0; i < score.length; i++) {
                score[i] *= 0.98; // slowly forget, so the alignment keeps being re-checked during play
            }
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
        if (offsetKnown) {
            // Self-healing: a different alignment must be clearly, repeatedly better to take over.
            int best = 0;
            for (int i = 1; i < score.length; i++) {
                if (score[i] > score[best]) {
                    best = i;
                }
            }
            final int cur = offset + 2;
            if (best != cur && score[best] - score[cur] >= 12) {
                offset = best - 2;
                event(nowMs, "RE-ALIGNED offset " + offset + " scores " + Arrays.toString(score));
            }
        }
    }

    private void maybeFinishCalibration(long nowMs) {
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
        double second = -1e9;
        for (int i = 0; i < score.length; i++) {
            if (i != best && score[i] > second) {
                second = score[i];
            }
        }
        // Offset 0 is what the image-based calm detection should give; anything else needs much
        // stronger evidence (flying logs in the danger window can fake a weak signal).
        final boolean ok = best == 2
                ? score[best] - second >= 3
                : informativeSamples >= 4 && score[best] - score[2] >= 6 && score[best] - second >= 6;
        if (ok) {
            offset = best - 2;
            offsetKnown = true;
            event(nowMs, "CALIBRATED offset " + offset + " scores " + Arrays.toString(score));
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

    /**
     * Sure enough to tap: the previous tap has visibly taken effect (or was seen not to), the segment
     * about to be chopped was read at least twice, and the memory has not recently disagreed with the
     * screen. Otherwise the caller waits for a clean frame.
     */
    public boolean confident() {
        return ready() && !awaitingEffect && conflictLevel == 0 && votesFor(tapCount + offset) >= 2;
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

    public boolean lastFrameCalm() {
        return lastFrameCalm;
    }

    private String aheadString(int n) {
        final StringBuilder sb = new StringBuilder();
        for (int k = 0; k < n; k++) {
            final int l = labelAhead(k);
            sb.append(l == UNKNOWN ? '?' : l == 0 ? '.' : l == 1 ? 'L' : l == 2 ? 'R' : 'X');
        }
        return sb.toString();
    }

    public String describe() {
        if (!segLocked) {
            return "learning tree size (" + Math.min(segSampleCount, 4) + "/4)";
        }
        if (!offsetKnown) {
            return "warm-up " + Math.min(tapCount - calibrationStartTap, WARMUP_TAPS) + "/" + WARMUP_TAPS;
        }
        return "PREDICTIVE next: " + aheadString(8);
    }

    /** Compact internal state for the trace. */
    public String traceState() {
        return String.format(Locale.US, "seg=%.1f off=%d ahead=%s v0=%d conf=%d calm=%d shifts=%d resets=%d",
                seg, offset, offsetKnown ? aheadString(8) : "-", votesFor(tapCount + offset), conflictLevel,
                lastFrameCalm ? 1 : 0, shifts, resets);
    }

    public long tapIndex() {
        return tapCount;
    }
}
