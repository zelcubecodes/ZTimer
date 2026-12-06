package com.hatopigeon.cubictimer.sync;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.hatopigeon.cubictimer.sync.SyncReconciler.Local;
import com.hatopigeon.cubictimer.sync.SyncReconciler.Op;
import com.hatopigeon.cubictimer.sync.SyncReconciler.Remote;
import com.hatopigeon.cubictimer.sync.SyncReconciler.Type;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The rules that keep syncing from duplicating solves or bringing deleted ones back. */
public class SyncReconcilerTest {

    private static long nextId = 1;

    private static Local local(String uid, String key, String hash, boolean synced) {
        return new Local(nextId++, uid, key, hash, synced);
    }

    private static Remote live(String uid, String key, String hash) {
        return new Remote(uid, false, key, hash, null);
    }

    private static Remote gone(String uid) {
        return new Remote(uid, true, null, null, null);
    }

    private static int count(List<Op> ops, Type t) {
        int n = 0;
        for (Op o : ops) if (o.type == t) n++;
        return n;
    }

    /** What the caller does with a plan, in memory: the same steps SyncManager runs against the database. */
    private static void apply(List<Local> locals, List<Op> ops) {
        for (Op o : ops) {
            switch (o.type) {
                case DELETE:
                    locals.remove(o.local);
                    break;
                case UPDATE:
                    o.local.hash = o.remote.hash;
                    o.local.synced = true;
                    break;
                case LINK:
                    o.local.uid = o.remote.uid;
                    o.local.hash = o.remote.hash;
                    o.local.synced = true;
                    break;
                case INSERT:
                    locals.add(new Local(nextId++, o.remote.uid, o.remote.linkKey, o.remote.hash, true));
                    break;
                case KEEP:
                    o.local.synced = true;
                    break;
            }
        }
    }

    @Test
    public void syncingTheSameChangesTwiceAddsNothing() {
        List<Remote> server = new ArrayList<>();
        for (int i = 0; i < 50; i++) server.add(live("u" + i, "k" + i, "h" + i));
        List<Local> phone = new ArrayList<>();

        List<Op> first = SyncReconciler.plan(phone, server);
        assertEquals(50, count(first, Type.INSERT));
        apply(phone, first);
        assertEquals(50, phone.size());

        // the server sends everything again (for example after the sync code was entered a second time)
        List<Op> second = SyncReconciler.plan(phone, server);
        assertEquals(0, count(second, Type.INSERT));
        assertEquals(0, count(second, Type.UPDATE));
        assertEquals(50, count(second, Type.KEEP));
        apply(phone, second);
        assertEquals(50, phone.size());
    }

    @Test
    public void twoRealSolvesWithTheSameTimeAndScrambleStayTwoSolves() {
        String key = SyncIdentity.linkKey("333", "Normal", 12340, 1700000000000L, "R U R' U'");
        List<Remote> server = new ArrayList<>();
        server.add(live("a", key, "h"));
        server.add(live("b", key, "h"));
        List<Local> phone = new ArrayList<>();
        apply(phone, SyncReconciler.plan(phone, server));
        assertEquals(2, phone.size());
        // and again: still two
        apply(phone, SyncReconciler.plan(phone, server));
        assertEquals(2, phone.size());
    }

    @Test
    public void anUnsyncedSolveIsLinkedToItsServerCopyInsteadOfDuplicated() {
        // the website copy only knows the second; this phone has the exact millisecond
        String phoneKey = SyncIdentity.linkKey("333", "Normal", 9600, 1700000000123L, "B2 D");
        String webKey = SyncIdentity.linkKey("333", "Normal", 9600, 1700000000000L, "B2 D");
        assertEquals(phoneKey, webKey);
        List<Local> phone = new ArrayList<>();
        phone.add(local("legacy-1", phoneKey, "hp", false));
        List<Op> ops = SyncReconciler.plan(phone, java.util.Collections.singletonList(live("server-1", webKey, "hs")));
        assertEquals(1, count(ops, Type.LINK));
        assertEquals(0, count(ops, Type.INSERT));
        apply(phone, ops);
        assertEquals(1, phone.size());
        assertEquals("server-1", phone.get(0).uid);
    }

    @Test
    public void aServerCopyLinksToOnlyOneLocalSolve() {
        String key = SyncIdentity.linkKey("333", "Normal", 11000, 1700000000000L, "F2 U");
        List<Local> phone = new ArrayList<>();
        phone.add(local("x1", key, "h", false));
        phone.add(local("x2", key, "h", false));
        List<Op> ops = SyncReconciler.plan(phone, java.util.Collections.singletonList(live("s1", key, "h")));
        assertEquals(1, count(ops, Type.LINK));
        apply(phone, ops);
        assertEquals(2, phone.size());
        int unsynced = 0;
        for (Local l : phone) if (!l.synced) unsynced++;
        assertEquals("the second solve stays a separate, still to be uploaded, solve", 1, unsynced);
    }

    @Test
    public void aSyncedSolveIsNeverLinkedToSomeoneElsesCopy() {
        String key = SyncIdentity.linkKey("333", "Normal", 11000, 1700000000000L, "F2 U");
        List<Local> phone = new ArrayList<>();
        phone.add(local("mine", key, "h", true));      // already known to the server under its own uid
        List<Op> ops = SyncReconciler.plan(phone, java.util.Collections.singletonList(live("other", key, "h")));
        assertEquals(0, count(ops, Type.LINK));
        assertEquals(1, count(ops, Type.INSERT));
    }

    @Test
    public void deletionRemovesTheSolveAndItDoesNotComeBack() {
        List<Local> phone = new ArrayList<>();
        phone.add(local("a", "ka", "ha", true));
        phone.add(local("b", "kb", "hb", true));
        List<Op> ops = SyncReconciler.plan(phone, java.util.Collections.singletonList(gone("a")));
        assertEquals(1, count(ops, Type.DELETE));
        apply(phone, ops);
        assertEquals(1, phone.size());
        assertEquals("b", phone.get(0).uid);
        // the same deletion arrives again: nothing happens
        List<Op> again = SyncReconciler.plan(phone, java.util.Collections.singletonList(gone("a")));
        assertTrue(again.isEmpty());
    }

    @Test
    public void aDeletionForAnUnknownSolveDoesNothing() {
        List<Local> phone = new ArrayList<>();
        phone.add(local("a", "ka", "ha", true));
        assertTrue(SyncReconciler.plan(phone, java.util.Collections.singletonList(gone("zzz"))).isEmpty());
    }

    @Test
    public void aDeletedUnsyncedSolveIsNotUsedForLinking() {
        String key = SyncIdentity.linkKey("333", "Normal", 8000, 1700000000000L, "L R");
        List<Local> phone = new ArrayList<>();
        phone.add(local("old", key, "h", false));
        List<Remote> batch = new ArrayList<>();
        batch.add(gone("old"));
        batch.add(live("new", key, "h"));
        List<Op> ops = SyncReconciler.plan(phone, batch);
        assertEquals(1, count(ops, Type.DELETE));
        assertEquals(1, count(ops, Type.INSERT));
        assertEquals(0, count(ops, Type.LINK));
    }

    @Test
    public void changedContentIsUpdatedAndUnchangedContentIsKept() {
        List<Local> phone = new ArrayList<>();
        phone.add(local("a", "ka", "old", true));
        phone.add(local("b", "kb", "same", true));
        List<Remote> batch = new ArrayList<>();
        batch.add(live("a", "ka", "new"));
        batch.add(live("b", "kb", "same"));
        List<Op> ops = SyncReconciler.plan(phone, batch);
        assertEquals(1, count(ops, Type.UPDATE));
        assertEquals(1, count(ops, Type.KEEP));
    }

    @Test
    public void linkKeyIgnoresMillisecondsButNotTheTimeOrScramble() {
        String a = SyncIdentity.linkKey("333", "Normal", 9600, 1700000000999L, "R U");
        assertEquals(a, SyncIdentity.linkKey("333", "Normal", 9600, 1700000000000L, "R U"));
        assertNotEquals(a, SyncIdentity.linkKey("333", "Normal", 9601, 1700000000000L, "R U"));
        assertNotEquals(a, SyncIdentity.linkKey("333", "Normal", 9600, 1700000000000L, "R U'"));
        assertNotEquals(a, SyncIdentity.linkKey("333", "Normal", 9600, 1700000001000L, "R U"));
        assertEquals(SyncIdentity.linkKey("333", "Normal", 1, 1000, "x"), SyncIdentity.linkKey("333", "", 1, 1000, "x"));
    }

    @Test
    public void newUidsAreUniqueAndLegacyUidsKeepTheirOldFormat() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 1000; i++) assertTrue(seen.add(SyncIdentity.newUid()));
        // the exact value older versions sent to the server
        assertEquals("1700000000123-9600-" + SyncIdentity.fnv("B2 D"), SyncIdentity.legacyUid(1700000000123L, 9600, "B2 D"));
        assertFalse(SyncIdentity.legacyUid(1, 2, null).isEmpty());
    }

    @Test
    public void fnvMatchesTheWebsiteFunction() {
        // values computed with the website's implementation (Math.imul, unsigned hex)
        assertEquals("811c9dc5", SyncIdentity.fnv(""));
        assertEquals("e40c292c", SyncIdentity.fnv("a"));
        assertEquals("e70c2de5", SyncIdentity.fnv("b"));
    }
}
