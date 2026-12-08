/* Timing of ztimer-sync.js with large histories (informational). Run: node tests/sync-perf.test.js
   Original header: tests for ztimer-sync.js against an in-memory fake of the Supabase functions. Run: node tests/sync-web.test.js */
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

(async()=>{
  const S=makeServer(), W=makeWeb(S);
  for (const N of [15400, 39000]) {
    const list=[]; for(let i=0;i<N;i++) list.push([[0,9000+(i%4000)],'R U F'+i+' B2',(i%7)?'':'c',1600000000+i*40]);
    W.sessions={'1':{name:'3x3x3 / Normal',scr:'333',times:list}}; localStorage.ztSync=undefined; delete localStorage.ztSync;
    delete require.cache[require.resolve('../ztimer-sync.js')]; require('../ztimer-sync.js');
    ZTSync.setCode('AAAAA-BBBBB-CCCCC-DDDDD');
    let t=Date.now(); const r1=await ZTSync.sync(W.B); const t1=Date.now()-t;
    t=Date.now(); const r2=await ZTSync.sync(W.B); const t2=Date.now()-t;
    console.log(N,'solves: first sync',t1,'ms (sent',r1.sent+'), repeat sync',t2,'ms (sent',r2.sent+')', 'state size', Math.round(localStorage.ztSync.length/1024),'KB');
  }
})();
