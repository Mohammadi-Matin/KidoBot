package app.karatekido.bot.core;

import static app.karatekido.bot.core.OriginalConstants.*;

/**
 * Faithful port of the decision logic in the original {@code BotDriver.main()}.
 *
 * <p>Nothing in here knows about Android, screenshots or touch input. The platform
 * layer supplies a {@link PixelSource} and a timestamp and executes the returned
 * {@link Action}. What was deliberately kept identical to the original:
 * <ul>
 *   <li>the player side is a state variable ({@code 0} left, {@code 1} right), not detected;</li>
 *   <li>danger = any "wood" pixel in the player's column, y = 583..622;</li>
 *   <li>"fast" = no wood in the player's column, y = 436..585 (evaluated <i>before</i> any
 *       side switch, and forced to 0 on the iteration where a switch happens);</li>
 *   <li>a switch needs danger and {@code > 250 ms} since the last switch to the target side,
 *       evaluated as two sequential {@code if} blocks exactly like the original;</li>
 *   <li>marker pixel (1000,133) == RGB(44,55,64) means "game running"; otherwise no action;</li>
 *   <li>tap only if {@code > period} ms since the last tap (130 ms, or 120 ms when fast). The
 *       original stamps {@code press = Instant.now()} <i>after</i> its 20 ms key-hold sleep, so the
 *       period is measured from the end of the press: {@code press = now + KEY_HOLD_MS}.</li>
 * </ul>
 * The only parameterisation added is {@code tolerance} (0 = the original's exact match).
 */
public final class KarateKidoLogic {

    public enum Action { NONE, TAP_LEFT, TAP_RIGHT }

    /** Result of one pass of the original while-loop body. */
    public static final class Decision {
        public final Action action;
        /** Player side after this step (0 = left, 1 = right). */
        public final int side;
        /** Marker pixel matched, i.e. the game is running. */
        public final boolean valid;
        /** Final value of the original {@code fast} flag for this step. */
        public final boolean fast;
        /** A danger scan found wood during this step (even if hysteresis suppressed the switch). */
        public final boolean dangerSeen;
        /** The side was switched during this step. */
        public final boolean switched;
        /** The press period that was applied (120 or 130 ms). */
        public final long periodMs;

        Decision(Action action, int side, boolean valid, boolean fast,
                 boolean dangerSeen, boolean switched, long periodMs) {
            this.action = action;
            this.side = side;
            this.valid = valid;
            this.fast = fast;
            this.dangerSeen = dangerSeen;
            this.switched = switched;
            this.periodMs = periodMs;
        }
    }

    private final int tolerance;
    private int periodScalePercent = 100;

    // Original variables: state, prev1, prev2, press.
    private int state;
    private long prev1;
    private long prev2;
    private long press;

    public KarateKidoLogic(int tolerance) {
        this.tolerance = Math.max(0, tolerance);
        reset(0);
    }

    /** Equivalent of the original's initialisation: state = 0, prev1 = prev2 = press = now. */
    public void reset(long nowMs) {
        state = SIDE_LEFT;
        prev1 = nowMs;
        prev2 = nowMs;
        press = nowMs;
    }

    /**
     * Optional "turbo": scales the 120/130 ms tap periods. 100 = the original timing (default).
     * Clamped to 50..100 so consecutive 20 ms taps can never overlap.
     */
    public void setPeriodScalePercent(int percent) {
        periodScalePercent = Math.max(50, Math.min(100, percent));
    }

    /**
     * Planned variant of one loop iteration: the side comes from the {@link TreePlanner} instead of
     * the danger-window scan; the original press-period gate (120/130 ms, strict {@code >}) is kept.
     * The side is only committed if the tap really happens.
     */
    public Decision stepPlanned(long nowMs, boolean valid, int plannedSide, boolean plannedFast) {
        final long basePeriod = plannedFast ? PERIOD_FAST_MS : PERIOD_NORMAL_MS;
        final long period = basePeriod * periodScalePercent / 100;
        if (!valid || nowMs - press <= period) {
            return new Decision(Action.NONE, state, valid, plannedFast, false, false, period);
        }
        boolean switched = false;
        if (plannedSide != state) {
            state = plannedSide;
            if (state == SIDE_RIGHT) {
                prev1 = nowMs;
            } else {
                prev2 = nowMs;
            }
            switched = true;
        }
        press = nowMs + KEY_HOLD_MS;
        return new Decision(state == SIDE_RIGHT ? Action.TAP_RIGHT : Action.TAP_LEFT, state, true,
                plannedFast && !switched, false, switched, period);
    }

    /** "Not sure yet, wait for the next clean frame": no tap, state untouched. */
    public Decision holdDecision(boolean valid) {
        return new Decision(Action.NONE, state, valid, false, false, false, PERIOD_NORMAL_MS);
    }

    public int getSide() {
        return state;
    }

    // ---- original helper methods ------------------------------------------------------

    /** Original {@code isWood(Color)}. */
    public boolean isWood(int rgb) {
        return ColorMatcher.matches(rgb, WOOD_R, WOOD_G, WOOD_B, tolerance);
    }

    /** Original check on pixel (1000,133). */
    public boolean isGameMarker(int rgb) {
        return ColorMatcher.matches(rgb, VALID_R, VALID_G, VALID_B, tolerance);
    }

    private static int columnX(int side) {
        return side == SIDE_LEFT ? LEFT_COLUMN_X : RIGHT_COLUMN_X;
    }

    /** Original {@code checkFast(state)}: returns 1 unless wood is found in y=436..585 of the side's column. */
    public int checkFast(int side, PixelSource px) {
        int fast = 1;
        if (side == SIDE_LEFT || side == SIDE_RIGHT) {
            final int x = columnX(side);
            for (int i = FAST_FROM; i < FAST_TO_EXCLUSIVE; i++) {
                if (isWood(px.getRgb(x, FAST_BASE_Y + i))) {
                    fast = 0;
                    return fast;
                }
            }
        }
        return fast;
    }

    /** Original {@code checkDanger(state)}: returns 1 if wood is found in y=583..622 of the side's column. */
    public int checkDanger(int side, PixelSource px) {
        int danger = 0;
        if (side == SIDE_LEFT || side == SIDE_RIGHT) {
            final int x = columnX(side);
            for (int i = DANGER_FROM; i < DANGER_TO_EXCLUSIVE; i++) {
                if (isWood(px.getRgb(x, DANGER_BASE_Y + i))) {
                    danger = 1;
                    return danger;
                }
            }
        }
        return danger;
    }

    // ---- one iteration of the original loop body ------------------------------------

    /**
     * Runs one iteration of the original {@code while(true)} body on a fresh frame.
     *
     * @param px    pixel probe for the frame that was just captured
     * @param nowMs monotonic time in ms
     * @return what the original would have done (press left / press right / nothing)
     */
    public Decision step(PixelSource px, long nowMs) {
        return step(px, nowMs, isGameMarker(px.getRgb(VALID_X, VALID_Y)));
    }

    /**
     * Same as {@link #step(PixelSource, long)} but the "game is running" flag is supplied by the
     * caller. The original reads one hard-coded desktop pixel for it; on a phone the platform layer
     * may use a user-chosen marker instead. Everything else is identical.
     */
    public Decision step(PixelSource px, long nowMs, boolean valid) {
        boolean dangerSeen = false;
        boolean switched = false;

        int fast = checkFast(state, px);

        if (state == SIDE_LEFT) {
            if (checkDanger(state, px) == 1) {
                dangerSeen = true;
                if (nowMs - prev2 > SWITCH_HYSTERESIS_MS) {
                    state = SIDE_RIGHT;
                    prev1 = nowMs;
                    fast = 0;
                    switched = true;
                }
            }
        }

        // Deliberately a second 'if' (not 'else if'): the original re-tests the new state.
        if (state == SIDE_RIGHT) {
            if (checkDanger(state, px) == 1) {
                dangerSeen = true;
                if (nowMs - prev1 > SWITCH_HYSTERESIS_MS) {
                    state = SIDE_LEFT;
                    prev2 = nowMs;
                    fast = 0;
                    switched = true;
                }
            }
        }

        final long basePeriod = (fast == 1) ? PERIOD_FAST_MS : PERIOD_NORMAL_MS;
        final long period = basePeriod * periodScalePercent / 100;

        Action action = Action.NONE;
        if (state == SIDE_RIGHT && valid) {
            if (nowMs - press > period) {
                action = Action.TAP_RIGHT;
                press = nowMs + KEY_HOLD_MS;
            }
        } else if (state == SIDE_LEFT && valid) {
            if (nowMs - press > period) {
                action = Action.TAP_LEFT;
                press = nowMs + KEY_HOLD_MS;
            }
        }
        // else: original released both keys; a tap has no held state, so nothing to do.

        return new Decision(action, state, valid, fast == 1, dangerSeen, switched, period);
    }
}
