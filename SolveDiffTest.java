package com.hatopigeon.cubictimer.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class SolveDiffTest {
    @Test
    public void fasterIsMinusSlowerIsPlusEqualHasNoSign() {
        // the website's example: 0.29 after 0.46
        assertEquals("(-0.17)", SolveDiff.format(SolveDiff.diff(290, false, 460, false)));
        assertEquals("(+1.50)", SolveDiff.format(SolveDiff.diff(11500, false, 10000, false)));
        assertEquals("(0.00)", SolveDiff.format(SolveDiff.diff(10000, false, 10000, false)));
    }

    @Test
    public void timesAreCutToHundredthsBeforeSubtracting() {
        // 10.019 and 10.011 are both 10.01: no difference, like csTimer
        assertEquals(0L, (long) SolveDiff.diff(10019, false, 10011, false));
        // 10.020 - 10.019 = one hundredth, not one millisecond
        assertEquals(10L, (long) SolveDiff.diff(10020, false, 10019, false));
    }

    @Test
    public void nothingForDnfOrMissingTimes() {
        assertNull(SolveDiff.diff(10000, true, 9000, false));
        assertNull(SolveDiff.diff(10000, false, 9000, true));
        assertNull(SolveDiff.diff(0, false, 9000, false));
        assertNull(SolveDiff.diff(10000, false, 0, false));
    }

    @Test
    public void aPlusTwoIsNotPartOfTheComparison() {
        long cur = SolveDiff.rawTime(12000, true);     // stored 12.00 with +2 = raw 10.00
        assertEquals(10000L, cur);
        assertEquals("(+1.00)", SolveDiff.format(SolveDiff.diff(cur, false, 9000, false)));
        assertEquals(9000L, SolveDiff.rawTime(9000, false));
    }

    @Test
    public void longDifferencesShowMinutes() {
        assertEquals("(+1:05.00)", SolveDiff.format(65000));
        assertEquals("(-1:00.07)", SolveDiff.format(-60070));
        assertEquals("(+59.99)", SolveDiff.format(59990));
    }
}
