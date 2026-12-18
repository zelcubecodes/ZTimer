package com.hatopigeon.cubictimer.battle;

/**
 * Lets the Battle tab use the same external timers as the Timer tab: the Bluetooth timer (GAN) and a Stackmat on
 * the USB serial port. Those are connected and decoded by the Timer tab's code. While the Battle tab is showing and
 * has registered itself here, that code hands the events over instead of dropping them.
 */
public final class ExternalTimerBridge {
    public static final int HANDS_ON = 1;
    public static final int READY = 2;
    public static final int START = 3;
    public static final int STOP = 4;
    public static final int RESET = 5;
    public static final int HANDS_OFF = 6;

    public interface Sink {
        /** Always called on the main thread. ms is the time of the timer for STOP, else 0. */
        void onExternal(int event, long ms);
    }

    private static volatile Sink sink;

    private ExternalTimerBridge() {
    }

    public static void register(Sink s) {
        sink = s;
    }

    public static void unregister(Sink s) {
        if (sink == s) sink = null;
    }

    public static boolean active() {
        return sink != null;
    }

    /** Hands an event to the Battle tab. Returns true if it took it. */
    public static boolean deliver(int event, long ms) {
        Sink s = sink;
        if (s == null) return false;
        s.onExternal(event, ms);
        return true;
    }
}
