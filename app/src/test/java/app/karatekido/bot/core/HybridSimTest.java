package app.karatekido.bot.core;

import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import java.util.ArrayDeque;
import java.util.Deque;

import org.junit.Test;

/** Plays the simulated game with the original logic and with the predictive hybrid. */
public class HybridSimTest {

    private static final class Frame {
        final PixelSource px;
        final long deliverAt;

        Frame(PixelSource px, long deliverAt) {
            this.px = px;
            this.deliverAt = deliverAt;
        }
    }

    /** @return chops survived (up to target). Mirrors the engine's fast loop: 5 ms ticks, 16 ms frames. */
    static long play(boolean predictive, long seed, int target, SimGame.Params params) {
        final SimGame game = new SimGame(params, seed);
        final HybridLogic h = new HybridLogic(0, predictive);
        h.reset(0);
        final Deque<Frame> pending = new ArrayDeque<>();
        PixelSource latest = null;
        boolean unseen = false;
        long lastEval = -1000;
        for (long t = 0; t < 120_000 && !game.dead && game.chops < target; t++) {
            game.advance(t);
            if (t % 16 == 0) {
                pending.add(new Frame(game.snapshot(t), t + 20)); // 25 ms capture pipeline latency
            }
            while (!pending.isEmpty() && pending.peek().deliverAt <= t) {
                latest = pending.poll().px;
                unseen = true;
            }
            if (t % 5 == 0 && latest != null && (unseen || t - lastEval >= 60)) {
                final KarateKidoLogic.Decision d = h.step(latest, t, unseen);
                unseen = false;
                lastEval = t;
                if (d.action != KarateKidoLogic.Action.NONE) {
                    game.scheduleTap(t, d.action == KarateKidoLogic.Action.TAP_RIGHT ? 1 : 0);
                }
            }
        }
        return game.chops;
    }

    @Test
    public void predictiveSurvivesFlyingLogsThatBreakTheReactiveLogic() {
        final int games = 30;
        final int target = 300;
        long reactive = 0;
        long predictive = 0;
        int predictiveDeaths = 0;
        int reactiveDeaths = 0;
        for (int s = 1; s <= games; s++) {
            final long r = play(false, s, target, new SimGame.Params());
            final long q = play(true, s, target, new SimGame.Params());
            reactive += r;
            predictive += q;
            if (r < target) {
                reactiveDeaths++;
            }
            if (q < target) {
                predictiveDeaths++;
            }
        }
        System.out.println("SIM reactive:   avg chops " + reactive / games + ", games lost " + reactiveDeaths + "/" + games);
        System.out.println("SIM predictive: avg chops " + predictive / games + ", games lost " + predictiveDeaths + "/" + games);
        assertTrue("predictive must clearly beat reactive under debris", predictive > 2 * reactive);
        assertTrue("predictive should clear almost every game", predictiveDeaths <= games / 5);
    }

    @Test
    public void withoutDebrisBothModesSurvive() {
        final SimGame.Params clean = new SimGame.Params();
        clean.debrisProb = 0;
        clean.dropTapProb = 0;
        for (int s = 1; s <= 10; s++) {
            assertTrue(play(false, s, 200, clean) >= 200);
            assertTrue(play(true, s, 200, clean) >= 200);
        }
    }

    @Test
    public void learnsTheSegmentHeightFromTreeMotion() {
        final SimGame.Params p = new SimGame.Params();
        p.seg = 62; // unlike the default guess of 75
        final SimGame game = new SimGame(p, 7);
        final HybridLogic h = new HybridLogic(0, true);
        h.reset(0);
        // same loop as play(), inline, to inspect the planner afterwards
        final Deque<Frame> pending = new ArrayDeque<>();
        PixelSource latest = null;
        boolean unseen = false;
        for (long t = 0; t < 8000 && !game.dead; t++) {
            game.advance(t);
            if (t % 16 == 0) {
                pending.add(new Frame(game.snapshot(t), t + 20));
            }
            while (!pending.isEmpty() && pending.peek().deliverAt <= t) {
                latest = pending.poll().px;
                unseen = true;
            }
            if (t % 5 == 0 && latest != null && unseen) {
                final KarateKidoLogic.Decision d = h.step(latest, t, true);
                unseen = false;
                if (d.action != KarateKidoLogic.Action.NONE) {
                    game.scheduleTap(t, d.action == KarateKidoLogic.Action.TAP_RIGHT ? 1 : 0);
                }
            }
        }
        assertTrue(h.planner().isSegmentLocked());
        assertTrue("measured " + h.planner().segmentHeight(), Math.abs(h.planner().segmentHeight() - 62) < 3);
    }

    @Test
    public void recoversFromTapsTheGameIgnores() {
        final SimGame.Params p = new SimGame.Params();
        p.debrisProb = 0;
        p.dropTapProb = 0.06; // far more than a real device should ever do
        int lost = 0;
        for (int s = 1; s <= 20; s++) {
            if (play(true, s, 300, p) < 300) {
                lost++;
            }
        }
        assertTrue("lost " + lost + " of 20", lost <= 2);
    }

    @Test
    public void tracesEveryTapAndTheSwitchToPrediction() {
        final SimGame.Params p = new SimGame.Params();
        p.debrisProb = 0;
        p.dropTapProb = 0;
        final SimGame game = new SimGame(p, 11);
        final HybridLogic h = new HybridLogic(0, true);
        h.reset(0);
        final List<String> lines = new ArrayList<>();
        h.setTraceSink(lines::add);
        final Deque<Frame> pending = new ArrayDeque<>();
        PixelSource latest = null;
        boolean unseen = false;
        for (long t = 0; t < 6000 && !game.dead; t++) {
            game.advance(t);
            if (t % 16 == 0) {
                pending.add(new Frame(game.snapshot(t), t + 20));
            }
            while (!pending.isEmpty() && pending.peek().deliverAt <= t) {
                latest = pending.poll().px;
                unseen = true;
            }
            if (t % 5 == 0 && latest != null && unseen) {
                final KarateKidoLogic.Decision d = h.step(latest, t, true);
                unseen = false;
                if (d.action != KarateKidoLogic.Action.NONE) {
                    game.scheduleTap(t, d.action == KarateKidoLogic.Action.TAP_RIGHT ? 1 : 0);
                }
            }
        }
        boolean orig = false;
        boolean plan = false;
        boolean seg = false;
        for (String l : lines) {
            orig |= l.contains(" ORIG ");
            plan |= l.contains(" PLAN ");
            seg |= l.contains("SEG locked");
        }
        assertTrue("original-logic taps traced (warm-up)", orig);
        assertTrue("planned taps traced", plan);
        assertTrue("segment lock traced", seg);
        assertTrue(h.isPredictiveActive());
        assertTrue(h.describe().startsWith("PREDICTIVE next: "));
        assertTrue(h.describe().length() == "PREDICTIVE next: ".length() + 8);
    }
}
