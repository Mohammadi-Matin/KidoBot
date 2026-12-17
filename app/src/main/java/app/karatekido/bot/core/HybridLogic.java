package app.karatekido.bot.core;

import static app.karatekido.bot.core.KarateKidoLogic.Action;
import static app.karatekido.bot.core.OriginalConstants.*;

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

    public HybridLogic(int tolerance, boolean predictive) {
        this.logic = new KarateKidoLogic(tolerance);
        this.planner = new TreePlanner(logic);
        this.predictive = predictive;
    }

    public void reset(long nowMs) {
        logic.reset(nowMs);
        planner.reset();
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
        }

        final KarateKidoLogic.Decision d;
        if (predictive && planner.ready()) {
            final TreePlanner.Plan p = planner.plan(logic.getSide());
            d = logic.stepPlanned(nowMs, valid, p.side, p.fast);
        } else {
            if (predictive && accepted && valid) {
                final int bits = (logic.checkDanger(SIDE_LEFT, px) == 1 ? 1 : 0)
                        | (logic.checkDanger(SIDE_RIGHT, px) == 1 ? 2 : 0);
                planner.calibrate(bits, nowMs);
            }
            d = logic.step(px, nowMs, valid);
        }
        if (d.action != Action.NONE) {
            planner.onTap(nowMs);
        }
        return d;
    }
}
