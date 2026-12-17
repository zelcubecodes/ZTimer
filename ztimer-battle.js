/* ZTimer Battle rooms, like the rooms in csTimer.
   Pick a room code and join. Everybody in the same room gets the same scramble and solves it on their own timer.
   Times show up for everyone as they come in. When everybody has finished (or someone taps "Next scramble")
   the room moves on to a new scramble. There are no formats and no host: anyone can come and go.
   Messages travel over Supabase Realtime "broadcast" (the project the sync already uses). Nothing is stored on the
   server, so no SQL has to be run. With no server set up, tabs of the same browser can still share a room (for testing).
   The Android app speaks the same protocol (BattleRoom.java), so phones and browsers can share a room.
   Copyright (C) 2026 Zel (ZelCubes), GPL-3.0. */
(function (G) {
  'use strict';

  /* ---------------------------------------------------------------- shared facts */
  /* [title, key used in messages (same in the app), csTimer id] */
  var PUZZLES = [
    ['3x3x3', '333', '333'], ['2x2x2', '222', '222so'], ['4x4x4', '444', '444wca'], ['5x5x5', '555', '555wca'],
    ['6x6x6', '666', '666wca'], ['7x7x7', '777', '777wca'], ['Megaminx', 'mega', 'mgmp'], ['Pyraminx', 'pyra', 'pyrso'],
    ['Skewb', 'skewb', 'skbso'], ['Clock', 'clock', 'clkwca'], ['Square-1', 'sq1', 'sqrs'], ['3x3x3 one-handed', '333oh', '333oh'],
    ['3x3x3 blindfolded', '333bld', '333ni'], ['4x4x4 blindfolded', '444bld', '444bld'], ['5x5x5 blindfolded', '555bld', '555bld'], ['FTO', 'fto', 'ftoso']
  ];
  function puzzleByKey(k) { for (var i = 0; i < PUZZLES.length; i++) if (PUZZLES[i][1] === k) return PUZZLES[i]; return null; }
  function puzzleByCs(id) { for (var i = 0; i < PUZZLES.length; i++) if (PUZZLES[i][2] === id) return PUZZLES[i]; return null; }
  function validCode(c) { return /^[0-9a-zA-Z]{3,20}$/.test(c || ''); }
  function randomCode() { var a = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789', c = ''; for (var i = 0; i < 5; i++) c += a.charAt(Math.floor(Math.random() * a.length)); return c; }
  function rid() { return Math.random().toString(36).slice(2, 10) + Math.random().toString(36).slice(2, 6); }
  function fmt(ms) {
    if (ms === Infinity || ms == null) return 'DNF';
    var t = Math.floor(ms / 10) / 100;
    if (t >= 60) { var m = Math.floor(t / 60); var s = (t - m * 60).toFixed(2); return m + ':' + (s.length < 5 ? '0' : '') + s; }
    return t.toFixed(2);
  }
  function eff(r) { if (!r) return null; return r.dnf ? Infinity : r.ms + (r.p2 ? 2000 : 0); }
  function fmtRes(r) { if (!r) return ''; return r.dnf ? 'DNF' : fmt(eff(r)) + (r.p2 ? ' (+2)' : ''); }
  function dict() { return Object.create(null); }
  function int(x) { x = +x; return isFinite(x) ? Math.floor(x) : 0; }

  var HOLD_MS = 500;       /* hold before the timer is armed */
  var PRESENT_MS = 15000;  /* seen within this long = in the room */
  var AWAY_MS = 60000;     /* gone for this long = dropped from the list */
  var PING_MS = 4000;
  var HELLO_MS = 1500;     /* ask the room for its state this often until we have a scramble */
  var START_MS = 2500;     /* nobody answered in this long: the room is empty, we start it */
  var AUTO_MS = 3000;      /* everybody finished: next scramble after this long */
  var ADOPT_MS = 1500;     /* keep showing my own time at least this long before a new scramble replaces it */
  var KEEP = 60;           /* rounds remembered */

  /* ---------------------------------------------------------------- the room engine (no screen, easy to test) */
  /* o: { code, id, name, pz, mk(code,onMsg,onLink), gen(pz,cb), now(), onChange() } */
  function createRoom(o) {
    var now = o.now || Date.now, tp = null, closed = false;
    var R = {
      code: o.code, id: o.id, name: (o.name || 'Cuber').slice(0, 16), pz: puzzleByKey(o.pz) ? o.pz : '333',
      link: 'connecting', err: '', note: '', players: dict(), names: dict(), cur: null, rounds: dict(), my: blank(0, ''),
      autoAt: 0, openedAt: 0, lastPing: 0, lastHello: 0, lastResync: 0, proposing: false
    };
    R.names[R.id] = R.name;

    function blank(n, sc) { return { n: n, sc: sc, st: 'idle', t0: 0, holdAt: 0, ms: 0, p2: 0, dnf: 0, doneAt: 0 }; }
    function changed() { if (o.onChange) o.onChange(); }
    function send(m) { m.v = 2; m.from = R.id; m.name = R.name; if (tp && R.link === 'open') { try { tp.send(m); } catch (e) {} } }
    function myStat() { var s = R.my.st; return s === 'run' ? 'solving' : s === 'done' ? 'solved' : (s === 'hold' || s === 'armed') ? 'inspect' : 'ready'; }
    function pushStat() { send({ t: 'stat', st: myStat() }); }
    function sendHello() { R.lastHello = now(); send({ t: 'hello' }); }

    function onLink(st, reason) {
      if (closed) return;
      R.link = st; R.err = st === 'error' ? (reason || '') : '';
      if (st === 'open') {
        R.openedAt = now(); R.lastPing = now(); sendHello();
        if (R.cur && R.my.n === R.cur.n && R.my.st === 'done') setMyRes();
      }
      changed();
    }

    /* ---- who is here */
    function presentIds() {
      var t = now(), ids = [R.id];
      Object.keys(R.players).forEach(function (id) { if (t - R.players[id].seen <= PRESENT_MS) ids.push(id); });
      return ids.sort();
    }
    function nameOf(id) { return R.names[id] || 'Cuber'; }
    function roundRes(n) { var r = R.rounds[n]; return r ? r.res : null; }
    function allDone() {
      if (!R.cur) return false;
      var res = roundRes(R.cur.n) || dict();
      return presentIds().every(function (id) { return !!res[id]; });
    }

    /* ---- rounds */
    function addRound(n, sc, pz) {
      var r = R.rounds[n];
      if (!r || r.sc !== sc) r = R.rounds[n] = { n: n, sc: sc, pz: pz, res: dict() };
      return r;
    }
    function prune() {
      if (!R.cur) return;
      Object.keys(R.rounds).forEach(function (k) { if (+k < R.cur.n - KEEP) delete R.rounds[k]; });
    }
    function setCur(c) {
      R.cur = c; addRound(c.n, c.sc, c.pz); R.autoAt = 0; R.note = ''; prune(); syncMy(); changed();
    }
    function syncMy() {
      if (!R.cur) return;
      var m = R.my;
      if (m.n === R.cur.n && m.sc === R.cur.sc) return;
      if (m.st === 'run') return;                                  /* finish this solve first */
      if (m.st === 'done' && now() - m.doneAt < ADOPT_MS) return;  /* let me see my time */
      R.my = blank(R.cur.n, R.cur.sc); pushStat();
    }
    function adoptScr(c, by) {
      var n = int(c.n);
      if (n < 1 || typeof c.sc !== 'string' || !c.sc || c.sc.length > 5000) return;
      var pz = puzzleByKey(c.pz) ? c.pz : '333';
      if (!R.cur || n > R.cur.n) { setCur({ n: n, sc: c.sc, pz: pz, by: by }); return; }
      if (n === R.cur.n) {
        if (c.sc === R.cur.sc) { if (by < R.cur.by) R.cur.by = by; return; }
        /* two people started the same round at the same moment: the lower id wins, if I have not started yet */
        if (by < R.cur.by && (R.my.n !== n || R.my.st === 'idle')) {
          delete R.rounds[n]; R.my = blank(0, ''); setCur({ n: n, sc: c.sc, pz: pz, by: by });
        }
      }
    }
    function propose(n) {
      if (R.proposing) return;
      R.proposing = true; R.note = 'Getting a scramble…'; changed();
      var pz = R.cur ? R.cur.pz : R.pz;
      o.gen(pz, function (sc) {
        R.proposing = false; R.note = '';
        if (closed) return;
        if (!sc) { R.note = 'Could not make a scramble. Try again.'; changed(); return; }
        if (R.cur && R.cur.n >= n) { changed(); return; }          /* somebody else was faster */
        send({ t: 'scr', n: n, sc: sc, pz: pz });
        setCur({ n: n, sc: sc, pz: pz, by: R.id });
      });
    }
    function next() {
      if (!R.cur || R.my.n !== R.cur.n || R.my.st !== 'done') return false;
      R.my.doneAt = 0; propose(R.cur.n + 1); return true;
    }

    /* ---- results */
    function setMyRes() {
      var m = R.my, r = R.rounds[m.n];
      if (!r || r.sc !== m.sc) return;
      r.res[R.id] = { ms: m.ms, p2: m.p2, dnf: m.dnf };
      send({ t: 'res', n: m.n, sc: m.sc, ms: m.ms, p2: m.p2, dnf: m.dnf });
      changed();
    }
    function readRes(a) {
      if (!a || typeof a !== 'object') return null;
      var ms = +(a.ms != null ? a.ms : a[0]), p2 = +(a.p2 != null ? a.p2 : a[1]) ? 1 : 0, dnf = +(a.dnf != null ? a.dnf : a[2]) ? 1 : 0;
      if (!isFinite(ms) || ms < 0 || ms > 86400000) return null;
      return { ms: Math.round(ms), p2: p2, dnf: dnf };
    }

    /* ---- messages from the others */
    function resync() { var t = now(); if (t - R.lastResync > 3000) { R.lastResync = t; sendHello(); } }
    function histOut() {
      var out = [], ns = Object.keys(R.rounds).map(Number).sort(function (a, b) { return b - a; }).slice(0, KEEP);
      ns.forEach(function (n) {
        var r = R.rounds[n], res = {};
        Object.keys(r.res).forEach(function (id) { var x = r.res[id]; res[id] = [x.ms, x.p2, x.dnf]; });
        out.push({ n: n, sc: r.sc, pz: r.pz, res: res });
      });
      return out;
    }
    function namesOut() { var o2 = {}; Object.keys(R.names).forEach(function (id) { o2[id] = R.names[id]; }); return o2; }
    function onMsg(m) {
      if (closed || !m || m.v !== 2 || typeof m.from !== 'string' || !m.from || m.from === R.id) return;
      var p = R.players[m.from];
      if (!p) p = R.players[m.from] = { st: 'ready', seen: 0 };
      p.seen = now();
      if (typeof m.name === 'string' && m.name) R.names[m.from] = m.name.slice(0, 16);
      switch (m.t) {
        case 'hello':
          p.st = 'ready';
          send({ t: 'state', to: m.from, cur: R.cur ? { n: R.cur.n, sc: R.cur.sc, pz: R.cur.pz, by: R.cur.by } : null, hist: histOut(), names: namesOut() });
          break;
        case 'state':
          if (m.to !== R.id) break;
          if (m.names && typeof m.names === 'object') Object.keys(m.names).forEach(function (id) { if (id !== R.id && typeof m.names[id] === 'string') R.names[id] = m.names[id].slice(0, 16); });
          if (m.cur) adoptScr(m.cur, typeof m.cur.by === 'string' && m.cur.by ? m.cur.by : m.from);
          if (m.hist && m.hist.length) m.hist.forEach(function (h) {
            var n = int(h && h.n);
            if (n < 1 || typeof h.sc !== 'string' || !h.sc || h.sc.length > 5000) return;
            if (R.cur && n < R.cur.n - KEEP) return;
            var r = R.rounds[n];
            if (!r) r = R.rounds[n] = { n: n, sc: h.sc, pz: puzzleByKey(h.pz) ? h.pz : '333', res: dict() };
            if (r.sc !== h.sc || !h.res || typeof h.res !== 'object') return;
            Object.keys(h.res).forEach(function (id) { if (id === R.id) return; var x = readRes(h.res[id]); if (x) r.res[id] = x; });
          });
          changed(); break;
        case 'scr':
          adoptScr({ n: m.n, sc: m.sc, pz: m.pz }, m.from); break;
        case 'res': {
          var n = int(m.n), x = readRes(m);
          p.st = 'solved';
          if (n < 1 || typeof m.sc !== 'string' || !x) break;
          if (!R.cur || n > R.cur.n) { resync(); break; }
          var r = R.rounds[n];
          if (!r || r.sc !== m.sc) break;
          r.res[m.from] = x; changed(); break;
        }
        case 'stat':
          if (/^(ready|inspect|solving|solved)$/.test(m.st)) p.st = m.st;
          changed(); break;
        case 'ping':
          if (/^(ready|inspect|solving|solved)$/.test(m.st)) p.st = m.st;
          if (int(m.n) > (R.cur ? R.cur.n : 0)) resync();
          break;
        case 'bye':
          delete R.players[m.from]; changed(); break;
      }
    }

    /* ---- the timer (times come in from outside, so a test can drive it) */
    function pressDown(t) {
      var m = R.my;
      if (m.st === 'run') { finish(t); return 'stop'; }
      if (m.st === 'idle' && R.cur && m.n === R.cur.n) { m.st = 'hold'; m.holdAt = t; pushStat(); changed(); return 'hold'; }
      return '';
    }
    function arm(t) { var m = R.my; if (m.st === 'hold' && t - m.holdAt >= HOLD_MS - 5) { m.st = 'armed'; changed(); return true; } return false; }
    function release(t) {
      var m = R.my;
      if (m.st === 'armed') { m.st = 'run'; m.t0 = t; pushStat(); changed(); return 'run'; }
      if (m.st === 'hold') { m.st = 'idle'; pushStat(); changed(); return 'cancel'; }
      return '';
    }
    function finish(t) {
      var m = R.my;
      m.ms = Math.max(0, Math.round(t - m.t0)); m.st = 'done'; m.doneAt = now();
      pushStat(); setMyRes(); changed();
    }
    function penalty(kind) {
      var m = R.my;
      if (m.st !== 'done') return;
      if (kind === 'p2') { m.p2 = m.p2 ? 0 : 1; m.dnf = 0; } else { m.dnf = m.dnf ? 0 : 1; m.p2 = 0; }
      setMyRes();
    }

    /* ---- what the screen shows */
    function winsMap() {
      var w = dict(), open = allDone();
      Object.keys(R.rounds).forEach(function (k) {
        var n = +k, r = R.rounds[k];
        if (!R.cur || !(n < R.cur.n || (n === R.cur.n && open))) return;
        var ids = Object.keys(r.res);
        if (ids.length < 2) return;
        var best = Infinity, who = null, ties = 0;
        ids.forEach(function (id) {
          var e = eff(r.res[id]);
          if (e < best) { best = e; who = id; ties = 1; } else if (e === best && e !== Infinity) ties++;
        });
        if (who && best !== Infinity && ties === 1) w[who] = (w[who] || 0) + 1;
      });
      return w;
    }
    function standings() {
      var t = now(), wins = winsMap(), ids = [R.id], rows = [];
      Object.keys(R.players).forEach(function (id) { ids.push(id); });
      var curRes = R.cur ? roundRes(R.cur.n) : null;
      ids.forEach(function (id) {
        var me = id === R.id, p = R.players[id], away = !me && t - p.seen > PRESENT_MS;
        var res = curRes ? curRes[id] || null : null, last = null;
        if (!res && R.cur) {
          for (var n = R.cur.n - 1; n >= Math.max(1, R.cur.n - KEEP) && !last; n--) { var rr = R.rounds[n]; if (rr && rr.res[id]) last = rr.res[id]; }
        }
        var st = me ? myStat() : p.st;
        if (res) st = 'solved';
        rows.push({ id: id, name: nameOf(id), me: me, away: away, wins: wins[id] || 0, st: away ? 'away' : st, res: res, last: last });
      });
      rows.sort(function (a, b) {
        if (a.away !== b.away) return a.away ? 1 : -1;
        if (b.wins !== a.wins) return b.wins - a.wins;
        var ea = a.res ? eff(a.res) : Infinity * 2, eb = b.res ? eff(b.res) : Infinity * 2;
        if (ea !== eb) return ea < eb ? -1 : 1;
        return a.name < b.name ? -1 : a.name > b.name ? 1 : 0;
      });
      return rows;
    }
    function history(limit) {
      var out = [];
      if (!R.cur) return out;
      for (var n = R.cur.n - 1; n >= 1 && out.length < limit; n--) {
        var r = R.rounds[n]; if (!r) continue;
        var ids = Object.keys(r.res); if (!ids.length) continue;
        var list = ids.map(function (id) { return { id: id, name: nameOf(id), me: id === R.id, res: r.res[id], e: eff(r.res[id]) }; })
          .sort(function (a, b) { return a.e - b.e || (a.name < b.name ? -1 : 1); });
        out.push({ n: n, list: list });
      }
      return out;
    }
    function waitingFor() {
      if (!R.cur) return 0;
      var res = roundRes(R.cur.n) || dict();
      return presentIds().filter(function (id) { return !res[id]; }).length;
    }

    /* ---- the clock: call once a second */
    function tick() {
      if (closed) return;
      var t = now();
      Object.keys(R.players).forEach(function (id) { if (t - R.players[id].seen > AWAY_MS) delete R.players[id]; });
      if (R.link === 'open') {
        if (t - R.lastPing >= PING_MS) { R.lastPing = t; send({ t: 'ping', st: myStat(), n: R.cur ? R.cur.n : 0 }); }
        if (!R.cur) {
          if (t - R.lastHello >= HELLO_MS) sendHello();
          if (t - R.openedAt >= START_MS) propose(1);
        }
      }
      syncMy();
      var ids = presentIds();
      if (R.cur && R.my.n === R.cur.n && R.my.st === 'done' && ids.length >= 2 && allDone() && ids[0] === R.id) {
        if (!R.autoAt) R.autoAt = t + AUTO_MS; else if (t >= R.autoAt) { R.autoAt = 0; next(); }
      } else R.autoAt = 0;
      changed();
    }
    function autoIn() {
      if (!R.autoAt) {
        /* the others will start it: show a countdown too once everybody is done */
        return 0;
      }
      return Math.max(0, Math.ceil((R.autoAt - now()) / 1000));
    }
    function start() { tp = o.mk(R.code, onMsg, onLink); }
    function close() {
      if (closed) return;
      send({ t: 'bye' }); closed = true;
      try { if (tp) tp.close(); } catch (e) {}
    }

    R.start = start; R.close = close; R.tick = tick; R.next = next; R.penalty = penalty;
    R.pressDown = pressDown; R.arm = arm; R.release = release; R.standings = standings; R.history = history;
    R.presentIds = presentIds; R.allDone = allDone; R.autoIn = autoIn; R.waitingFor = waitingFor; R.myStat = myStat;
    R.nameOf = nameOf; R._onMsg = onMsg; R._onLink = onLink; R.myResult = function () { var r = R.cur && roundRes(R.cur.n); return r ? r[R.id] || null : null; };
    return R;
  }

  /* ---------------------------------------------------------------- transports */
  /* Supabase Realtime speaks the Phoenix channel protocol (JSON text frames, version 1.0.0) */
  function SbTransport(cfg, code, onMsg, onStatus) {
    var self = this, ws = null, ref = 0, hb = null, closed = false, topic = 'realtime:ztroom-' + code.toLowerCase(), joined = false, retry = 0;
    function url() { return cfg.url.replace(/^http/, 'ws').replace(/\/$/, '') + '/realtime/v1/websocket?apikey=' + encodeURIComponent(cfg.key) + '&vsn=1.0.0'; }
    function raw(o) { try { ws.send(JSON.stringify(o)); } catch (e) {} }
    function connect() {
      if (closed) return;
      try { ws = new WebSocket(url()); } catch (e) { onStatus('error', 'This browser cannot open a connection.'); return; }
      ws.onopen = function () {
        retry = 0;
        ref++; raw({ topic: topic, event: 'phx_join', payload: { config: { broadcast: { self: false, ack: false }, presence: { key: '' }, postgres_changes: [] }, access_token: cfg.key }, ref: String(ref), join_ref: String(ref) });
        clearInterval(hb); hb = setInterval(function () { ref++; raw({ topic: 'phoenix', event: 'heartbeat', payload: {}, ref: String(ref) }); }, 25000);
      };
      ws.onmessage = function (ev) {
        var m; try { m = JSON.parse(ev.data); } catch (e) { return; }
        if (m.topic !== topic) return;
        if (m.event === 'phx_reply' && m.payload && m.payload.status === 'ok' && !joined) { joined = true; onStatus('open'); }
        else if (m.event === 'phx_reply' && m.payload && m.payload.status === 'error' && !joined) {
          var why = ''; try { why = (m.payload.response && (m.payload.response.reason || m.payload.response.message)) || ''; } catch (e) {}
          onStatus('error', String(why));
        }
        else if (m.event === 'broadcast' && m.payload && m.payload.payload) onMsg(m.payload.payload);
        else if (m.event === 'phx_error' || m.event === 'phx_close') { joined = false; onStatus('lost'); }
      };
      ws.onclose = function () { clearInterval(hb); if (closed) return; var was = joined; joined = false; onStatus(was || retry > 0 ? 'lost' : 'error', was || retry > 0 ? '' : 'The battle server did not answer.'); retry++; setTimeout(connect, Math.min(8000, 800 * retry)); };
      ws.onerror = function () {};
    }
    self.send = function (obj) { if (!joined) return; ref++; raw({ topic: topic, event: 'broadcast', payload: { type: 'broadcast', event: 'm', payload: obj }, ref: String(ref) }); };
    self.close = function () { closed = true; clearInterval(hb); try { ws.close(); } catch (e) {} };
    connect();
  }
  /* same browser, several tabs: used when no server is configured, and for testing */
  function LocalTransport(code, onMsg, onStatus) {
    var ch = new BroadcastChannel('ztroom-' + code.toLowerCase());
    ch.onmessage = function (e) { onMsg(e.data); };
    setTimeout(function () { onStatus('open'); }, 50);
    this.send = function (o) { ch.postMessage(o); };
    this.close = function () { ch.close(); };
  }

  /* ---------------------------------------------------------------- scramble for a room puzzle */
  function cleanScr(t) {
    return String(t || '').replace(/<br\s*\/?>/gi, '\n').replace(/<[^>]*>/g, '').replace(/&nbsp;/g, ' ').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&amp;/g, '&').replace(/[ \t]+\n/g, '\n').trim();
  }
  function genScramble(pz, cb) {
    var P = puzzleByKey(pz) || PUZZLES[0];
    try {
      var len = 0, list = (G.scrdata && G.scrdata[0] && G.scrdata[0][1]) || [];
      for (var i = 0; i < list.length; i++) if (list[i][1] === P[2]) { len = Math.abs(list[i][2]); break; }
      var txt = G.scrMgr.scramblers[P[2]](P[2], len, G.scrMgr.rndState(undefined, G.scrMgr.getExtra(P[2], 1)), 0);
      txt = cleanScr(G.scrMgr.toTxt(txt || ''));
      if (txt) { cb(txt); return; }
    } catch (e) {}
    cb('');
  }

  /* ---------------------------------------------------------------- the page */
  var $ = G.$ || G.jQuery;
  var R = null, $root = null, V = null, tickId = null, raf = null, holdT = null, padDown = false, lastScSeen = '';

  function cfg() { return G.ZT_SYNC_CONFIG || { url: '', key: '' }; }
  function configured() { return !!(cfg().url && cfg().key && !G.ZT_BATTLE_LOCAL); }
  function ui() { return G.ZT_UI || {}; }
  function toast(s) { try { ui().toast(s); } catch (e) {} }
  function icon(n) { try { return ui().icon(n); } catch (e) { return $('<span></span>'); } }
  function store(k, v) { try { if (v === undefined) return localStorage.getItem(k) || ''; localStorage.setItem(k, v); } catch (e) {} return ''; }
  function myName() { return store('ztBattleName') || ''; }
  function mk(code, onMsg, onLink) { return configured() ? new SbTransport(cfg(), code, onMsg, onLink) : new LocalTransport(code, onMsg, onLink); }
  function el(tag, cls, txt) { var e = $('<' + tag + '></' + tag + '>'); if (cls) e.addClass(cls); if (txt != null) e.text(txt); return e; }
  function card(title) { var c = el('div', 'zocard zbt-card'); if (title) c.append(el('h3', null, title)); return c; }
  function btn(txt, cls, fn) { return el('button', 'zbt-btn ' + (cls || ''), txt).attr('type', 'button').on('click', fn); }
  function titleOf(k) { var p = puzzleByKey(k); return p ? p[0] : k; }
  function startPuzzle() {
    var k = '333';
    try { var p = puzzleByCs(ui().scrType ? ui().scrType() : ''); if (p) k = p[1]; } catch (e) {}
    return store('ztBattlePuzzle') && puzzleByKey(store('ztBattlePuzzle')) ? store('ztBattlePuzzle') : k;
  }
  function roomLink() { return location.origin + location.pathname + '?room=' + R.code; }

  function render(body) {
    $root = body;
    if (R) buildRoom(); else lobby();
  }

  function lobby() {
    $root.empty(); V = null;
    var pre = '';
    try { var q = new URLSearchParams(location.search); pre = (q.get('room') || q.get('battle') || '').replace(/[^0-9a-zA-Z]/g, '').slice(0, 20); } catch (e) {}
    var last = store('ztBattleRoom');
    var w = el('div', 'zbt');
    var c1 = card('Battle room'); w.append(c1);
    c1.append(el('p', 'zbt-sub', 'Join a room with other cubers. Everybody in the room gets the same scramble, and you see each other’s times as they come in.'));
    var nm = el('input', 'zbt-in').attr({ type: 'text', maxlength: 16, placeholder: 'Your name', autocomplete: 'off', value: myName() });
    c1.append(el('label', 'zbt-lab', 'Your name'), nm);
    var cd = el('input', 'zbt-in zbt-code').attr({ type: 'text', maxlength: 20, placeholder: 'ROOM', autocapitalize: 'characters', autocomplete: 'off', spellcheck: 'false', value: pre });
    var dice = el('button', 'zbt-dice').attr({ type: 'button', title: 'Make up a room code', 'aria-label': 'Make up a room code' }).append(icon('retry')).on('click', function () { cd.val(randomCode()).trigger('input'); });
    c1.append(el('label', 'zbt-lab', 'Room code'), el('div', 'zbt-codewrap').append(cd, dice));
    c1.append(el('p', 'zbt-hint', 'Letters and numbers, 3 to 20 characters. Share the code and your friends type the same one. A room that does not exist yet is created when you join.'));
    var sel = el('select', 'zbt-in');
    PUZZLES.forEach(function (p) { $('<option></option>').val(p[1]).text(p[0]).appendTo(sel); });
    sel.val(startPuzzle());
    c1.append(el('label', 'zbt-lab', 'Puzzle'), sel, el('p', 'zbt-hint', 'Only used if you are the first one in the room. After that the room keeps its puzzle.'));
    function go(code) {
      code = $.trim(code).replace(/\s+/g, '');
      if (!validCode(code)) { toast('Room codes are 3 to 20 letters or numbers'); return; }
      var n = $.trim(nm.val()).slice(0, 16) || 'Cuber';
      store('ztBattleName', n === 'Cuber' ? '' : n); store('ztBattlePuzzle', sel.val()); store('ztBattleRoom', code.toUpperCase());
      join(code.toUpperCase(), n, sel.val());
    }
    c1.append(btn('Join room', 'pri', function () { go(cd.val()); }));
    cd.on('keydown', function (e) { if (e.which === 13) go(cd.val()); });
    if (last && last !== pre) c1.append(btn('Rejoin ' + last, 'ghost', function () { go(last); }));
    if (!configured()) w.append(el('p', 'zbt-sub zbt-warn', 'No online server is set up, so a room only works between tabs of this browser.'));
    $root.append(w);
  }

  function join(code, name, pz) {
    if (R) leave(true);
    var id = rid();
    R = createRoom({ code: code, id: id, name: name, pz: pz, mk: mk, gen: genScramble, onChange: refresh });
    R.start();
    clearInterval(tickId); tickId = setInterval(function () { if (R) R.tick(); }, 1000);
    buildRoom();
  }
  function leave(silent) {
    clearInterval(tickId); tickId = null; cancelAnimationFrame(raf); clearTimeout(holdT); padDown = false;
    if (R) { try { R.close(); } catch (e) {} }
    R = null; V = null;
    if (!silent && $root) lobby();
  }

  function buildRoom() {
    $root.empty();
    var w = el('div', 'zbt'); $root.append(w);
    V = {};
    /* room header */
    var head = card(); w.append(head); head.addClass('zbt-head');
    var top = el('div', 'zbt-headrow'); head.append(top);
    V.code = el('div', 'zbt-code-big'); V.sub = el('div', 'zbt-headsub');
    top.append(el('div', 'zbt-headtxt').append(el('div', 'zbt-lab', 'Room'), V.code, V.sub),
      btn('Leave', 'zbt-leave', function () { leave(false); }));
    V.net = el('div', 'zbt-net'); head.append(V.net);
    head.append(el('div', 'zbt-row').append(
      btn('Copy link', '', function () { var l = roomLink(); try { navigator.clipboard.writeText(l); toast('Link copied'); } catch (e) { toast(l); } }),
      btn('Share', '', function () { var l = roomLink(); if (navigator.share) navigator.share({ title: 'ZTimer room ' + R.code, text: 'Race me on ZTimer! Room ' + R.code, url: l }).catch(function () {}); else { try { navigator.clipboard.writeText(l); toast('Link copied'); } catch (e) { toast(l); } } })));
    /* scramble */
    var sc = card(); w.append(sc); V.scrCard = sc;
    V.scrTitle = el('div', 'zbt-lab'); V.scr = el('div', 'zbt-scr');
    sc.append(V.scrTitle, V.scr);
    /* timer pad */
    V.pad = el('div', 'zbt-pad idle'); V.time = el('div', 'zbt-time', '0.00'); V.msg = el('div', 'zbt-msg');
    V.pad.append(V.time, V.msg); w.append(V.pad);
    V.pad.on('pointerdown', function (e) { e.preventDefault(); padPress(); });
    /* buttons */
    V.act = el('div', 'zbt-act'); w.append(V.act);
    V.bP2 = btn('+2', '', function () { R.penalty('p2'); });
    V.bDnf = btn('DNF', '', function () { R.penalty('dnf'); });
    V.bNext = btn('Next scramble', 'pri', function () { R.next(); });
    V.act.append(V.bP2, V.bDnf, V.bNext);
    V.auto = el('div', 'zbt-auto'); w.append(V.auto);
    /* standings and history */
    var st = card('Cubers'); w.append(st); V.table = el('div', 'zbt-table'); st.append(V.table);
    V.histCard = card('Earlier scrambles'); w.append(V.histCard); V.hist = el('div', 'zbt-hist'); V.histCard.append(V.hist);
    lastScSeen = '';
    refresh(true);
  }

  var STAT = { ready: 'Ready', inspect: 'Getting ready', solving: 'Solving…', solved: 'Solved', away: 'Away' };
  var rowsSig = '';
  function refresh(force) {
    if (!R || !V || !$root || !V.pad) return;
    var cur = R.cur, my = R.my, st = my.st;
    /* header */
    V.code.text(R.code);
    var n = R.presentIds().length;
    V.sub.text(titleOf(cur ? cur.pz : R.pz) + ' · ' + n + (n === 1 ? ' cuber' : ' cubers'));
    var net = '', cls = 'zbt-net';
    if (R.link === 'open') { net = n === 1 ? 'Connected. Waiting for others to join with this code…' : 'Connected'; cls += ' ok'; }
    else if (R.link === 'lost') { net = 'Connection lost, trying to reconnect…'; cls += ' bad'; }
    else if (R.link === 'error') { net = 'Could not reach the battle server.' + (R.err ? ' (' + R.err + ')' : '') + ' Check your connection.'; cls += ' bad'; }
    else net = 'Connecting…';
    V.net.attr('class', cls).text(net);
    /* scramble */
    var sc = cur ? cur.sc : '';
    V.scrTitle.text(cur ? titleOf(cur.pz) + ' · scramble ' + cur.n : 'Scramble');
    V.scr.text(sc || (R.note || 'Looking for the room…'));
    if (sc && sc !== lastScSeen) { lastScSeen = sc; V.scrCard.removeClass('flash'); void V.scrCard[0].offsetWidth; V.scrCard.addClass('flash'); }
    /* pad */
    var late = cur && my.n !== cur.n, res = R.myResult(), mine = cur && my.n === cur.n ? res : null;
    var cls2 = 'zbt-pad ' + (!cur ? 'wait' : st), time = '0.00', msg = '';
    if (!cur) { time = '…'; msg = R.note || 'Waiting for a scramble'; }
    else if (st === 'idle') { msg = 'Hold, then release to start'; }
    else if (st === 'hold') { msg = 'Keep holding…'; }
    else if (st === 'armed') { msg = 'Release!'; }
    else if (st === 'run') { time = fmt(performance.now() - my.t0); msg = late ? 'A new scramble is ready. Finish this solve first.' : 'Tap to stop'; }
    else {
      var mr = (R.rounds[my.n] && R.rounds[my.n].res[R.id]) || null;
      time = mr ? (mr.dnf ? 'DNF' : fmt(eff(mr)) + (mr.p2 ? ' (+2)' : '')) : fmt(my.ms);
      var wait = R.waitingFor();
      msg = late ? 'New scramble coming up…' : (wait > 0 && n > 1 ? 'Waiting for ' + wait + (wait === 1 ? ' other' : ' others') + '…' : n > 1 ? 'Everybody is done' : '');
    }
    V.pad.attr('class', cls2); if (st !== 'run') V.time.text(time); V.msg.text(msg);
    if (st === 'run') loop();
    /* buttons */
    var done = st === 'done' && !late;
    V.bP2.toggle(done).toggleClass('on', !!my.p2); V.bDnf.toggle(done).toggleClass('on', !!my.dnf);
    V.bP2.text(my.p2 ? '+2 on' : '+2'); V.bDnf.text(my.dnf ? 'DNF on' : 'DNF');
    V.bNext.toggle(done).text(R.waitingFor() > 0 && n > 1 ? 'Skip waiting, next scramble' : 'Next scramble');
    V.act.toggleClass('zbt-hide', !done);
    var ai = R.autoIn();
    V.auto.text(done && ai > 0 ? 'Next scramble in ' + ai + '…' : '').toggleClass('on', done && ai > 0);
    /* cubers */
    var rows = R.standings(), sig = JSON.stringify(rows.map(function (r) { return [r.id, r.name, r.wins, r.st, r.res && fmtRes(r.res), r.last && fmtRes(r.last)]; }));
    if (sig !== rowsSig || force) {
      rowsSig = sig; V.table.empty();
      var hd = el('div', 'zbt-tr zbt-th').append(el('span', 'zbt-c-n', '#'), el('span', 'zbt-c-name', 'Name'), el('span', 'zbt-c-w', 'Wins'), el('span', 'zbt-c-s', 'Status'), el('span', 'zbt-c-t', 'Time'));
      V.table.append(hd);
      rows.forEach(function (r, i) {
        var row = el('div', 'zbt-tr' + (r.me ? ' me' : '') + (r.away ? ' away' : '')), t = r.res ? fmtRes(r.res) : (r.last ? fmtRes(r.last) : '–');
        row.append(el('span', 'zbt-c-n', String(i + 1)), el('span', 'zbt-c-name', r.name + (r.me ? ' (you)' : '')), el('span', 'zbt-c-w', String(r.wins)),
          el('span', 'zbt-c-s st-' + r.st, STAT[r.st] || r.st), el('span', 'zbt-c-t' + (r.res ? '' : ' old'), t));
        V.table.append(row);
      });
    }
    /* earlier scrambles */
    var hs = R.history(5), hsig = JSON.stringify(hs.map(function (h) { return [h.n, h.list.map(function (x) { return [x.id, fmtRes(x.res)]; })]; }));
    if (hsig !== V.hsig || force) {
      V.hsig = hsig; V.hist.empty();
      hs.forEach(function (h) {
        var line = el('div', 'zbt-hline').append(el('b', null, '#' + h.n));
        var wrap = el('div', 'zbt-hres');
        h.list.forEach(function (x, i) { wrap.append(el('span', 'zbt-chip' + (i === 0 && x.e !== Infinity && h.list.length > 1 ? ' first' : '') + (x.me ? ' me' : ''), x.name + ' ' + fmtRes(x.res))); });
        V.hist.append(line.append(wrap));
      });
    }
    V.histCard.toggle(hs.length > 0);
  }
  function loop() {
    cancelAnimationFrame(raf);
    raf = requestAnimationFrame(function () {
      if (R && V && R.my.st === 'run') { V.time.text(fmt(performance.now() - R.my.t0)); loop(); }
    });
  }

  /* touching the pad, or the space bar */
  function padPress() {
    if (!R) return;
    var a = R.pressDown(performance.now());
    padDown = true;
    if (a === 'hold') { clearTimeout(holdT); holdT = setTimeout(function () { if (R) R.arm(performance.now()); }, HOLD_MS); }
  }
  function padRelease() {
    if (!R || !padDown) return;
    padDown = false; clearTimeout(holdT);
    R.release(performance.now());
  }
  function active() { return R && $root && $root.is(':visible') && V && V.pad; }
  if ($) {
    $(document).on('pointerup pointercancel', function () { padRelease(); });
    /* capture phase on the window: runs before the csTimer key handlers, which would swallow the space bar */
    window.addEventListener('keydown', function (e) {
      if (!active() || (e.which || e.keyCode) !== 32 || /INPUT|TEXTAREA|SELECT|BUTTON/.test((e.target || {}).tagName || '')) return;
      e.preventDefault(); e.stopPropagation(); if (e.stopImmediatePropagation) e.stopImmediatePropagation();
      if (!e.repeat) padPress();
    }, true);
    window.addEventListener('keyup', function (e) {
      if (!active() || (e.which || e.keyCode) !== 32) return;
      e.preventDefault(); e.stopPropagation(); if (e.stopImmediatePropagation) e.stopImmediatePropagation();
      padRelease();
    }, true);
    $(window).on('beforeunload pagehide', function () { if (R) { try { R.close(); } catch (e) {} } });
  }

  var API = { render: render, createRoom: createRoom, PUZZLES: PUZZLES, fmt: fmt, validCode: validCode, _room: function () { return R; }, _leave: leave };
  G.ZT_BATTLE = API;
  if (typeof module !== 'undefined' && module.exports) module.exports = API;
})(typeof window !== 'undefined' ? window : globalThis);
