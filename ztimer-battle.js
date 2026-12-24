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
  var START_MS = 2500;
  var CREATE_WAIT_MS = 1000; /* a creator listens this long for an existing room with the same code before starting a new one */     /* nobody answered in this long: the room is empty, we start it */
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
      autoAt: 0, openedAt: 0, lastPing: 0, lastHello: 0, lastResync: 0, proposing: false,
      creator: !!o.host, hostId: o.host ? o.id : '', missing: false, taken: false
    };
    R.names[R.id] = R.name;

    function blank(n, sc) { return { n: n, sc: sc, st: 'idle', t0: 0, holdAt: 0, ms: 0, p2: 0, dnf: 0, doneAt: 0, insp: false }; }
    function changed() { if (o.onChange) o.onChange(); }
    function send(m) { m.v = 2; m.from = R.id; m.name = R.name; if (tp && R.link === 'open') { try { tp.send(m); } catch (e) {} } }
    function myStat() { var s = R.my.st; return s === 'run' ? 'solving' : s === 'done' ? 'solved' : (s === 'inspect' || ((s === 'hold' || s === 'armed') && R.my.insp)) ? 'inspect' : 'ready'; }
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

    /* the host made the room. If the host is gone, the lowest id still here takes over */
    function effectiveHost() {
      var ids = presentIds();
      return R.hostId && ids.indexOf(R.hostId) >= 0 ? R.hostId : ids[0];
    }
    function isHost() { return effectiveHost() === R.id; }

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
      R.cur = c; R.missing = false; addRound(c.n, c.sc, c.pz); R.autoAt = 0; R.note = ''; prune(); syncMy(); changed();
    }
    function syncMy() {
      if (!R.cur) return;
      var m = R.my;
      if (m.n === R.cur.n && m.sc === R.cur.sc) return;
      if (m.st === 'run') return;                                  /* finish this solve first */
      if (m.st === 'done' && now() - m.doneAt < ADOPT_MS) return;  /* let me see my time */
      R.my = blank(R.cur.n, R.cur.sc); pushStat();
    }
    function adoptScr(c, by, host) {
      var n = int(c.n);
      if (n < 1 || typeof c.sc !== 'string' || !c.sc || c.sc.length > 5000) return;
      var pz = puzzleByKey(c.pz) ? c.pz : '333';
      if (!R.cur || n > R.cur.n) { if (!R.hostId && typeof host === 'string' && host) R.hostId = host; setCur({ n: n, sc: c.sc, pz: pz, by: by }); return; }
      if (n === R.cur.n) {
        if (c.sc === R.cur.sc) { if (by < R.cur.by) R.cur.by = by; return; }
        /* two people started the same round at the same moment: the lower id wins, if I have not started yet */
        if (by < R.cur.by && (R.my.n !== n || R.my.st === 'idle')) {
          delete R.rounds[n]; R.my = blank(0, ''); if (typeof host === 'string' && host) R.hostId = host; setCur({ n: n, sc: c.sc, pz: pz, by: by });
        }
      }
    }
    function propose(n, pzOver) {
      if (R.proposing) return;
      R.proposing = true; R.note = 'Getting a scramble…'; changed();
      var pz = puzzleByKey(pzOver) ? pzOver : (R.cur ? R.cur.pz : R.pz);
      o.gen(pz, function (sc) {
        R.proposing = false; R.note = '';
        if (closed) return;
        if (!sc) { R.note = 'Could not make a scramble. Try again.'; changed(); return; }
        if (R.cur && R.cur.n >= n) { changed(); return; }          /* somebody else was faster */
        if (!R.hostId) R.hostId = R.id;
        send({ t: 'scr', n: n, sc: sc, pz: pz, host: R.hostId });
        setCur({ n: n, sc: sc, pz: pz, by: R.id });
      });
    }
    /* the host can always move on; everybody else only once the whole room is done (the room does it by itself anyway) */
    function canNext() { return !!R.cur && R.my.n === R.cur.n && R.my.st === 'done' && (isHost() || allDone()); }
    function next() {
      if (!canNext()) return false;
      R.my.doneAt = 0; propose(R.cur.n + 1); return true;
    }
    /* the host changes the puzzle: the room gets a new scramble of that puzzle right away */
    function changePuzzle(pz) {
      if (!R.cur || !isHost() || !puzzleByKey(pz) || R.my.st === 'run' || R.proposing) return false;
      R.my.doneAt = 0; propose(R.cur.n + 1, pz); return true;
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
          send({ t: 'state', to: m.from, host: R.hostId || '', cur: R.cur ? { n: R.cur.n, sc: R.cur.sc, pz: R.cur.pz, by: R.cur.by } : null, hist: histOut(), names: namesOut() });
          break;
        case 'state':
          if (m.to !== R.id) break;
          if (m.names && typeof m.names === 'object') Object.keys(m.names).forEach(function (id) { if (id !== R.id && typeof m.names[id] === 'string') R.names[id] = m.names[id].slice(0, 16); });
          if (R.creator && !R.cur && !R.proposing && m.cur) { R.taken = true; changed(); break; }   /* the code is already in use */
          if (!R.hostId && typeof m.host === 'string' && m.host) R.hostId = m.host;
          if (m.cur) adoptScr(m.cur, typeof m.cur.by === 'string' && m.cur.by ? m.cur.by : m.from, m.host);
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
          adoptScr({ n: m.n, sc: m.sc, pz: m.pz }, m.from, m.host); break;
        case 'res': {
          var n = int(m.n), x = readRes(m);
          p.st = 'solved';
          if (n < 1 || typeof m.sc !== 'string' || !x) break;
          if (!R.cur || n > R.cur.n) { resync(); break; }
          var r = R.rounds[n];
          if (!r || r.sc !== m.sc) break;
          r.res[m.from] = x; changed(); break;
        }
        case 'clr': {
          var cn = int(m.n), cr = R.rounds[cn];
          p.st = 'ready';
          if (cr && cr.sc === m.sc) delete cr.res[m.from];
          changed(); break;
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
      if ((m.st === 'idle' || m.st === 'inspect') && R.cur && m.n === R.cur.n) { m.insp = m.st === 'inspect'; m.st = 'hold'; m.holdAt = t; pushStat(); changed(); return 'hold'; }
      return '';
    }
    function arm(t) { var m = R.my; if (m.st === 'hold' && t - m.holdAt >= HOLD_MS - 5) { m.st = 'armed'; changed(); return true; } return false; }
    function release(t) {
      var m = R.my;
      if (m.st === 'armed') { m.st = 'run'; m.t0 = t; pushStat(); changed(); return 'run'; }
      if (m.st === 'hold') { m.st = m.insp ? 'inspect' : 'idle'; pushStat(); changed(); return 'cancel'; }
      return '';
    }
    function finish(t) {
      var m = R.my;
      m.ms = Math.max(0, Math.round(t - m.t0)); m.st = 'done'; m.doneAt = now();
      pushStat(); setMyRes(); changed();
    }
    /* inspection, like the timer: the others see "Getting ready" while it runs */
    function startInspection() {
      var m = R.my;
      if (m.st !== 'idle' || !R.cur || m.n !== R.cur.n) return false;
      m.st = 'inspect'; pushStat(); changed(); return true;
    }
    function inspectionDnf() {
      var m = R.my;
      if (m.st !== 'inspect' && m.st !== 'hold' && m.st !== 'armed') return false;
      m.ms = 0; m.dnf = 1; m.p2 = 0; m.st = 'done'; m.doneAt = now(); pushStat(); setMyRes(); changed(); return true;
    }
    function setInspectionPlusTwo(on) {
      var m = R.my;
      if (m.st !== 'run' && m.st !== 'done') return;
      m.p2 = on ? 1 : 0; m.dnf = 0;
      if (m.st === 'done') setMyRes();
    }
    /* the real timer drives my solve: it tells us when it is held, started and stopped, and what the time and penalty were */
    function extHold() {
      var m = R.my;
      if ((m.st !== 'idle' && m.st !== 'inspect') || !R.cur || m.n !== R.cur.n) return false;
      m.insp = m.st === 'inspect'; m.st = 'hold'; pushStat(); changed(); return true;
    }
    function extStart(t) {
      var m = R.my;
      if (!R.cur || m.n !== R.cur.n || m.st === 'run' || m.st === 'done') return false;
      m.st = 'run'; m.t0 = t; pushStat(); changed(); return true;
    }
    function extCancel() {
      var m = R.my;
      if (m.st === 'hold' || m.st === 'armed') m.st = m.insp ? 'inspect' : 'idle';
      else if (m.st === 'run') m.st = 'idle';
      else return false;
      pushStat(); changed(); return true;
    }
    function finishExternal(ms, p2, dnf) {
      var m = R.my;
      if (!R.cur || m.st === 'done' || (m.n !== R.cur.n && m.st !== 'run')) return false;
      m.ms = Math.max(0, Math.round(ms)); m.p2 = p2 ? 1 : 0; m.dnf = dnf ? 1 : 0; m.st = 'done'; m.doneAt = now();
      pushStat(); setMyRes(); changed(); return true;
    }
    function setPenaltyExternal(p2, dnf) {
      var m = R.my;
      if (m.st !== 'done') return false;
      m.p2 = p2 ? 1 : 0; m.dnf = dnf ? 1 : 0; setMyRes(); return true;
    }
    /* "Redo": throw my time away and solve this scramble again. The others see it cleared. */
    function redo() {
      var m = R.my;
      if (m.st !== 'done' || !R.cur || m.n !== R.cur.n) return false;
      var r = R.rounds[m.n];
      if (r && r.sc === m.sc) delete r.res[R.id];
      var n = m.n, sc = m.sc;
      R.my = blank(n, sc); R.autoAt = 0;
      send({ t: 'clr', n: n, sc: sc }); pushStat(); changed(); return true;
    }
    /* a time typed in (input method "Typing") */
    function enter(ms) {
      var m = R.my;
      if (m.st !== 'idle' || !R.cur || m.n !== R.cur.n || !isFinite(ms) || ms <= 0) return false;
      m.t0 = 0; finish(Math.round(ms)); return true;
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
        rows.push({ id: id, host: id === effectiveHost(), name: nameOf(id), me: me, away: away, wins: wins[id] || 0, st: away ? 'away' : st, res: res, last: last });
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
        out.push({ n: n, sc: r.sc, pz: r.pz, list: list });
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
          if (R.creator) { if (!R.taken && t - R.openedAt >= CREATE_WAIT_MS) propose(1); }   /* I made this room: I start it, unless the code is taken */
          else {
            if (t - R.lastHello >= HELLO_MS) sendHello();
            if (t - R.openedAt >= START_MS && !R.missing) { R.missing = true; changed(); } /* nobody answered: no such room */
          }
        }
      }
      syncMy();
      var ids = presentIds();
      if (R.cur && R.my.n === R.cur.n && R.my.st === 'done' && ids.length >= 2 && allDone()) {
        /* everybody sees the countdown; only the host starts the next scramble */
        if (!R.autoAt) R.autoAt = t + AUTO_MS; else if (t >= R.autoAt && isHost()) { R.autoAt = 0; next(); }
      } else R.autoAt = 0;
      changed();
    }
    function autoIn() {
      return R.autoAt ? Math.max(1, Math.ceil((R.autoAt - now()) / 1000)) : 0;
    }
    function start() { tp = o.mk(R.code, onMsg, onLink); }
    function close() {
      if (closed) return;
      send({ t: 'bye' }); closed = true;
      try { if (tp) tp.close(); } catch (e) {}
    }

    R.start = start; R.close = close; R.tick = tick; R.next = next; R.penalty = penalty;
    R.pressDown = pressDown; R.arm = arm; R.release = release; R.standings = standings; R.history = history;
    R.extHold = extHold; R.extStart = extStart; R.extCancel = extCancel; R.finishExternal = finishExternal; R.setPenaltyExternal = setPenaltyExternal;
    R.startInspection = startInspection; R.inspectionDnf = inspectionDnf; R.setInspectionPlusTwo = setInspectionPlusTwo; R.redo = redo;
    R.isHost = isHost; R.hostNow = effectiveHost; R.canNext = canNext; R.changePuzzle = changePuzzle; R.enter = enter;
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
  var R = null, $root = null, tickId = null;
  /* what the Timer screen is doing for the room */
  var env = { prevInput: '', active: false, prevType: '', csId: '', orig: null, want: '', served: false, tries: 0, running: false, listening: false, corners: null };
  var ALIAS = { '333oh': '333', '333ft': '333', mrbl: '333' };   /* csTimer scrambles these with the 3x3x3 scrambler */

  function cfg() { return G.ZT_SYNC_CONFIG || { url: '', key: '' }; }
  function configured() { return !!(cfg().url && cfg().key && !G.ZT_BATTLE_LOCAL); }
  function ui() { return G.ZT_UI || {}; }
  function kernel() { return G.kernel; }
  function toast(s) { try { ui().toast(s); } catch (e) {} }
  function icon(n) { try { return ui().icon(n); } catch (e) { return $('<span></span>'); } }
  function store(k, v) { try { if (v === undefined) return localStorage.getItem(k) || ''; localStorage.setItem(k, v); } catch (e) {} return ''; }
  /* the name in a room is the nickname from Sync */
  function syncNick() { try { return String((G.ZTSync && G.ZTSync.state().nick) || '').trim().slice(0, 16); } catch (e) { return ''; } }
  function mk(code, onMsg, onLink) { return configured() ? new SbTransport(cfg(), code, onMsg, onLink) : new LocalTransport(code, onMsg, onLink); }
  function el(tag, cls, txt) { var e = $('<' + tag + '></' + tag + '>'); if (cls) e.addClass(cls); if (txt != null) e.text(txt); return e; }
  function card(title) { var c = el('div', 'zocard zbt-card'); if (title) c.append(el('h3', null, title)); return c; }
  function btn(txt, cls, fn) { return el('button', 'zbt-btn ' + (cls || ''), txt).attr('type', 'button').on('click', fn); }
  function titleOf(k) { var p = puzzleByKey(k); return p ? p[0] : k; }
  function startPuzzle() {
    var saved = store('ztBattlePuzzle');
    if (saved && puzzleByKey(saved)) return saved;
    try { var p = puzzleByCs(ui().scrType ? ui().scrType() : ''); if (p) return p[1]; } catch (e) {}
    return '333';
  }
  function roomLink() { return location.origin + location.pathname + '?room=' + R.code; }
  function share() {
    var l = roomLink();
    if (navigator.share) navigator.share({ title: 'ZTimer room ' + R.code, text: 'Race me on ZTimer! Room ' + R.code, url: l }).catch(function () {});
    else { try { navigator.clipboard.writeText(l); toast('Link copied'); } catch (e) { toast(l); } }
  }
  function csIdOf(pz) { var p = puzzleByKey(pz) || PUZZLES[0]; return ALIAS[p[2]] || p[2]; }
  function inRoom() { return !!R; }
  function barText() { return R ? ['Battle', R.code + ' · ' + titleOf(R.cur ? R.cur.pz : R.pz)] : ['Battle', 'Rooms']; }
  function syncBar() { try { ui().updateBar(); } catch (e) {} }

  /* ---- the lobby is a normal page; a room is the Timer screen itself ---- */
  function render(body) { $root = body; lobby(); syncBar(); }

  /* the first page: everything on one screen, no scrolling */
  function lobby() {
    $root.empty(); syncBar();
    var pre = '';
    try { var q = new URLSearchParams(location.search); pre = (q.get('room') || q.get('battle') || '').replace(/[^0-9a-zA-Z]/g, '').slice(0, 20); } catch (e) {}
    var w = el('div', 'zbt zbt-lobby');
    var nick = syncNick();
    var who = el('div', 'zbt-who').append(el('span', 'zbt-whol', 'Playing as'), el('b', null, nick || 'Cuber'));
    if (!nick) who.append(btn('Set a nickname in Sync', 'sm', function () { try { ui().show('sync'); } catch (e) {} }));
    w.append(who);

    var c1 = card('Create a room'); w.append(c1);
    var sel = el('select', 'zbt-in');
    PUZZLES.forEach(function (p) { $('<option></option>').val(p[1]).text(p[0]).appendTo(sel); });
    sel.val(startPuzzle());
    var own = el('input', 'zbt-in zbt-code').attr({ type: 'text', maxlength: 20, placeholder: 'Own code (optional)', autocapitalize: 'characters', autocomplete: 'off', spellcheck: 'false' });
    function create() {
      var code = $.trim(own.val()).replace(/\s+/g, '').toUpperCase();
      if (code && !validCode(code)) { toast('Room codes are 3 to 20 letters or numbers'); return; }
      store('ztBattlePuzzle', sel.val());
      join(code || randomCode(), sel.val(), true);
    }
    own.on('keydown', function (e) { if (e.which === 13) create(); });
    c1.append(sel, el('div', 'zbt-pair').append(own, btn('Create', 'pri', create)),
      el('p', 'zbt-hint', 'Type your own code, or leave it empty to get a random one.'));

    var c2 = card('Join a room'); w.append(c2);
    var cd = el('input', 'zbt-in zbt-code').attr({ type: 'text', maxlength: 20, placeholder: 'Room code', autocapitalize: 'characters', autocomplete: 'off', spellcheck: 'false', value: pre });
    function go() {
      var code = $.trim(cd.val()).replace(/\s+/g, '').toUpperCase();
      if (!validCode(code)) { toast('Room codes are 3 to 20 letters or numbers'); return; }
      join(code, '333', false);
    }
    cd.on('keydown', function (e) { if (e.which === 13) go(); });
    c2.append(el('div', 'zbt-pair').append(cd, btn('Join', 'pri', go)));
    if (!configured()) w.append(el('p', 'zbt-hint', 'No online server is set up, so rooms only work between tabs of this browser.'));
    $root.append(w);
  }

  function join(code, pz, host) {
    if (R) leave(true);
    R = createRoom({ code: code, id: rid(), name: syncNick() || 'Cuber', pz: pz, host: host, mk: mk, gen: genScramble, onChange: refresh });
    R.start();
    clearInterval(tickId); tickId = setInterval(function () { if (R) R.tick(); }, 1000);
    try { ui().show('battle'); } catch (e) {}
  }
  function leave(silent) {
    clearInterval(tickId); tickId = null;
    if (R) { try { R.close(); } catch (e) {} }
    suspend();
    R = null;
    if (!silent) { try { ui().show('battle'); } catch (e) {} }
  }

  /* ---- the Timer screen runs the room ----
     csTimer's own rooms work the same way: the room supplies the scramble, the normal timer does the solving (hold, inspection,
     input methods, Bluetooth, the quick buttons, the scramble picture) and reports the solve, so all of that works in a room. */
  function scrMgr() { return G.scrMgr; }
  function installOverride(csId) {
    var sm = scrMgr();
    if (!sm || !sm.scramblers) return;
    if (env.csId && env.csId !== csId) restoreOverride();
    if (env.csId === csId) return;
    env.orig = sm.scramblers[csId]; env.csId = csId;
    sm.scramblers[csId] = function () { env.served = true; return env.want; };
  }
  function restoreOverride() {
    var sm = scrMgr();
    if (sm && sm.scramblers && env.csId && env.orig) sm.scramblers[env.csId] = env.orig;
    env.csId = ''; env.orig = null;
  }
  /* ask the timer for a new scramble (it comes from the room); the scramble cache could hand over a random one, so it is emptied first */
  function requestNext() {
    env.served = false;
    try { localStorage.cachedScr = '{}'; } catch (e) {}
    try { kernel().pushSignal('ctrl', ['scramble', 'next']); } catch (e) {}
  }
  function applyScramble(force) {
    if (!env.active || !R || !R.cur || env.running || !kernel()) return;
    var csId = csIdOf(R.cur.pz), want = R.my.sc || R.cur.sc;
    installOverride(csId);
    var changedType = false;
    try { if (kernel().getProp('scrType') !== csId) { env.want = want; kernel().setProp('scrType', csId); changedType = true; } } catch (e) {}
    if (env.want !== want || force || changedType) { env.want = want; env.tries = 0; requestNext(); }
  }
  function onScrSignal() {
    if (!env.active || !R) return;
    if (env.served) { env.served = false; env.tries = 0; }
    else if (env.tries++ < 4) setTimeout(requestNext, 40);   /* the timer used a cached random scramble: ask again */
  }
  function onStatus(sig, v) {
    if (!env.active || !R) return;
    v = +v;
    if (v > 0) { env.running = true; R.extStart(performance.now()); }
    else if (v < -2) R.startInspection();
    else if (v === -2) R.extHold();
    else if (v === -1) { env.running = false; R.extCancel(); }
  }
  function onTime(sig, val) {
    if (!env.active || !R || !val || !val[0]) return;
    var pen = +val[0][0], ms = +val[0][1];
    env.running = false;
    R.finishExternal(ms, pen > 0, pen < 0);
    refresh();
  }
  function onPenalty(sig, val) {
    if (!env.active || !R || !val || !val[0]) return;
    var pen = +val[0][0];
    R.setPenaltyExternal(pen > 0, pen < 0);
  }
  /* a room uses the timer's own "Add time" button (under the scramble), not the typing box of the Typing input method */
  function leaveTyping() {
    try {
      if (kernel().getProp('input') === 'i') { env.prevInput = 'i'; store('ztBattlePrevInput', 'i'); kernel().setProp('input', 't'); }
    } catch (e) {}
  }
  function listen() {
    if (env.listening || !kernel()) return;
    env.listening = true;
    kernel().regListener('ztbattle-in', 'property', function () { if (env.active && R) leaveTyping(); }, /^input$/);
    kernel().regListener('ztbattle', 'scramble', onScrSignal);
    kernel().regListener('ztbattle', 'timerStatus', onStatus);
    kernel().regListener('ztbattle', 'timestd', onTime);
    kernel().regListener('ztbattle', 'timepnt', onPenalty);
  }

  /* the Battle tab was opened with a room: take over the Timer screen */
  function resume() {
    if (!R || !kernel()) return;
    listen();
    try {
      var now = kernel().getProp('scrType');
      if (!env.active && !env.prevType) { env.prevType = now; store('ztBattlePrevScr', now); }
    } catch (e) {}
    env.active = true; env.running = false;
    leaveTyping();
    ensureCorners();
    var more = $('#zactionbar .za-catbtn');
    more.find('.zi').attr('class', 'zi zi-more');
    applyScramble(true);
    refresh();
  }
  /* the room stays, but the Timer goes back to what it was */
  function suspend() {
    if (!env.active && !env.csId) { hideCorners(); return; }
    env.active = false; env.running = false;
    restoreOverride();
    try { if (env.prevType && kernel().getProp('scrType') !== env.prevType) kernel().setProp('scrType', env.prevType); } catch (e) {}
    env.prevType = ''; store('ztBattlePrevScr', '');
    try { if (env.prevInput === 'i' || store('ztBattlePrevInput') === 'i') kernel().setProp('input', 'i'); } catch (e) {}
    env.prevInput = ''; store('ztBattlePrevInput', '');
    $('#zactionbar .za-catbtn .zi').attr('class', 'zi zi-category');
    document.documentElement.classList.remove('zp-nothost');
    hideCorners();
  }
  /* a page that was closed in the middle of a room must not leave the Timer on the room's puzzle */
  function restoreAfterCrash() {
    try {
      var prev = store('ztBattlePrevScr');
      if (prev && !R && kernel()) { kernel().setProp('scrType', prev); store('ztBattlePrevScr', ''); }
    } catch (e) {}
  }

  /* ---- corners: the room where the Timer shows its stats ---- */
  function ensureCorners() {
    if (env.corners) return;
    var l = $('<div id="zbt-cl" class="zbt-corner zbt-cl"></div>').appendTo('body');
    var r = $('<div id="zbt-cr" class="zbt-corner zbt-cr" title="Everybody in the room"></div>').appendTo('body').on('click', roomPanel);
    var w = $('<div id="zbt-wait" class="zbt-wait"></div>').appendTo('body');
    env.corners = { l: l, r: r, w: w };
  }
  function hideCorners() { if (env.corners) { env.corners.w.removeClass('on'); } }
  function waiting() { return !!(env.active && R && R.cur && R.my.st === 'done' && R.my.n === R.cur.n); }

  function roomMenu() {
    if (!R) return;
    var d = ui().appDialog('Room ' + R.code), list = el('div', 'zapp-list'); d.card.append(list);
    function row(txt, fn) { list.append(el('div', 'zapp-row', txt).on('click', function () { d.close(); fn(); })); }
    row('Share room link', share);
    row('Everybody in the room', roomPanel);
    if (R.isHost()) row('Change puzzle', pickPuzzle);
    row('Leave room', function () { leave(false); });
    var mine = hs.filter(function (h) { return h.list.some(function (x) { return x.me; }); }).reverse().map(function (h) {
      var x = h.list.filter(function (q) { return q.me; })[0];
      return { n: h.n, scr: h.sc, t: x.res.dnf ? Infinity : eff(x.res) };
    });
    var bar = el('div', 'zapp-btns');
    if (mine.length) bar.append(btn('Share my times', 'zapp-btn', function () { try { ui().shareBattle(mine, R.code); } catch (e) { toast('Sharing is not available.'); } }));
    d.card.append(bar.append(btn('Close', 'zapp-btn', d.close)));
  }
  function pickPuzzle() {
    if (!R || !R.isHost()) return;
    var d = ui().appDialog('Puzzle for the room'), list = el('div', 'zapp-list'); d.card.append(list);
    PUZZLES.forEach(function (p) {
      list.append(el('div', 'zapp-row' + (R.cur && R.cur.pz === p[1] ? ' cur' : ''), p[0]).on('click', function () {
        d.close();
        if (R.cur && R.cur.pz === p[1]) return;
        if (R.changePuzzle(p[1])) toast('New scramble for ' + p[0]); else toast('Finish your solve first');
        store('ztBattlePuzzle', p[1]);
      }));
    });
    d.card.append(el('div', 'zapp-btns').append(btn('Cancel', 'zapp-btn', d.close)));
  }
  var STAT = { ready: 'Ready', inspect: 'Inspecting', solving: 'Solving…', solved: 'Solved', away: 'Away' };
  /* the whole room: standings and the earlier scrambles, laid out like the Stats page (same card, same grid, same alternating rows) */
  function statsGrid(cols, cells, cls) {
    var g = el('div', 'zst-grid ' + (cls || '')).css('grid-template-columns', cols);
    cells.forEach(function (c) { g.append(c); });
    return el('div', 'zstat').append(g);
  }
  function roomPanel() {
    if (!R) return;
    var d = ui().appDialog('Room ' + R.code);
    var cells = [el('span', 'zst-h', 'Name'), el('span', 'zst-h', 'Wins'), el('span', 'zst-h', 'Status'), el('span', 'zst-h', 'Time')];
    R.standings().forEach(function (r) {
      var nm = el('span', 'zst-l').append(document.createTextNode(r.name + (r.me ? ' (you)' : '')));
      if (r.host) nm.append(el('i', 'zbt-host', 'Host'));
      var t = r.res ? fmtRes(r.res) : (r.last ? fmtRes(r.last) : '–');
      cells.push(nm, el('span', 'zst-v', String(r.wins)), el('span', 'zst-v zbt-room-st zbt-stat-' + r.st, STAT[r.st] || r.st), el('span', 'zst-v' + (r.res ? '' : ' old'), t));
      if (r.away) cells.slice(-4).forEach(function (c) { c.css('opacity', .5); });
    });
    d.card.append(statsGrid('minmax(0,1.5fr) .6fr 1.1fr .9fr', cells));
    var hs = R.history(60);
    if (hs.length) {
      d.card.append(el('h4', 'zbt-sec', 'Earlier scrambles'));
      var list = el('div', 'zbt-hist').css({ maxHeight: '38vh', overflowY: 'auto', overscrollBehavior: 'contain' });
      hs.forEach(function (h) {
        var row = el('div', 'zbt-hrow').css({ padding: '8px 2px', borderTop: '1px solid rgba(128,128,128,.25)' });
        row.append(el('div', 'zbt-hn', 'Round ' + h.n).css({ fontWeight: 700 }),
          el('div', 'zbt-hs', h.sc).css({ fontSize: '12px', opacity: .8, wordBreak: 'break-word', userSelect: 'text', margin: '2px 0' }),
          el('div', 'zbt-times', h.list.map(function (x) { return x.name + ' ' + fmtRes(x.res); }).join('   ')).css({ fontSize: '13px' }));
        list.append(row);
      });
      d.card.append(list);
    }
    d.card.append(el('div', 'zapp-btns').append(btn('Close', 'zapp-btn', d.close)));
  }

  var barT = 0;
  function syncBarSoon() { if (barT) return; barT = setTimeout(function () { barT = 0; syncBar(); }, 300); }
  function esc(t) { return $('<div></div>').text(t).html(); }
  function refresh() {
    if (!R) return;
    if (R.taken) { var tc = R.code; leave(true); try { ui().show('battle'); } catch (e) {} toast('The code ' + tc + ' is already in use. Pick another one.'); return; }
    if (R.missing && !R.creator) { var c = R.code; leave(true); try { ui().show('battle'); } catch (e) {} toast('There is no room with the code ' + c); return; }
    if (!env.active || !env.corners) return;
    document.documentElement.classList.toggle('zp-nothost', !R.isHost());   /* only the host sees the arrows for the next scramble */
    var cur = R.cur, n = R.presentIds().length, host = R.isHost(), rows = R.standings();
    /* left corner: the room, where the Timer shows its stats */
    var hostRow = rows.filter(function (r) { return r.host; })[0], me = rows.filter(function (r) { return r.me; })[0];
    var net = R.link === 'open' ? '' : (R.link === 'lost' ? '<br><u>Reconnecting…</u>' : R.link === 'error' ? '<br><u>No connection' + (R.err ? ' (' + esc(R.err) + ')' : '') + '</u>' : '<br><u>Connecting…</u>');
    env.corners.l.html('Room: <b>' + esc(R.code) + '</b><br>Cubers: <b>' + n + '</b><br>Host: <b>' + esc(hostRow ? hostRow.name : '–') + '</b><br>Round: <b>' + (cur ? cur.n : '–') + '</b>' + (me ? '<br>Wins: <b>' + me.wins + '</b>' : '') + net);
    /* right corner: the others, live */
    var lines = ['<span class="zc-recent">Cubers:</span>'], shown = rows.slice(0, 6);
    shown.forEach(function (r) {
      var t = r.res ? fmtRes(r.res) : (r.st === 'solving' ? 'solving…' : r.st === 'inspect' ? 'Inspecting' : r.away ? 'away' : '--');
      lines.push((r.host ? '★ ' : '') + esc(r.name) + (r.me ? ' (you)' : '') + ': <b>' + esc(t) + '</b>');
    });
    if (rows.length > shown.length) lines.push('+' + (rows.length - shown.length) + ' more');
    env.corners.r.html(lines.join('<br>'));
    /* while the rest of the room finishes, a new solve on the same scramble is not possible */
    var w = waiting(), wait = R.waitingFor(), ai = R.autoIn(), msg = '';
    if (w) msg = ai > 0 ? 'Next scramble in ' + ai + '…' : (wait > 0 && n > 1 ? 'Waiting for ' + wait + (wait === 1 ? ' other player' : ' other players') + '…' : n > 1 ? 'Everybody is done' : '');
    var pb = document.querySelector('#zcongrats.show'), sd = pb || document.getElementById('scrambleDiv'), top = sd ? Math.round(sd.getBoundingClientRect().bottom + 8) : 0;
    env.corners.w.text(msg).toggleClass('on', !!msg);
    if (top > 0) env.corners.w.css('top', top + 'px');
    env.block = w;
    applyScramble(false);
    syncBarSoon();
  }

  /* touches and keys do nothing while the room is waiting for the others, so a second solve cannot start */
  function blockedTarget(t) { return !(t && t.closest && t.closest('#zquick, #zactionbar, #zbar, .dialog, #zbt-cr, .zscrb, .zapp, .zapp-card, input, textarea, select')); }
  function stop(e) { e.stopPropagation(); if (e.stopImmediatePropagation) e.stopImmediatePropagation(); }
  if ($) {
    ['mousedown', 'touchstart', 'pointerdown'].forEach(function (ev) {
      window.addEventListener(ev, function (e) { if (env.block && env.active && blockedTarget(e.target)) stop(e); }, true);
    });
    /* only the pressing down is blocked: if the timer misses the release it stays stuck on its red "held" colour */
    window.addEventListener('keydown', function (e) { if (env.block && env.active && !/INPUT|TEXTAREA|SELECT|BUTTON/.test((e.target || {}).tagName || '')) { e.preventDefault(); stop(e); } }, true);
    /* the arrows in the scramble window ask for the next scramble: only the host can skip ahead */
    window.addEventListener('click', function (e) {
      if (!env.active || !R) return;
      var t = e.target && e.target.closest && e.target.closest('.zsb, .za-catbtn');
      if (!t) return;
      if (t.classList.contains('za-catbtn')) { e.preventDefault(); stop(e); roomMenu(); return; }
      if (t.getAttribute('title') === 'New scramble') {
        e.preventDefault(); stop(e);
        if (!R.next()) toast(R.my.st === 'done' ? 'The host starts the next scramble when everybody is done' : 'Finish your solve first');
      }
    }, true);
    $(window).on('beforeunload pagehide', function () { if (R) { try { R.close(); } catch (e) {} } suspend(); });
    $(function () { setTimeout(restoreAfterCrash, 600); });
  }

  /* "Delete" on the Timer's quick buttons, in a room: the time is thrown away for everybody and the scramble can be solved again */
  function redoThen(cb) {
    if (!R) return false;
    if (!R.redo()) { toast('Nothing to redo yet'); return true; }
    if (cb) cb();
    return true;
  }

  var API = { render: render, createRoom: createRoom, PUZZLES: PUZZLES, fmt: fmt, validCode: validCode, barText: barText, inRoom: inRoom, resume: resume, suspend: suspend,
    redoThen: redoThen, _room: function () { return R; }, _leave: leave, _env: env };
  G.ZT_BATTLE = API;
  if (typeof module !== 'undefined' && module.exports) module.exports = API;
})(typeof window !== 'undefined' ? window : globalThis);
