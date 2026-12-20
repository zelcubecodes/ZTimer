package com.hatopigeon.cubictimer.battle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Several players in one room, talking through a fake network. Mirrors tests/battle-room.test.js. */
public class BattleRoomTest {
    private static class World {
        long t = 1000;
        int n = 0;
        final List<Peer> peers = new ArrayList<>();
        final List<Object[]> queue = new ArrayList<>();

        class Peer {
            BattleRoom room;
            String id;
            boolean opened;
        }

        Peer add(String name, final String id) {
            return add(name, id, false);
        }

        Peer add(String name, final String id, boolean host) {
            final Peer p = new Peer();
            p.id = id;
            p.room = new BattleRoom("ABC", id, name, "333", host,
                    m -> queue.add(new Object[]{p, new HashMap<>(m)}),
                    (pz, cb) -> cb.done("SCR" + (++n) + " " + pz),
                    () -> t, null);
            peers.add(p);
            return p;
        }

        void flush() {
            while (!queue.isEmpty()) {
                Object[] e = queue.remove(0);
                for (Peer q : peers) if (q != e[0] && q.opened) {
                    @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) e[1];
                    q.room.onMessage(new HashMap<>(m));
                }
            }
        }

        void open(Peer p) {
            p.opened = true;
            p.room.onLink("open");
            flush();
        }

        void advance(long ms) {
            for (long i = 0; i < ms / 500; i++) {
                t += 500;
                for (Peer p : peers) p.room.tick();
                flush();
            }
        }

        void solve(Peer p, long ms) {
            BattleRoom r = p.room;
            r.pressDown(t);
            t += 600;
            r.arm(t);
            r.release(t);
            t += ms;
            r.pressDown(t);
            flush();
        }
    }

    @Test
    public void roomLifecycle() {
        World w = new World();
        World.Peer a = w.add("Ann", "a1", true), b = w.add("Bob", "b1");
        w.open(a);
        w.advance(1000);
        assertEquals(1, a.room.cur.n);
        assertTrue(a.room.isHost());
        w.open(b);
        w.advance(1000);
        assertEquals(a.room.cur.sc, b.room.cur.sc);
        assertEquals(2, a.room.presentIds().size());
        assertTrue(!b.room.isHost());
        assertEquals("a1", b.room.hostNow());

        w.solve(a, 8000);
        w.solve(b, 9500);
        assertTrue(a.room.allDone());
        assertEquals(8000, b.room.rounds.get(1).res.get("a1").ms);
        w.advance(4000);
        assertEquals(2, a.room.cur.n);
        assertEquals(2, b.room.cur.n);
        assertEquals(a.room.cur.sc, b.room.cur.sc);
        w.advance(2000);
        List<BattleRoom.Row> rows = b.room.standings();
        assertEquals("Ann", rows.get(0).name);
        assertEquals(1, rows.get(0).wins);

        w.solve(a, 7000);
        w.solve(b, 7500);
        a.room.penalty("dnf");
        w.flush();
        assertEquals(1, b.room.rounds.get(2).res.get("a1").dnf);
        w.advance(5000);
        for (BattleRoom.Row r : b.room.standings()) if (r.me) assertEquals(1, r.wins);

        World.Peer c = w.add("Cy", "c1");
        w.open(c);
        w.advance(1500);
        assertEquals(a.room.cur.n, c.room.cur.n);
        assertNotNull(c.room.rounds.get(1).res.get("a1"));
        for (BattleRoom.Row r : c.room.standings()) if (r.name.equals("Ann")) assertEquals(1, r.wins);

        w.solve(a, 6000);
        w.solve(b, 6100);
        w.advance(4000);
        assertEquals(3, a.room.cur.n);
        assertEquals(1, a.room.waitingFor());
        assertTrue(!b.room.next());
        assertTrue(a.room.next());
        w.flush();
        w.advance(500);
        assertEquals(4, c.room.cur.n);
        c.room.close();
        w.flush();
        assertEquals(2, a.room.presentIds().size());
    }

    @Test
    public void simultaneousStartAgreesOnOneScramble() {
        World w = new World();
        World.Peer a = w.add("Ann", "a1", true), b = w.add("Bob", "b1", true);
        a.opened = true;
        b.opened = true;
        a.room.onLink("open");
        b.room.onLink("open");
        w.flush();
        w.advance(3000);
        assertEquals(a.room.cur.sc, b.room.cur.sc);
        assertEquals("a1", a.room.cur.by);
    }

    @Test
    public void newScrambleNeverInterruptsARunningSolve() {
        World w = new World();
        World.Peer a = w.add("Ann", "a1", true), b = w.add("Bob", "b1");
        w.open(a);
        w.advance(1000);
        w.open(b);
        w.advance(1000);
        b.room.pressDown(w.t);
        w.t += 600;
        b.room.arm(w.t);
        b.room.release(w.t);
        w.solve(a, 5000);
        a.room.next();
        w.flush();
        assertEquals(2, b.room.cur.n);
        assertEquals(1, b.room.my.n);
        long t0 = b.room.my.t0;
        w.t += 9000;
        b.room.pressDown(w.t);
        w.flush();
        assertEquals(w.t - t0, a.room.rounds.get(1).res.get("b1").ms);
        w.advance(2000);
        assertEquals(2, b.room.my.n);
    }

    @Test
    public void rubbishIsIgnored() {
        World w = new World();
        World.Peer a = w.add("Ann", "a1");
        w.open(a);
        a.room.onMessage(null);
        a.room.onMessage(new HashMap<String, Object>());
        Map<String, Object> m = new HashMap<>();
        m.put("v", 1);
        m.put("from", "x");
        m.put("t", "scr");
        m.put("n", 1);
        m.put("sc", "R");
        a.room.onMessage(m);
        assertEquals(null, a.room.cur);
        assertTrue(BattleRoom.validCode("ABC12"));
        assertTrue(!BattleRoom.validCode("ab"));
        assertEquals("1:05.43", BattleRoom.fmt(65430));
        assertEquals("8.12", BattleRoom.fmt(8123));
    }

    @Test
    public void joiningAMissingRoomIsRefused() {
        World w = new World();
        World.Peer b = w.add("Bob", "b1");
        w.open(b);
        w.advance(4000);
        assertEquals(null, b.room.cur);
        assertTrue(b.room.missing);
    }

    @Test
    public void hostChangesPuzzleHandsOverAndTimesCanBeTyped() {
        World w = new World();
        World.Peer a = w.add("Ann", "a1", true), b = w.add("Bob", "b1"), c = w.add("Cy", "c1");
        w.open(a);
        w.advance(1000);
        w.open(b);
        w.open(c);
        w.advance(1000);
        assertTrue(!b.room.changePuzzle("222"));
        assertTrue(a.room.changePuzzle("222"));
        w.flush();
        w.advance(500);
        assertEquals("222", b.room.cur.pz);
        assertEquals(2, c.room.cur.n);
        assertTrue(b.room.enter(7340));
        w.flush();
        assertEquals(7340, a.room.rounds.get(2).res.get("b1").ms);
        a.room.close();
        w.queue.clear();
        w.peers.remove(a);
        w.t += 20000;
        w.advance(1000);
        assertEquals("b1", b.room.hostNow());
        assertTrue(b.room.isHost());
        assertEquals("b1", c.room.hostNow());
    }

    @Test
    public void inspectionAndExternalTimersWork() {
        World w = new World();
        World.Peer a = w.add("Ann", "a1", true), b = w.add("Bob", "b1");
        w.open(a);
        w.advance(1000);
        w.open(b);
        w.advance(1000);
        // inspection, then hold from the inspection; letting go too early goes back to the inspection
        assertTrue(a.room.startInspection());
        assertEquals("inspect", a.room.myStat());
        a.room.pressDown(w.t);
        assertEquals("hold", a.room.my.st);
        a.room.release(w.t + 100);
        assertEquals("inspect", a.room.my.st);
        a.room.pressDown(w.t + 200);
        a.room.arm(w.t + 800);
        assertEquals("run", a.room.release(w.t + 900));
        a.room.setInspectionPlusTwo(true);
        w.t += 5000;
        assertTrue(a.room.stopAt(5123));
        w.flush();
        assertEquals(5123, b.room.rounds.get(1).res.get("a1").ms);
        assertEquals(1, b.room.rounds.get(1).res.get("a1").p2);
        // an external timer: hands on, ready, start, stop with its own time
        assertTrue(b.room.extHold());
        assertTrue(b.room.extReady());
        assertTrue(b.room.extStart(w.t));
        assertTrue(b.room.stopAt(8765));
        w.flush();
        assertEquals(8765, a.room.rounds.get(1).res.get("b1").ms);
        // a reset drops a running solve; too long in inspection is a DNF
        w.advance(4000);
        assertEquals(2, a.room.cur.n);
        assertTrue(a.room.startInspection());
        assertTrue(a.room.inspectionDnf());
        w.flush();
        assertEquals(1, b.room.rounds.get(2).res.get("a1").dnf);
        assertTrue(b.room.extHold());
        assertTrue(b.room.extCancel());
        assertEquals("idle", b.room.my.st);
    }

    @Test
    public void redoClearsMyTimeForEverybody() {
        World w = new World();
        World.Peer a = w.add("Ann", "a1", true), b = w.add("Bob", "b1");
        w.open(a);
        w.advance(1000);
        w.open(b);
        w.advance(1000);
        w.solve(a, 9000);
        w.solve(b, 8000);
        assertTrue(a.room.allDone());
        assertTrue(a.room.redo());
        w.flush();
        assertEquals(null, b.room.rounds.get(1).res.get("a1"));
        assertEquals("idle", a.room.my.st);
        assertTrue(!a.room.allDone());
        w.advance(4000);
        assertEquals(1, a.room.cur.n);
        w.solve(a, 7000);
        assertEquals(7000, b.room.rounds.get(1).res.get("a1").ms);
    }

    @Test
    public void creatingARoomWithACodeInUseIsRefused() {
        World w = new World();
        World.Peer a = w.add("Ann", "a1", true), c = w.add("Cy", "c1", true);
        w.open(a);
        w.advance(2000);
        assertTrue(a.room.cur != null);
        w.open(c);
        w.advance(3000);
        assertTrue(c.room.taken);
        assertEquals(null, c.room.cur);
        assertEquals("a1", a.room.hostNow());
    }
}
