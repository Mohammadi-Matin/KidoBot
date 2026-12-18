package app.karatekido.bot.core;

import static app.karatekido.bot.core.KarateKidoLogic.Action;
import static app.karatekido.bot.core.OriginalConstants.*;

import java.util.Locale;

/**
 * The original algorithm plus look-ahead. For the first taps it IS the original (reactive danger
 * window). Once {@link TreePlanner} has learned the tree size, aligned its memory with the original
 * window and seen {@link TreePlanner#WARMUP_TAPS} taps, the side for each tap comes from the
 * remembered upcoming branches; the original timing gate (120/130 ms) is unchanged. If the memory
 * ever contradicts new observations it is discarded and the original logic takes over again.
 */
public final class HybridLogic {
    private final KarateKidoLogic logic;
    private final TreePlanner planner;
    private final boolean predictive;
    private TraceSink sink;
    private boolean holding;
    /** Never stall longer than this after a tap waiting for a clean frame. */
    public static final long HOLD_MAX_MS = 250;

    public HybridLogic(int tolerance, boolean predictive) {
        this.logic = new KarateKidoLogic(tolerance);
        this.planner = new TreePlanner(logic);
        this.predictive = predictive;
    }

    public void reset(long nowMs) {
        logic.reset(nowMs);
        planner.reset();
    }

    public void setTraceSink(TraceSink sink) {
        this.sink = sink;
        planner.setTraceSink(sink);
    }

    public void setPeriodScalePercent(int percent) {
        logic.setPeriodScalePercent(percent);
    }

    public KarateKidoLogic original() {
        return logic;
    }

    public TreePlanner planner() {
        return planner;
    }

    /** True while decisions come from the look-ahead rather than the danger window. */
    public boolean isPredictiveActive() {
        return predictive && planner.ready();
    }

    public String describe() {
        return predictive ? planner.describe() : "off (original reactive logic)";
    }

    /**
     * One loop iteration.
     *
     * @param fresh true if {@code px} is a frame not seen before (stale re-evaluations must not be
     *              counted as new observations)
     */
    public KarateKidoLogic.Decision step(PixelSource px, long nowMs, boolean fresh) {
        final boolean valid = logic.isGameMarker(px.getRgb(VALID_X, VALID_Y));
        boolean accepted = false;
        if (predictive && fresh) {
            accepted = planner.observe(px, nowMs);
            if (accepted && valid) {
                // Keep comparing with the original window: it calibrates during warm-up and keeps
                // re-checking the alignment during play.
                final int bits = (logic.checkDanger(SIDE_LEFT, px) == 1 ? 1 : 0)
                        | (logic.checkDanger(SIDE_RIGHT, px) == 1 ? 2 : 0);
                planner.calibrate(bits, nowMs);
            }
        }

        KarateKidoLogic.Decision d = null;
        boolean planned = false;
        if (predictive && planner.ready()) {
            if (planner.confident()) {
                holding = false;
                final TreePlanner.Plan p = planner.plan(logic.getSide());
                d = logic.stepPlanned(nowMs, valid, p.side, p.fast);
                planned = true;
            } else if (nowMs - planner.lastTapAt() < HOLD_MAX_MS) {
                // Not sure about the next segment: a tap costs nothing to delay, a wrong one ends the game.
                if (!holding && sink != null) {
                    sink.line(String.format(Locale.US, "E %d HOLD waiting for a clean frame (%s)", nowMs,
                            planner.traceState()));
                }
                holding = true;
                return logic.holdDecision(valid);
            } else {
                if (holding && sink != null) {
                    sink.line(String.format(Locale.US, "E %d HOLD timed out -> original logic for this tap", nowMs));
                }
                holding = false;
            }
        }
        if (d == null) {
            d = logic.step(px, nowMs, valid);
        }
        if (d.action != Action.NONE) {
            if (sink != null) {
                final int bits = (logic.checkDanger(SIDE_LEFT, px) == 1 ? 1 : 0)
                        | (logic.checkDanger(SIDE_RIGHT, px) == 1 ? 2 : 0);
                sink.line(String.format(Locale.US, "T %d %s #%d %s sw=%d fast=%d window=%s %s", nowMs,
                        planned ? "PLAN" : "ORIG", planner.tapIndex(),
                        d.action == Action.TAP_LEFT ? "L" : "R", d.switched ? 1 : 0, d.fast ? 1 : 0,
                        bits == 0 ? "-" : bits == 1 ? "L" : bits == 2 ? "R" : "LR", planner.traceState()));
            }
            planner.onTap(nowMs);
        }
        return d;
    }
}
