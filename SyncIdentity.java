package com.hatopigeon.cubictimer.sync;

import java.util.UUID;

/**
 * How a solve is recognised across the app, the website and the server.
 *
 * <p>A solve's identity is its {@code uid}: a random id made once, when the solve is recorded, and stored with the
 * solve. It never changes, whatever is edited, so editing, archiving or renaming a category can never turn a solve
 * into "another" one. Solves that were made before uids existed get theirs from {@link #legacyUid}, which is exactly
 * the id older versions already sent to the server, so nothing that is already synced is uploaded again.
 *
 * <p>The time, date and scramble are <b>not</b> an identity (two real solves can share them). They are only used by
 * {@link #linkKey} to pair up a solve that has no known server copy yet with a server solve, one to one, the first
 * time two copies of the same history meet.
 *
 * <p>No Android classes in here, so it can be tested on a plain JVM.
 */
public final class SyncIdentity {
    private SyncIdentity() {
    }

    /** A new random id, used for every newly recorded solve. */
    public static String newUid() {
        return UUID.randomUUID().toString();
    }

    /** 32 bit FNV-1a over the UTF-16 characters, the same function the website uses. */
    public static String fnv(String s) {
        int h = 0x811c9dc5;
        if (s == null) s = "";
        for (int i = 0; i < s.length(); i++) {
            h ^= s.charAt(i);
            h *= 0x01000193;
        }
        return Integer.toHexString(h);
    }

    /** The id older versions made from the date, time and scramble. Only for solves that already have no uid. */
    public static String legacyUid(long date, long time, String scramble) {
        return date + "-" + time + "-" + fnv(scramble);
    }

    /**
     * What two copies of the same solve have in common, even when one of them only knows the time of day to the
     * second (the website). Used only to pair an unlinked solve with a server solve, never to merge solves that
     * already have their own uid.
     */
    public static String linkKey(String puzzle, String category, long time, long date, String scramble) {
        return puzzle + "|" + (category == null || category.isEmpty() ? "Normal" : category) + "|" + (date / 1000) + "|" + time
                + "|" + fnv(scramble);
    }
}
