/* Tests for the Battle room engine in ztimer-battle.js. Run: node tests/battle-room.test.js */
'use strict';
const assert = require('assert');
const B = require('../ztimer-battle.js');

function world() {
  const W = { t: 1000, peers: [], queue: [], n: 0 };
  W.now = () => W.t;
  W.gen = (pz, cb) => cb('SCR' + (++W.n) + ' ' + pz);
  W.add = (name, id, host) => {
    const p = { id, inbox: null };
    p.room = B.createRoom({ code: 'ABC', id, name, pz: '333', host: !!host, now: W.now, gen: W.gen,
      mk: (code, onMsg, onLink) => { p.onMsg = onMsg; p.onLink = onLink; return { send: m => W.queue.push([p, JSON.parse(JSON.stringify(m))]), close() {} }; } });
    W.peers.push(p); return p;
  };
  W.flush = () => { while (W.queue.length) { const [from, m] = W.queue.shift(); W.peers.forEach(q => { if (q !== from && q.onMsg && !q.deaf) q.onMsg(m); }); } };
  W.open = p => { p.room.start(); p.onLink('open'); W.flush(); };
  W.advance = ms => { for (let i = 0; i < ms / 500; i++) { W.t += 500; W.peers.forEach(p => { if (!p.dead) p.room.tick(); }); W.flush(); } };
  W.solve = (p, ms) => { const r = p.room; r.pressDown(W.t); W.t += 600; r.arm(W.t); r.release(W.t); W.t += ms; r.pressDown(W.t); W.flush(); };
  return W;
}

// 1. the first one in an empty room starts it; the others get the same scramble
{
  const W = world(), a = W.add('Ann', 'a1', true), b = W.add('Bob', 'b1');
  W.open(a); W.advance(1000);
  assert.strictEqual(a.room.cur.n, 1);
  assert.ok(a.room.isHost());
  W.open(b); W.advance(1000);
  assert.strictEqual(b.room.cur.sc, a.room.cur.sc, 'same scramble');
  assert.strictEqual(a.room.presentIds().length, 2);
  assert.strictEqual(b.room.isHost(), false); assert.strictEqual(b.room.hostNow(), 'a1');
  // 2. both solve; times are shared; wins counted after everybody is done
  W.solve(a, 8000); W.solve(b, 9500);
  assert.strictEqual(a.room.allDone(), true);
  assert.strictEqual(b.room.rounds[1].res.a1.ms, 8000);
  W.advance(4000);                         // auto advance by the lowest id
  assert.strictEqual(a.room.cur.n, 2); assert.strictEqual(b.room.cur.n, 2);
  assert.strictEqual(a.room.cur.sc, b.room.cur.sc);
  W.advance(2000);
  const rows = b.room.standings();
  assert.strictEqual(rows[0].name, 'Ann'); assert.strictEqual(rows[0].wins, 1);
  assert.strictEqual(rows.find(r => r.me).wins, 0);
  // 3. +2 and DNF change the result for everybody; a DNF never wins
  W.solve(a, 7000); W.solve(b, 7500);
  a.room.penalty('dnf'); W.flush();
  assert.strictEqual(b.room.rounds[2].res.a1.dnf, 1);
  W.advance(5000);
  assert.strictEqual(b.room.standings().find(r => r.me).wins, 1);
  // 4. a third player joins late and learns the room, the scores and the old rounds
  const c = W.add('Cy', 'c1'); W.open(c); W.advance(1500);
  assert.strictEqual(c.room.cur.n, a.room.cur.n); assert.strictEqual(c.room.cur.sc, a.room.cur.sc);
  assert.ok(c.room.rounds[1] && c.room.rounds[1].res.a1);
  assert.strictEqual(c.room.standings().find(r => r.name === 'Ann').wins, 1);
  // 5. the room waits for the slow one, and "next" is possible once I am done
  W.solve(a, 6000); W.solve(b, 6100);
  W.advance(4000);
  assert.strictEqual(a.room.cur.n, 3, 'must wait for Cy');
  assert.strictEqual(a.room.waitingFor(), 1);
  assert.strictEqual(b.room.next(), false, 'only the host can skip ahead');
  assert.strictEqual(a.room.next(), true); W.flush(); W.advance(500);
  assert.strictEqual(c.room.cur.n, 4);
  // 6. somebody leaves: the others do not wait for them
  c.room.close(); W.flush();
  assert.strictEqual(a.room.presentIds().length, 2);
}

// 7. two people start the same room at the same moment: everybody ends up on one scramble
{
  const W = world(), a = W.add('Ann', 'a1', true), b = W.add('Bob', 'b1', true);
  a.room.start(); b.room.start(); a.onLink('open'); b.onLink('open');
  W.advance(3000);
  assert.strictEqual(a.room.cur.sc, b.room.cur.sc, 'tie broken the same way');
  assert.strictEqual(a.room.cur.by, 'a1');
}

// 8. a new scramble never interrupts a solve in progress
{
  const W = world(), a = W.add('Ann', 'a1', true), b = W.add('Bob', 'b1');
  W.open(a); W.advance(1000); W.open(b); W.advance(1000);
  b.room.pressDown(W.t); W.t += 600; b.room.arm(W.t); b.room.release(W.t);   // Bob is running
  W.solve(a, 5000);
  a.room.next(); W.flush();
  assert.strictEqual(a.room.cur.n, 2);
  assert.strictEqual(b.room.cur.n, 2);
  assert.strictEqual(b.room.my.n, 1, 'still solving round 1');
  W.t += 9000; const t0 = b.room.my.t0; b.room.pressDown(W.t); W.flush();
  assert.strictEqual(a.room.rounds[1].res.b1.ms, Math.round(W.t - t0), 'late result still counts for its own scramble');
  W.advance(2000);
  assert.strictEqual(b.room.my.n, 2, 'then moves on');
}

// 9. rubbish messages are ignored
{
  const W = world(), a = W.add('Ann', 'a1'); W.open(a);
  [null, {}, { v: 2 }, { v: 2, from: 5 }, { v: 2, from: 'x', t: 'scr', n: 1, sc: 5 }, { v: 2, from: 'x', t: 'res', n: 'q' }, { v: 1, from: 'x', t: 'scr', n: 1, sc: 'R' }]
    .forEach(m => a.onMsg(m));
  assert.strictEqual(a.room.cur, null);
  assert.ok(B.validCode('ABC12') && !B.validCode('ab') && !B.validCode('a b c'));
  assert.strictEqual(B.fmt(65430), '1:05.43'); assert.strictEqual(B.fmt(8123), '8.12');
}

// 10. joining a room that does not exist: nothing is created, the joiner is told
{
  const W = world(), b = W.add('Bob', 'b1'); W.open(b); W.advance(4000);
  assert.strictEqual(b.room.cur, null); assert.strictEqual(b.room.missing, true);
}
// 11. host changes the puzzle; the host leaves and the next one takes over; typing a time
{
  const W = world(), a = W.add('Ann', 'a1', true), b = W.add('Bob', 'b1'), c = W.add('Cy', 'c1');
  W.open(a); W.advance(1000); W.open(b); W.open(c); W.advance(1000);
  assert.strictEqual(b.room.changePuzzle('222'), false, 'not the host');
  assert.strictEqual(a.room.changePuzzle('222'), true); W.flush(); W.advance(500);
  assert.strictEqual(b.room.cur.pz, '222'); assert.strictEqual(c.room.cur.n, 2);
  assert.strictEqual(b.room.enter(7340), true); W.flush();
  assert.strictEqual(a.room.rounds[2].res.b1.ms, 7340);
  a.room.close(); a.dead = true; W.queue.length = 0; a.deaf = true;
  W.t += 20000; W.advance(1000);
  assert.strictEqual(b.room.hostNow(), 'b1'); assert.strictEqual(b.room.isHost(), true); assert.strictEqual(c.room.hostNow(), 'b1');
  assert.strictEqual(b.room.standings()[0].host || b.room.standings().some(r => r.host && r.me), true);
}
// 12. redo clears my time for everybody; inspection shows as "Getting ready"
{
  const W = world(), a = W.add('Ann', 'a1', true), b = W.add('Bob', 'b1');
  W.open(a); W.advance(1000); W.open(b); W.advance(1000);
  W.solve(a, 9000); W.solve(b, 8000);
  assert.strictEqual(a.room.allDone(), true);
  assert.strictEqual(a.room.redo(), true); W.flush();
  assert.strictEqual(b.room.rounds[1].res.a1, undefined, 'cleared for the others');
  assert.strictEqual(a.room.my.st, 'idle'); assert.strictEqual(a.room.allDone(), false);
  W.advance(4000); assert.strictEqual(a.room.cur.n, 1, 'the room waits for the redo');
  W.solve(a, 7000); assert.strictEqual(b.room.rounds[1].res.a1.ms, 7000);
  W.advance(4000); assert.strictEqual(a.room.cur.n, 2);
  assert.strictEqual(a.room.startInspection(), true); W.flush();
  assert.strictEqual(a.room.myStat(), 'inspect');
  a.room.pressDown(W.t); assert.strictEqual(a.room.my.st, 'hold');
  a.room.release(W.t + 50); assert.strictEqual(a.room.my.st, 'inspect');
  assert.strictEqual(a.room.inspectionDnf(), true); W.flush();
  assert.strictEqual(b.room.rounds[2].res.a1.dnf, 1);
}
// 13. the real timer drives the solve
{
  const W = world(), a = W.add('Ann', 'a1', true), b = W.add('Bob', 'b1');
  W.open(a); W.advance(1000); W.open(b); W.advance(1000);
  assert.strictEqual(a.room.extHold(), true); assert.strictEqual(a.room.myStat(), 'ready'); // holding without inspection is not inspecting
  assert.strictEqual(a.room.extStart(W.t), true); assert.strictEqual(a.room.myStat(), 'solving');
  assert.strictEqual(a.room.finishExternal(7654, 0, 0), true); W.flush();
  assert.strictEqual(b.room.rounds[1].res.a1.ms, 7654);
  assert.strictEqual(a.room.setPenaltyExternal(1, 0), true); W.flush();
  assert.strictEqual(b.room.rounds[1].res.a1.p2, 1);
  assert.strictEqual(a.room.setPenaltyExternal(0, 1), true); W.flush();
  assert.strictEqual(b.room.rounds[1].res.a1.dnf, 1);
  // a solve the engine never saw start (typed time, or a missed status) still counts
  assert.strictEqual(b.room.finishExternal(9100, 0, 0), true); W.flush();
  assert.strictEqual(a.room.rounds[1].res.b1.ms, 9100);
  // cancelling a hold
  W.advance(4000);
  assert.strictEqual(a.room.extHold(), true); assert.strictEqual(a.room.extCancel(), true); assert.strictEqual(a.room.my.st, 'idle');
}
// 14. creating a room with a code that is already in use is refused
{
  const W = world(), a = W.add('Ann', 'a1', true), c = W.add('Cy', 'c1', true);
  W.open(a); W.advance(2000); assert.ok(a.room.cur);
  W.open(c); W.advance(3000);
  assert.strictEqual(c.room.taken, true); assert.strictEqual(c.room.cur, null);
  assert.strictEqual(a.room.hostNow(), 'a1');
}
console.log('battle-room: all tests passed');
