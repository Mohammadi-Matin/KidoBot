package app.karatekido.bot.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CaptureBackoffTest {

    @Test
    public void startsJustAbovePlatformLimit() {
        assertEquals(340, new CaptureBackoff().intervalMs());
    }

    @Test
    public void tooShortIntervalWidensSpacingUpToCap() {
        final CaptureBackoff b = new CaptureBackoff();
        b.onIntervalTooShort();
        assertEquals(380, b.intervalMs());
        for (int i = 0; i < 50; i++) {
            b.onIntervalTooShort();
        }
        assertEquals(CaptureBackoff.MAX_INTERVAL_MS, b.intervalMs());
    }

    @Test
    public void successesCreepBackDownButNeverBelowMinimum() {
        final CaptureBackoff b = new CaptureBackoff();
        b.onIntervalTooShort(); // 380
        b.onSuccess();          // 375
        assertEquals(375, b.intervalMs());
        for (int i = 0; i < 100; i++) {
            b.onSuccess();
        }
        assertEquals(CaptureBackoff.MIN_INTERVAL_MS, b.intervalMs());
    }

    @Test
    public void retryDelayGrowsExponentiallyAndIsCapped() {
        final CaptureBackoff b = new CaptureBackoff();
        assertEquals(0, b.retryDelayMs());
        final long[] expected = {150, 300, 600, 1200, 2000, 2000};
        for (long e : expected) {
            b.onOtherError();
            assertEquals(e, b.retryDelayMs());
        }
    }

    @Test
    public void givesUpAfterTooManyConsecutiveErrorsButSuccessResetsTheCount() {
        final CaptureBackoff b = new CaptureBackoff();
        for (int i = 0; i < CaptureBackoff.MAX_CONSECUTIVE_ERRORS - 1; i++) {
            b.onOtherError();
        }
        assertFalse(b.shouldGiveUp());
        b.onSuccess();
        assertEquals(0, b.consecutiveErrors());
        for (int i = 0; i < CaptureBackoff.MAX_CONSECUTIVE_ERRORS; i++) {
            b.onOtherError();
        }
        assertTrue(b.shouldGiveUp());
        b.reset();
        assertFalse(b.shouldGiveUp());
    }
}
