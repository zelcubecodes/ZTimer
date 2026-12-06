package com.hatopigeon.cubictimer.sync;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Decides what to do with the changes that came from the server, without touching any database. The caller then does
 * exactly what the plan says, which makes the rules easy to test and keeps repeated syncing harmless:
 * <ul>
 *   <li>a change for a uid this device has: update it (or ignore it when nothing differs);</li>
 *   <li>a deletion for a uid this device has: delete it, and never bring it back;</li>
 *   <li>a solve this device has never seen: if a solve here has never been synced and is the same solve (same
 *       {@link SyncIdentity#linkKey}), it is <i>linked</i> to the server's uid, one to one; otherwise it is added.</li>
 * </ul>
 * Two real solves with the same time and scramble are never merged: a server solve can be paired with at most one
 * local solve and the other stays a separate solve.
 */
public final class SyncReconciler {
    private SyncReconciler() {
    }

    /** A solve on this device. */
    public static final class Local {
        public long id;
        public String uid;
        public String linkKey;
        public String hash;
        public boolean synced;     // true when the server is known to have a copy under this uid

        public Local(long id, String uid, String linkKey, String hash, boolean synced) {
            this.id = id;
            this.uid = uid;
            this.linkKey = linkKey;
            this.hash = hash;
            this.synced = synced;
        }
    }

    /** One change from the server. */
    public static final class Remote {
        public String uid;
        public boolean deleted;
        public String linkKey;
        public String hash;        // hash of the content as stored on this device's format (date to the second)
        public Object payload;     // whatever the caller needs to build a solve from it

        public Remote(String uid, boolean deleted, String linkKey, String hash, Object payload) {
            this.uid = uid;
            this.deleted = deleted;
            this.linkKey = linkKey;
            this.hash = hash;
            this.payload = payload;
        }
    }

    public enum Type {
        /** Remove the local solve. */ DELETE,
        /** Overwrite the local solve with the server's content. */ UPDATE,
        /** Give the local solve the server's uid, then overwrite it with the server's content when it differs. */ LINK,
        /** Create a new local solve from the server. */ INSERT,
        /** Nothing to change, only remember that the server has this version. */ KEEP
    }

    public static final class Op {
        public final Type type;
        public final Local local;      // null for INSERT
        public final Remote remote;

        Op(Type type, Local local, Remote remote) {
            this.type = type;
            this.local = local;
            this.remote = remote;
        }
    }

    /**
     * @param locals all solves on this device
     * @param remote the changes from the server, oldest first
     * @return the operations in the order they have to be applied
     */
    public static List<Op> plan(List<Local> locals, List<Remote> remote) {
        Map<String, Local> byUid = new HashMap<>();
        Map<String, ArrayDeque<Local>> unlinked = new HashMap<>();
        for (Local l : locals) {
            byUid.put(l.uid, l);
            if (!l.synced) {
                ArrayDeque<Local> q = unlinked.get(l.linkKey);
                if (q == null) unlinked.put(l.linkKey, q = new ArrayDeque<>());
                q.add(l);
            }
        }
        Set<String> deleted = new HashSet<>();
        List<Op> ops = new ArrayList<>();
        for (Remote r : remote) {
            Local mine = byUid.get(r.uid);
            if (r.deleted) {
                deleted.add(r.uid);
                if (mine != null) {
                    ops.add(new Op(Type.DELETE, mine, r));
                    byUid.remove(r.uid);
                    removeFromQueue(unlinked, mine);
                }
                continue;
            }
            if (deleted.contains(r.uid) && mine == null) {
                // deleted earlier in this very batch and then written again: the later change wins
                deleted.remove(r.uid);
            }
            if (mine != null) {
                ops.add(new Op(r.hash.equals(mine.hash) ? Type.KEEP : Type.UPDATE, mine, r));
                continue;
            }
            ArrayDeque<Local> q = unlinked.get(r.linkKey);
            Local match = q == null ? null : q.poll();
            if (match != null) {
                byUid.remove(match.uid);
                match.uid = r.uid;
                byUid.put(r.uid, match);
                ops.add(new Op(Type.LINK, match, r));
            } else {
                ops.add(new Op(Type.INSERT, null, r));
            }
        }
        return ops;
    }

    private static void removeFromQueue(Map<String, ArrayDeque<Local>> unlinked, Local l) {
        ArrayDeque<Local> q = unlinked.get(l.linkKey);
        if (q != null) q.remove(l);
    }
}
