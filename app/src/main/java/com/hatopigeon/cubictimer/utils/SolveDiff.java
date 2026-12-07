package com.hatopigeon.cubictimer.utils;

/**
 * The "(-0.17)" shown under the time: this solve's time minus the previous solve's time. It is the same calculation the
 * website uses (csTimer's "show difference"):
 * <ul>
 *   <li>the times are the raw solve times, without a +2 penalty;</li>
 *   <li>both are cut down to hundredths of a second before they are subtracted;</li>
 *   <li>nothing is shown when either solve is a DNF or has no time;</li>
 *   <li>"+" means slower than the previous solve, "-" faster, and no sign when they are equal.</li>
 * </ul>
 * No Android classes in here, so it is tested on a plain JVM.
 */
public final class SolveDiff {
    private SolveDiff() {
    }

    /** The raw time: a stored time that includes a +2 penalty has the two seconds taken off again. */
    public static long rawTime(long storedTime, boolean plusTwo) {
        return plusTwo ? storedTime - 2000 : storedTime;
    }

    /**
     * @return the difference in milliseconds (a multiple of 10), or null when there is nothing to show
     */
    public static Long diff(long currentRaw, boolean currentDnf, long previousRaw, boolean previousDnf) {
        if (currentDnf || previousDnf || currentRaw <= 0 || previousRaw <= 0) return null;
        return (currentRaw / 10 - previousRaw / 10) * 10;
    }

    /** "(+0.12)", "(-0.17)" or "(0.00)". */
    public static String format(long diffMillis) {
        long abs = Math.abs(diffMillis), cs = abs / 10, secs = cs / 100, hundredths = cs % 100;
        String body;
        if (secs >= 60) {
            body = (secs / 60) + ":" + (secs % 60 < 10 ? "0" : "") + (secs % 60) + "." + (hundredths < 10 ? "0" : "") + hundredths;
        } else {
            body = secs + "." + (hundredths < 10 ? "0" : "") + hundredths;
        }
        String sign = diffMillis > 0 ? "+" : diffMillis == 0 ? "" : "-";
        return "(" + sign + body + ")";
    }
}
