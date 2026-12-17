package app.karatekido.bot.core;

import static app.karatekido.bot.core.KarateKidoLogic.Action.NONE;
import static app.karatekido.bot.core.KarateKidoLogic.Action.TAP_LEFT;
import static app.karatekido.bot.core.KarateKidoLogic.Action.TAP_RIGHT;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

/** Pins the behaviour of the port to the original BotDriver.java. */
public class KarateKidoLogicTest {
    private static final int L = OriginalConstants.LEFT_COLUMN_X;   // 920
    private static final int R = OriginalConstants.RIGHT_COLUMN_X;  // 994

    private KarateKidoLogic logic;

    @Before
    public void setUp() {
        logic = new KarateKidoLogic(0);
        logic.reset(0);
    }

    // ---- scan ranges (inclusive/exclusive boundaries of the original for-loops) ----------

    @Test
    public void dangerScanCoversY583To622Only() {
        assertEquals(0, logic.checkDanger(0, new FakeScreen().wood(L, 582)));
        assertEquals(1, logic.checkDanger(0, new FakeScreen().wood(L, 583)));
        assertEquals(1, logic.checkDanger(0, new FakeScreen().wood(L, 622)));
        assertEquals(0, logic.checkDanger(0, new FakeScreen().wood(L, 623)));
    }

    @Test
    public void fastScanCoversY436To585Only() {
        assertEquals(1, logic.checkFast(0, new FakeScreen().wood(L, 435)));
        assertEquals(0, logic.checkFast(0, new FakeScreen().wood(L, 436)));
        assertEquals(0, logic.checkFast(0, new FakeScreen().wood(L, 585)));
        assertEquals(1, logic.checkFast(0, new FakeScreen().wood(L, 586)));
    }

    @Test
    public void eachSideOnlyLooksAtItsOwnColumn() {
        final FakeScreen rightWood = new FakeScreen().woodRange(R, 400, 700);
        assertEquals(0, logic.checkDanger(OriginalConstants.SIDE_LEFT, rightWood));
        assertEquals(1, logic.checkFast(OriginalConstants.SIDE_LEFT, rightWood));
        assertEquals(1, logic.checkDanger(OriginalConstants.SIDE_RIGHT, rightWood));
        assertEquals(0, logic.checkFast(OriginalConstants.SIDE_RIGHT, rightWood));
    }

    // ---- game-running marker -------------------------------------------------------------

    @Test
    public void neverTapsWhenMarkerPixelIsMissing() {
        final FakeScreen screen = new FakeScreen(); // no marker
        for (long t = 1000; t < 3000; t += 200) {
            assertEquals(NONE, logic.step(screen, t).action);
        }
    }

    @Test
    public void markerMustMatchExactlyWithToleranceZero() {
        final FakeScreen near = new FakeScreen().set(1000, 133, (45 << 16) | (55 << 8) | 64);
        assertFalse(logic.step(near, 1000).valid);
        assertTrue(logic.step(new FakeScreen().gameRunning(), 1000).valid);
    }

    // ---- tapping cadence -----------------------------------------------------------------

    @Test
    public void startsOnLeftAndTapsOnlyAfterPeriodElapsed() {
        final FakeScreen screen = new FakeScreen().gameRunning();
        // No wood anywhere -> fast -> period 120 ms; press initialised to t=0.
        assertEquals(NONE, logic.step(screen, 100).action);
        assertEquals(NONE, logic.step(screen, 120).action);     // strictly greater needed
        final KarateKidoLogic.Decision d = logic.step(screen, 121);
        assertEquals(TAP_LEFT, d.action);
        assertEquals(0, d.side);
        assertTrue(d.fast);
        assertEquals(120, d.periodMs);
    }

    @Test
    public void periodIs120WhenClearAndStrictly130WhenWoodAhead() {
        // Wood at y=500 on the left column: inside the "fast" window, outside the danger window.
        final FakeScreen clear = new FakeScreen().gameRunning();
        final FakeScreen woodAhead = new FakeScreen().gameRunning().wood(L, 500);

        // The original stamps `press` AFTER its 20 ms key hold, so a tap at t=200 counts from 220.
        assertEquals(TAP_LEFT, logic.step(clear, 200).action);          // press = 220
        assertEquals(NONE, logic.step(clear, 340).action);              // 120 !> 120
        assertEquals(TAP_LEFT, logic.step(clear, 341).action);          // 121 > 120

        logic.reset(0);
        assertEquals(TAP_LEFT, logic.step(clear, 200).action);          // press = 220
        assertEquals(NONE, logic.step(woodAhead, 345).action);          // 125 !> 130
        assertEquals(NONE, logic.step(woodAhead, 350).action);          // 130 !> 130
        final KarateKidoLogic.Decision d = logic.step(woodAhead, 351);  // 131 > 130
        assertEquals(TAP_LEFT, d.action);
        assertFalse(d.fast);
        assertEquals(130, d.periodMs);
    }

    @Test
    public void pressTimestampIncludesTheTwentyMillisecondKeyHold() {
        final FakeScreen clear = new FakeScreen().gameRunning();
        assertEquals(TAP_LEFT, logic.step(clear, 1000).action);         // press = 1020
        assertEquals(NONE, logic.step(clear, 1140).action);             // 120 !> 120 (would be 140 > 120 without hold)
        assertEquals(TAP_LEFT, logic.step(clear, 1141).action);
    }

    @Test
    public void turboScalesPeriodsButDefaultIsTheOriginal() {
        final FakeScreen clear = new FakeScreen().gameRunning();
        logic.setPeriodScalePercent(50);
        assertEquals(TAP_LEFT, logic.step(clear, 200).action);          // press = 220
        assertEquals(NONE, logic.step(clear, 280).action);              // 60 !> 60 (120 * 50%)
        assertEquals(TAP_LEFT, logic.step(clear, 281).action);          // 61 > 60

        final KarateKidoLogic orig = new KarateKidoLogic(0);
        orig.reset(0);
        assertEquals(120, orig.step(clear, 500).periodMs);
        orig.setPeriodScalePercent(10);                                  // clamped to 50
        assertEquals(60, orig.step(clear, 700).periodMs);
    }

    // ---- side switching ------------------------------------------------------------------

    @Test
    public void switchRequiresMoreThan250msSinceStart() {
        final FakeScreen danger = new FakeScreen().gameRunning().wood(L, 600);
        assertEquals(0, logic.step(danger, 250).side);   // 250 !> 250
        final KarateKidoLogic.Decision d = logic.step(danger, 251);
        assertEquals(1, d.side);
        assertTrue(d.switched);
        assertTrue(d.dangerSeen);
    }

    @Test
    public void afterSwitchFastIsForcedToZeroSoPeriodIs130() {
        final FakeScreen danger = new FakeScreen().gameRunning().wood(L, 600);
        final KarateKidoLogic.Decision d = logic.step(danger, 1000);
        assertTrue(d.switched);
        assertFalse(d.fast);
        assertEquals(130, d.periodMs);
        assertEquals(TAP_RIGHT, d.action); // press was at 0, so 1000 > 130 -> tap on the NEW side
    }

    @Test
    public void justSwitchedSideCannotFlipBackImmediately() {
        // Danger on both columns: original evaluates the new side in the same iteration,
        // but prev1 was just set to "now", so 0 ms !> 250 and it must stay on the right.
        final FakeScreen both = new FakeScreen().gameRunning().wood(L, 600).wood(R, 600);
        final KarateKidoLogic.Decision d = logic.step(both, 1000);
        assertEquals(1, d.side);
        // 249 ms later: still locked on the right.
        assertEquals(1, logic.step(both, 1249).side);
        // 251 ms after the switch: allowed to move back left.
        assertEquals(0, logic.step(both, 1251).side);
    }

    @Test
    public void danglingDangerOnTheOtherSideDoesNotCauseSwitch() {
        final FakeScreen rightOnly = new FakeScreen().gameRunning().wood(R, 600);
        for (long t = 1000; t < 3000; t += 150) {
            assertEquals(0, logic.step(rightOnly, t).side);
        }
    }

    @Test
    public void fullScenarioLeftRightLeft() {
        final FakeScreen clear = new FakeScreen().gameRunning();
        final FakeScreen leftDanger = new FakeScreen().gameRunning().wood(L, 600);
        final FakeScreen rightDanger = new FakeScreen().gameRunning().wood(R, 600);

        assertEquals(TAP_LEFT, logic.step(clear, 200).action);
        assertEquals(0, logic.step(leftDanger, 250).side);          // too early to switch
        assertEquals(1, logic.step(leftDanger, 400).side);          // switched
        assertEquals(1, logic.step(rightDanger, 500).side);         // 100 ms after switch: locked
        assertEquals(1, logic.step(rightDanger, 650).side);         // 250 ms after: still locked
        assertEquals(0, logic.step(rightDanger, 651).side);         // 251 ms after: back to left
    }

    // ---- tolerance / robustness ----------------------------------------------------------

    @Test
    public void toleranceWidensTheWoodMatch() {
        final int almostWood = (160 << 16) | (93 << 8) | 50;
        final FakeScreen screen = new FakeScreen().set(L, 600, almostWood);
        assertEquals(0, new KarateKidoLogic(0).checkDanger(0, screen));
        assertEquals(0, new KarateKidoLogic(2).checkDanger(0, screen));
        assertEquals(1, new KarateKidoLogic(3).checkDanger(0, screen));
    }

    @Test
    public void alphaByteIsIgnoredLikeJavaAwtColorFromRgb() {
        final int woodWithAlpha = 0xFF000000 | FakeScreen.WOOD;
        assertTrue(logic.isWood(woodWithAlpha));
    }

    @Test
    public void resetRestoresInitialState() {
        final FakeScreen danger = new FakeScreen().gameRunning().wood(L, 600);
        assertEquals(1, logic.step(danger, 1000).side);
        logic.reset(5000);
        assertEquals(0, logic.getSide());
        assertEquals(0, logic.step(danger, 5100).side); // hysteresis restarted at 5000
    }
}
