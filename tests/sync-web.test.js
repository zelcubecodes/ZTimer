/* Tests for ztimer-sync.js against an in-memory fake of the Supabase functions. Run: node tests/sync-web.test.js */
'use strict';
const assert = require('assert');
const fs = require('fs');
const path = require('path');

/* ---------- fake server (same rules as supabase/ztimer_sync.sql v6) ---------- */
function makeServer() {
  const S = { rows: {}, seq: 0, calls: 0 };
  S.rpc = function (fn, body) {
    S.calls++;
    if (fn === 'zt_poll') return { ok: true, changed: true };
    if (fn === 'zt_settings') return { ok: true, settings: {}, at: 0 };
    const since = body.p_since === null ? 0 : Number(body.p_since);
    const now = ++S.seq; const uploaded = {};
    (body.p_solves || []).forEach(function (s) {
      const ex = S.rows[s.uid];
      const del = !!s.deleted;
      const zombie = !del && ex && ex.deleted && (body.p_since === null || ex.at > since);
      const k = ++S.seq;
      if (del) S.rows[s.uid] = Object.assign({}, ex || { puzzle: 'other', category: 'Normal', time: 0, penalty: 0, date: 0, scramble: '', comment: '', history: false }, { uid: s.uid, deleted: true, at: k });
      else if (zombie) S.rows[s.uid] = Object.assign({}, ex, { deleted: true, at: now - 0.5 });
      else { S.rows[s.uid] = { uid: s.uid, puzzle: s.puzzle, category: s.category || 'Normal', time: s.time, penalty: s.penalty || 0, date: s.date, scramble: s.scramble || '', comment: s.comment || '', history: !!s.history, deleted: false, at: k }; uploaded[s.uid] = 1; }
      if (!zombie) uploaded[s.uid] = 1;
    });
    const out = Object.values(S.rows).filter(r => r.at > since && !uploaded[r.uid] ).sort((a, b) => a.at - b.at);
    const last = Math.max(now, ...Object.values(uploaded).map(() => S.seq));
    return { ok: true, nick: null, solves: out.map(r => ({ uid: r.uid, puzzle: r.puzzle, category: r.category, time: r.time, penalty: r.penalty, date: r.date, scramble: r.scramble, comment: r.comment, history: r.history, deleted: r.deleted })), more: false, server_time: String(S.seq) };
  };
  S.live = () => Object.values(S.rows).filter(r => !r.deleted);
  return S;
}

/* ---------- fake browser + csTimer ---------- */
function makeWeb(server) {
  const W = { sessions: {}, nextV: 1 };
  global.window = global; global.localStorage = {};
  global.ZT_SYNC_CONFIG = { url: 'http://x', key: 'k' };
  global.kernel = { getProp: () => JSON.stringify(Object.fromEntries(Object.entries(W.sessions).map(([v, s]) => [v, { opt: { scrType: s.scr } }]))) };
  global.storage = { get: (i) => Promise.resolve(W.sessions[i] ? W.sessions[i].times : []) };
  global.fetch = (url, o) => { const fn = url.split('/').pop(); const j = server.rpc(fn, JSON.parse(o.body)); return Promise.resolve({ ok: true, json: () => Promise.resolve(j) }); };
  W.B = {
    sessionsList: () => Object.entries(W.sessions).map(([v, s]) => ({ v, name: s.name })),
    parseSess: (n) => n.split(' / '),
    puzzleName: (t) => t === '333' ? '3x3x3' : t,
    findSess: (n) => { const e = Object.entries(W.sessions).find(([, s]) => s.name === n); return e ? { v: e[0], name: n } : null; },
    sessSel: () => ({ find: () => ({ text: () => '3x3x3 / Normal' }) }),
    goSession: () => {},
    replaceSession: (v, name, scr, out, cb) => { if (v == null) v = String(W.nextV++); W.sessions[v] = { name, scr, times: out }; cb(); },
    removeSession: (v, cb) => { delete W.sessions[v]; cb(); },
    settingsSync: null
  };
  W.add = (v, name, scr, list) => { W.sessions[v] = { name, scr, times: list }; W.nextV = Math.max(W.nextV, +v + 1); };
  W.count = () => Object.values(W.sessions).reduce((n, s) => n + s.times.length, 0);
  delete require.cache[require.resolve('../ztimer-sync.js')];
  require('../ztimer-sync.js');
  return W;
}
const entry = (t, scr, ts, cmt) => [[0, t], scr, cmt || '', ts];
let tests = 0; async function T(name, fn) { await fn(); tests++; console.log('PASS ' + name); }
const CODE = 'AAAAA-BBBBB-CCCCC-DDDDD';

(async () => {
  await T('first sync uploads once, second sync uploads nothing', async () => {
    const S = makeServer(), W = makeWeb(S);
    const list = []; for (let i = 0; i < 100; i++) list.push(entry(10000 + i, 'R U F' + i, 1700000000 + i * 30));
    W.add('1', '3x3x3 / Normal', '333', list);
    ZTSync.setCode(CODE);
    let r = await ZTSync.sync(W.B); assert.strictEqual(r.sent, 100); assert.strictEqual(S.live().length, 100);
    r = await ZTSync.sync(W.B); assert.strictEqual(r.sent, 0); assert.strictEqual(S.live().length, 100); assert.strictEqual(W.count(), 100);
  });

  await T('phone solves (millisecond dates) arrive once and stay once, also after the code is entered again', async () => {
    const S = makeServer(), W = makeWeb(S);
    W.add('1', '3x3x3 / Normal', '333', [entry(11000, 'B2 D2 L', 1700000000)]);
    ZTSync.setCode(CODE); await ZTSync.sync(W.B);
    for (let i = 0; i < 50; i++) S.rpc('zt_sync', { p_since: null, p_solves: [{ uid: 'phone-' + i, puzzle: '333', category: 'Normal', time: 9000 + i, penalty: 0, date: 1700100000123 + i * 60000 + 7, scramble: "U R' F" + i }] });
    await ZTSync.sync(W.B); assert.strictEqual(W.count(), 51); assert.strictEqual(S.live().length, 51);
    await ZTSync.sync(W.B); assert.strictEqual(W.count(), 51);
    // entering the code again forgets what was synced; everything must be recognised, not duplicated
    ZTSync.setCode(CODE); await ZTSync.sync(W.B);
    assert.strictEqual(W.count(), 51, 'web rows'); assert.strictEqual(S.live().length, 51, 'server rows');
    await ZTSync.sync(W.B); assert.strictEqual(W.count(), 51); assert.strictEqual(S.live().length, 51);
  });

  await T('losing all sync memory (new code entry after sign out) still adds nothing twice', async () => {
    const S = makeServer(), W = makeWeb(S);
    const list = []; for (let i = 0; i < 30; i++) list.push(entry(12000 + i, 'F R U' + i, 1700000000 + i * 40));
    W.add('1', '3x3x3 / Normal', '333', list);
    ZTSync.setCode(CODE); await ZTSync.sync(W.B);
    for (let i = 0; i < 20; i++) S.rpc('zt_sync', { p_since: null, p_solves: [{ uid: 'p' + i, puzzle: '333', category: 'Normal', time: 8000 + i, penalty: 0, date: 1700200000999 + i * 50000, scramble: 'L D' + i + ' R' }] });
    await ZTSync.sync(W.B);
    ZTSync.signOut(); ZTSync.setCode(CODE);
    await ZTSync.sync(W.B); await ZTSync.sync(W.B);
    assert.strictEqual(W.count(), 50); assert.strictEqual(S.live().length, 50);
  });

  await T('an interrupted sync (changes applied, nothing saved) does not duplicate on the next try', async () => {
    const S = makeServer(), W = makeWeb(S);
    W.add('1', '3x3x3 / Normal', '333', [entry(11000, 'B2 D2 L', 1700000000)]);
    ZTSync.setCode(CODE); await ZTSync.sync(W.B);
    for (let i = 0; i < 10; i++) S.rpc('zt_sync', { p_since: null, p_solves: [{ uid: 'p' + i, puzzle: '333', category: 'Normal', time: 8000 + i, penalty: 0, date: 1700200000500 + i * 50000, scramble: 'L D' + i + ' R' }] });
    const saved = localStorage.ztSync;
    await ZTSync.sync(W.B); assert.strictEqual(W.count(), 11);
    localStorage.ztSync = saved;                       // as if the page was closed before the state was saved
    delete require.cache[require.resolve('../ztimer-sync.js')]; require('../ztimer-sync.js');
    await ZTSync.sync(W.B); await ZTSync.sync(W.B);
    assert.strictEqual(W.count(), 11); assert.strictEqual(S.live().length, 11);
  });

  await T('deleting on the website deletes on the server and stays deleted', async () => {
    const S = makeServer(), W = makeWeb(S);
    const list = []; for (let i = 0; i < 10; i++) list.push(entry(10000 + i, 'R' + i + ' U F', 1700000000 + i * 30));
    W.add('1', '3x3x3 / Normal', '333', list);
    ZTSync.setCode(CODE); await ZTSync.sync(W.B);
    W.sessions['1'].times.splice(3, 1);
    await ZTSync.sync(W.B); assert.strictEqual(S.live().length, 9);
    await ZTSync.sync(W.B); await ZTSync.sync(W.B); assert.strictEqual(S.live().length, 9); assert.strictEqual(W.count(), 9);
  });

  await T('a deletion made on the phone (even long after) reaches the website and does not come back', async () => {
    const S = makeServer(), W = makeWeb(S);
    for (let i = 0; i < 5; i++) S.rpc('zt_sync', { p_since: null, p_solves: [{ uid: 'p' + i, puzzle: '333', category: 'Normal', time: 8000 + i, penalty: 0, date: 1700200000500 + i * 50000, scramble: 'L D' + i + ' R' }] });
    ZTSync.setCode(CODE); await ZTSync.sync(W.B); assert.strictEqual(W.count(), 5);
    S.rpc('zt_sync', { p_since: null, p_solves: [{ uid: 'p2', deleted: true, puzzle: 'other', time: 0, date: 0 }] });
    await ZTSync.sync(W.B); assert.strictEqual(W.count(), 4);
    await ZTSync.sync(W.B); await ZTSync.sync(W.B); assert.strictEqual(W.count(), 4); assert.strictEqual(S.live().length, 4);
    // a stale phone uploads the deleted solve again: the server keeps it deleted
    S.rpc('zt_sync', { p_since: '1', p_solves: [{ uid: 'p2', puzzle: '333', category: 'Normal', time: 8002, penalty: 0, date: 1700200100500, scramble: 'L D2 R' }] });
    assert.strictEqual(S.live().length, 4);
    await ZTSync.sync(W.B); assert.strictEqual(W.count(), 4);
  });

  await T('two real solves with the same time and scramble (different seconds) both sync and both stay', async () => {
    const S = makeServer(), W = makeWeb(S);
    W.add('1', '3x3x3 / Normal', '333', [entry(11000, 'R U R U', 1700000000), entry(11000, 'R U R U', 1700000500)]);
    ZTSync.setCode(CODE); await ZTSync.sync(W.B); await ZTSync.sync(W.B);
    assert.strictEqual(S.live().length, 2); assert.strictEqual(W.count(), 2);
  });

  await T('rows identical down to the second are held back, not uploaded or deleted; removal is explicit', async () => {
    const S = makeServer(), W = makeWeb(S);
    const a = entry(11000, 'R U R U', 1700000000);
    W.add('1', '3x3x3 / Normal', '333', [a, a.slice(), a.slice(), entry(9000, 'F F F F', 1700000100)]);
    ZTSync.setCode(CODE); const r = await ZTSync.sync(W.B);
    assert.strictEqual(r.held, 2); assert.strictEqual(S.live().length, 2); assert.strictEqual(W.count(), 4, 'nothing deleted by sync');
    const d = await ZTSync.findDuplicates(W.B); assert.strictEqual(d.extra, 2);
    assert.strictEqual(await ZTSync.removeDuplicates(W.B), 2); assert.strictEqual(W.count(), 2);
    await ZTSync.sync(W.B); assert.strictEqual(S.live().length, 2);
  });

  await T('editing a comment on the website updates the same solve', async () => {
    const S = makeServer(), W = makeWeb(S);
    W.add('1', '3x3x3 / Normal', '333', [entry(11000, 'R U R U', 1700000000)]);
    ZTSync.setCode(CODE); await ZTSync.sync(W.B);
    W.sessions['1'].times[0][2] = 'nice';
    const r = await ZTSync.sync(W.B); assert.strictEqual(r.sent, 1);
    assert.strictEqual(S.live().length, 1); assert.strictEqual(S.live()[0].comment, 'nice');
  });

  await T('the phone editing a solve updates it on the website instead of adding another', async () => {
    const S = makeServer(), W = makeWeb(S);
    S.rpc('zt_sync', { p_since: null, p_solves: [{ uid: 'p0', puzzle: '333', category: 'Normal', time: 8000, penalty: 0, date: 1700200000500, scramble: 'L D R U' }] });
    ZTSync.setCode(CODE); await ZTSync.sync(W.B);
    S.rpc('zt_sync', { p_since: null, p_solves: [{ uid: 'p0', puzzle: '333', category: 'Normal', time: 8000, penalty: 2, date: 1700200000500, scramble: 'L D R U', comment: 'dnf' }] });
    await ZTSync.sync(W.B); await ZTSync.sync(W.B);
    assert.strictEqual(W.count(), 1); assert.strictEqual(W.sessions['1'].times[0][0][0], -1); assert.strictEqual(W.sessions['1'].times[0][2], 'dnf');
    assert.strictEqual(S.live().length, 1);
  });

  await T('duplicate categories are merged without losing or changing a solve, and sync stays quiet', async () => {
    const S = makeServer(), W = makeWeb(S);
    W.add('1', '3x3x3 / Normal', '333', [entry(10000, 'A B C D1', 1700000000), entry(10001, 'A B C D2', 1700000060)]);
    W.add('2', '3x3x3 / Normal', '333', [entry(10002, 'A B C D3', 1700000030)]);
    W.add('3', '3x3x3 / normal', '333', [entry(10003, 'A B C D4', 1700000090)]);   // a different name: never merged
    W.add('4', '2x2x2 / Normal', '222so', [entry(3000, 'R U R U2', 1700000120)]);  // another puzzle: never merged
    W.add('5', '3x3x3 / Normal', '333oh', [entry(20000, 'A B C D5', 1700000150)]);  // same name, other puzzle type: never merged
    ZTSync.setCode(CODE); await ZTSync.sync(W.B);
    const before = S.live().map(r => r.uid).sort();
    const f = await ZTSync.categories.find(W.B); assert.strictEqual(f.length, 1); assert.strictEqual(f[0].solves, 3);
    const r = await ZTSync.categories.merge(W.B, (b) => { assert.strictEqual(b.length, 1); });
    assert.strictEqual(r.merged, 1); assert.strictEqual(r.moved, 3);
    const names = Object.values(W.sessions).map(s => s.name).sort();
    assert.deepStrictEqual(names, ['2x2x2 / Normal', '3x3x3 / Normal', '3x3x3 / Normal', '3x3x3 / normal']);   // one merged 3x3x3 + the one-handed one
    const merged = Object.values(W.sessions).find(s => s.scr === '333' && s.name === '3x3x3 / Normal');
    assert.deepStrictEqual(merged.times.map(t => t[0][1]), [10000, 10002, 10001], 'all three solves, in time order');
    assert.strictEqual(W.count(), 6);
    const x = await ZTSync.sync(W.B); assert.strictEqual(x.sent, 0, 'moving solves between sessions uploads nothing');
    assert.deepStrictEqual(S.live().map(r => r.uid).sort(), before);
    assert.strictEqual((await ZTSync.categories.find(W.B)).length, 0);
  });

  await T('a merge that does not add up leaves everything as it was', async () => {
    const S = makeServer(), W = makeWeb(S);
    W.add('1', '3x3x3 / Normal', '333', [entry(10000, 'A B C D1', 1700000000)]);
    W.add('2', '3x3x3 / Normal', '333', [entry(10002, 'A B C D3', 1700000030)]);
    const orig = W.B.replaceSession; W.B.replaceSession = (v, n, s2, out, cb) => orig(v, n, s2, out.slice(1), cb);   // simulates a lossy import
    const r = await ZTSync.categories.merge(W.B);
    assert.strictEqual(r.merged, 0); assert.strictEqual(r.skipped, 1);
    assert.ok(W.sessions['1'] && W.sessions['2'], 'the original sessions are still there');
  });

  await T('the legacy session called 1 and a named Normal session are one category', async () => {
    const S = makeServer(), W = makeWeb(S);
    W.add('1', '1', '333', [entry(10000, 'A B C D1', 1700000000)]);
    W.add('2', '3x3x3 / Normal', '333', [entry(10002, 'A B C D3', 1700000030)]);
    const r = await ZTSync.categories.merge(W.B);
    assert.strictEqual(r.merged, 1); assert.strictEqual(Object.keys(W.sessions).length, 1); assert.strictEqual(W.count(), 2);
    assert.strictEqual(Object.values(W.sessions)[0].name, '3x3x3 / Normal');
  });

  console.log(tests + ' passed');
})().catch(e => { console.error('FAIL', e); process.exit(1); });
