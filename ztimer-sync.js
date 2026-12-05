/* ZTimer Web: sync with the ZTimer app through Supabase.
   The data that travels is the APP's format (puzzle type, category, time in ms, penalty 0/1/2, date in ms),
   not csTimer's. This file turns csTimer sessions into that format and back.
   Setup: put your Supabase URL and anon key in ztimer-sync-config.js (see supabase/README.md). */
(function () {
  'use strict';
  var CFG = window.ZT_SYNC_CONFIG || { url: '', key: '' };
  /* csTimer scramble type  <->  the app's puzzle type */
  var MAP = [['333', '333'], ['222so', '222'], ['444wca', '444'], ['555wca', '555'], ['666wca', '666'], ['777wca', '777'], ['skbso', 'skewb'], ['mgmp', 'mega'], ['pyrso', 'pyra'],
    ['sqrs', 'sq1'], ['clkwca', 'clock'], ['333oh', '333oh'], ['333ni', '333bld'], ['444bld', '444bld'], ['555bld', '555bld'], ['333fm', '333fmc'], ['ftoso', 'fto']];
  var SKIP = { '333mbld': 1, 'r3ni': 1 };   /* multi-blind results are points, not times: left out so nothing gets mangled */
  function toApp(t) { for (var i = 0; i < MAP.length; i++) if (MAP[i][0] === t) return MAP[i][1]; return t; }
  function toWebType(a) { for (var i = 0; i < MAP.length; i++) if (MAP[i][1] === a) return MAP[i][0]; return a; }

  function fnv(s) { var h = 0x811c9dc5; s = String(s || ''); for (var i = 0; i < s.length; i++) { h ^= s.charCodeAt(i); h = Math.imul(h, 0x01000193); } return (h >>> 0).toString(16); }
  function uidOf(date, time, scr) { return date + '-' + time + '-' + fnv(scr); }
  function pen2app(p) { return p === -1 ? 2 : p === 2000 ? 1 : 0; }
  function pen2web(p) { p = p % 100; return p === 2 ? -1 : p === 1 ? 2000 : 0; }

  function archAll() { try { return JSON.parse(localStorage.ztArchive || '{}'); } catch (e) { return {}; } }
  /* apply archive changes that came from another device: ops[sessionName|puzzle] = {add:[solves], del:{uid:1}} */
  function applyArch(ops, B) {
    var all = archAll(), n = 0;
    Object.keys(ops).forEach(function (ak) {
      var O = ops[ak], ix = ak.lastIndexOf('|'), name = ak.slice(0, ix), scr = ak.slice(ix + 1), pp = B.parseSess(name), cat = /^\d+$/.test(name) ? 'Normal' : (pp[1] || 'Normal');
      function uidFor(r) { var tm = Math.round(Number(r.ms)) || 0, ts = Math.floor(Number(r.ts)) || 0; return st.map[scr + '|' + cat + '|' + ts + '|' + tm + '|' + fnv(r.scr || '')] || uidOf(ts * 1000, tm, r.scr || ''); }
      var keep = (all[ak] || []).filter(function (r) { if (O.del[uidFor(r)]) { n++; return false; } return true; }), have = {};
      keep.forEach(function (r) { have[uidFor(r)] = 1; });
      O.add.forEach(function (p) {
        var r = { ms: p.time, pen: pen2web(p.penalty), scr: p.scramble || '', cmt: p.comment || '', ts: Math.floor(p.date / 1000) };
        if (have[uidFor(r)]) return; keep.push(r); n++;
      });
      all[ak] = keep;
    });
    if (n) { try { localStorage.ztArchive = JSON.stringify(all); } catch (e) {} }
    return n;
  }
  function load() { try { return JSON.parse(localStorage.ztSync || '{}'); } catch (e) { return {}; } }
  function save(s) { try { localStorage.ztSync = JSON.stringify(s); } catch (e) {} }
  var st = load(); st.map = st.map || {}; st.hashes = st.hashes || {};
  function persist() { save(st); }
  function configured() { return !!(CFG.url && CFG.key); }

  function wait(ms) { return new Promise(function (r) { setTimeout(r, ms); }); }
  function once(body, fn) {
    var ctl = window.AbortController ? new AbortController() : null, to = ctl ? setTimeout(function () { ctl.abort(); }, 45000) : null;
    return fetch(CFG.url.replace(/\/$/, '') + '/rest/v1/rpc/' + (fn || 'zt_sync'), {
      method: 'POST', headers: { 'Content-Type': 'application/json', apikey: CFG.key, Authorization: 'Bearer ' + CFG.key }, body: JSON.stringify(body), signal: ctl ? ctl.signal : undefined
    }).then(function (r) {
      clearTimeout(to);
      if (r.ok) return r.json();
      /* say what the server really said, not only the number */
      return r.text().then(function (t) {
        var m = ''; try { var j = JSON.parse(t); m = j.message || j.error || ''; } catch (e) {}
        var err = new Error('Server answered ' + r.status + (m ? ': ' + String(m).slice(0, 120) : '')); err.status = r.status; throw err;
      });
    }, function (e) { clearTimeout(to); var err = new Error(e && e.name === 'AbortError' ? 'The server took too long to answer.' : 'No connection to the sync server.'); err.transient = true; throw err; });
  }
  /* a hiccup (timeout, no connection, 5xx, too many requests) is tried again twice before giving up */
  function rpc(body, fn) {
    var tries = 0;
    function go() {
      return once(body, fn).catch(function (e) {
        var retry = e.transient || e.status === 429 || (e.status >= 500 && e.status < 600);
        if (!retry || ++tries > 2) throw e;
        return wait(1200 * tries).then(go);
      });
    }
    return go();
  }

  /* ---- read everything the website has, in the app's format ---- */
  function sessionMeta() { try { return JSON.parse(kernel.getProp('sessionData')) || {}; } catch (e) { return {}; } }
  function collect(B) {
    var meta = sessionMeta(), list = B.sessionsList().filter(function (s) { return /^\d+$/.test(s.v); });
    return Promise.all(list.map(function (s) {
      var idx = parseInt(s.v, 10), m = meta[idx] || {}, scr = (m.opt && m.opt.scrType) || '333', pp = B.parseSess(s.name), cat = pp[1] || 'Normal';
      if (/^\d+$/.test(s.name)) cat = 'Normal';
      return Promise.resolve(storage.get(idx)).then(function (times) {
        return { v: s.v, name: s.name, scr: scr, cat: cat, times: times || [] };
      });
    })).then(function (sess) {
      var rows = [];
      sess.forEach(function (S) {
        if (SKIP[S.scr] || SKIP[toApp(S.scr)]) return;
        S.times.forEach(function (e, i) {
          var pen = e[0][0], tm = Math.round(Number(e[0][1])) || 0, scrm = e[1] || '', com = e[2] || '', ts = Math.floor(Number(e[3])) || 0, date = ts * 1000;
          var key = S.scr + '|' + S.cat + '|' + ts + '|' + tm + '|' + fnv(scrm);
          var row = { key: key, sess: S, i: i, puzzle: toApp(S.scr), category: S.cat, time: tm, penalty: pen2app(pen), date: date, scramble: scrm, comment: com, history: false };
          row.uid = st.map[key] || uidOf(date, tm, scrm);
          row.hash = fnv([row.puzzle, row.category, row.time, row.penalty, row.date, row.scramble, row.comment].join('\u0001'));
          rows.push(row);
        });
      });
      /* solves archived on this website (the app's history): same rows, flagged, so archiving is not a delete */
      var all = archAll();
      Object.keys(all).forEach(function (k) {
        var ix = k.lastIndexOf('|'), name = k.slice(0, ix), scr = k.slice(ix + 1);
        if (SKIP[scr] || SKIP[toApp(scr)]) return;
        var pp = B.parseSess(name), cat = /^\d+$/.test(name) ? 'Normal' : (pp[1] || 'Normal');
        (all[k] || []).forEach(function (r) {
          var tm = Math.round(Number(r.ms)) || 0, ts = Math.floor(Number(r.ts)) || 0, scrm = r.scr || '', com = r.cmt || '', key = scr + '|' + cat + '|' + ts + '|' + tm + '|' + fnv(scrm);
          var row = { key: key, arch: k, puzzle: toApp(scr), category: cat, time: tm, penalty: pen2app(r.pen || 0), date: ts * 1000, scramble: scrm, comment: com, history: true };
          row.uid = st.map[key] || uidOf(row.date, tm, scrm);
          row.hash = fnv([row.puzzle, row.category, row.time, row.penalty, row.date, row.scramble, row.comment].join('\u0001') + '\u0001H');
          rows.push(row);
        });
      });
      /* two solves with the same uid (same moment, time and scramble) are one solve to the server: keep the last */
      var seen = {}, uniq = [];
      rows.forEach(function (r) { seen[r.uid] = r; });
      rows.forEach(function (r) { if (seen[r.uid] === r) uniq.push(r); });
      return { rows: uniq, sessions: sess };
    });
  }
  function wire(r) { return { uid: r.uid, puzzle: r.puzzle, category: r.category, time: r.time, penalty: r.penalty, date: r.date, scramble: r.scramble, comment: r.comment, history: !!r.history }; }

  /* ---- put solves from other devices into the website's sessions ---- */
  function applyPulled(B, pulled, snap) {
    if (!pulled.length) return Promise.resolve(0);
    var byKey = {}, bySess = {};
    snap.rows.forEach(function (r) { byKey[r.uid] = r; });
    var archOps = {}, groups = {};   /* target session name -> {scr, cat, adds:[], dels:{}, edits:{}} */
    pulled.forEach(function (p) {
      if (SKIP[p.puzzle]) return;
      var scr = toWebType(p.puzzle), cat = p.category || 'Normal', pname = B.puzzleName(scr), name = pname + ' / ' + cat;
      /* the website's first 3x3x3 category is the session simply called "1" */
      if (scr === '333' && cat === 'Normal' && !B.findSess(name)) { var legacy = B.sessionsList().filter(function (s) { return s.name === '1'; })[0]; if (legacy) name = '1'; }
      var g = groups[name] || (groups[name] = { name: name, scr: scr, cat: cat, adds: [], dels: {}, edits: {} });
      var ak = name + '|' + scr, A = archOps[ak] || (archOps[ak] = { add: [], del: {} });
      if (p.deleted) { A.del[p.uid] = 1; g.dels[p.uid] = 1; return; }
      if (p.history) {   /* archived on another device: it leaves the session here and goes to the archive */
        if (!(byKey[p.uid] && byKey[p.uid].history)) A.add.push(p);
        if (byKey[p.uid] && !byKey[p.uid].history) g.dels[p.uid] = 1;
        return;
      }
      if (byKey[p.uid] && byKey[p.uid].history) A.del[p.uid] = 1;   /* unarchived elsewhere: back into the session */
      if (byKey[p.uid] && !byKey[p.uid].history) { var same = fnv([p.puzzle, p.category || 'Normal', p.time, p.penalty, Math.floor(p.date / 1000) * 1000, p.scramble || '', p.comment || ''].join('\u0001')) === byKey[p.uid].hash; if (!same) g.edits[p.uid] = p; }
      else g.adds.push(p);
    });
    var names = Object.keys(groups), changed = 0, chain = Promise.resolve();
    var cur = B.sessSel().find('option:selected').text();
    names.forEach(function (name) {
      chain = chain.then(function () {
        var g = groups[name], s = B.findSess(name), old = [];
        var get = s ? Promise.resolve(storage.get(parseInt(s.v, 10))).then(function (t) { old = t || []; }) : Promise.resolve();
        return get.then(function () {
          var out = [], did = false;
          old.forEach(function (e) {
            var et = Math.round(Number(e[0][1])) || 0, ets = Math.floor(Number(e[3])) || 0, key = g.scr + '|' + g.cat + '|' + ets + '|' + et + '|' + fnv(e[1] || ''), uid = st.map[key] || uidOf(ets * 1000, et, e[1] || '');
            if (g.dels[uid]) { did = true; changed++; return; }
            var ed = g.edits[uid];
            if (ed) { e = [[pen2web(ed.penalty), ed.time], ed.scramble || '', ed.comment || '', e[3]]; did = true; changed++; }
            out.push(e);
          });
          g.adds.forEach(function (p) {
            out.push([[pen2web(p.penalty), p.time], p.scramble || '', p.comment || '', Math.floor(p.date / 1000)]); did = true; changed++;
          });
          if (!did) return;
          out.sort(function (a, b) { return (a[3] || 0) - (b[3] || 0); });
          return new Promise(function (res) { B.replaceSession(s ? s.v : null, name === '1' ? '1' : name, g.scr, out, res); });
        });
      });
    });
    return chain.then(function () {
      changed += applyArch(archOps, B);
      var back = B.findSess(cur); if (back) B.goSession(back.v);
      return changed;
    });
  }

  /* ---- one full round: send what changed here, fetch what changed elsewhere ---- */
  var busy = false;
  function sync(B, opts) {
    opts = opts || {};
    if (!configured()) return Promise.reject(new Error('Sync server not set up yet. See supabase/README.md.'));
    if (!st.code) return Promise.reject(new Error('Create or enter a sync code first.'));
    if (busy) return Promise.resolve({ busy: true });
    busy = true;
    /* another tab may have synced a moment ago: start from what it saved, not from an old copy */
    var disk = load(); if (disk.code === st.code && disk.since) { st = disk; st.map = st.map || {}; st.hashes = st.hashes || {}; }
    var pulled = [], sent = 0;
    return collect(B).then(function (snap) {
      var present = {}; snap.rows.forEach(function (r) { present[r.uid] = 1; });
      var push = [];
      snap.rows.forEach(function (r) { if (st.hashes[r.uid] !== r.hash) push.push(r); });
      var gone = Object.keys(st.hashes).filter(function (u) { return !present[u]; });
      var items = push.map(wire).concat(gone.map(function (u) { return { uid: u, deleted: true, puzzle: 'other', time: 0, date: 0 }; }));
      var since = st.since || null, nick = opts.nick !== undefined ? opts.nick : st.nick || null, i = 0, nickSaved = null;
      function step() {
        var batch = items.slice(i, i + 500); i += 500;
        return rpc({ p_code: st.code, p_nick: nick, p_since: since, p_solves: batch }).then(function (r) {
          if (r.error) { var e = new Error(r.error === 'nick_taken' ? 'That nickname is already taken.' : r.error === 'bad_nick' ? 'Nicknames are 3 to 20 letters, numbers or _.' : r.error === 'bad_code' ? 'The server refused the sync code.' : r.error === 'too_many' ? 'Too many solves in one go, please try again.' : 'The server had a problem' + (r.detail ? ': ' + r.detail : '.')); e.code = r.error; throw e; }
          nick = null; nickSaved = r.nick; sent += batch.length; since = r.server_time || since;
          (r.solves || []).forEach(function (s) { pulled.push(s); });
          if (r.more) return step();
          if (i < items.length) return step();
        });
      }
      return step().then(function () {
        push.forEach(function (r) { st.hashes[r.uid] = r.hash; st.map[r.key] = r.uid; });
        gone.forEach(function (u) { delete st.hashes[u]; });
        if (nickSaved !== null) st.nick = nickSaved;
        var fresh = pulled; /* applyPulled skips anything identical to what is already here */
        return applyPulled(B, fresh, snap).then(function (n) { return { snap: snap, since: since, pulled: pulled, fresh: fresh, applied: n }; });
      });
    }).then(function (res) {
      /* remember what each pulled solve looks like on this website, so it never bounces back to the server */
      res.pulled.forEach(function (p) {
        if (p.deleted) { delete st.hashes[p.uid]; return; }
        var scr = toWebType(p.puzzle), cat = p.category || 'Normal', ts = Math.floor(p.date / 1000);
        st.map[scr + '|' + cat + '|' + ts + '|' + p.time + '|' + fnv(p.scramble || '')] = p.uid;
        st.hashes[p.uid] = fnv([p.puzzle, cat, p.time, pen2app(pen2web(p.penalty)), ts * 1000, p.scramble || '', p.comment || ''].join('\u0001') + (p.history ? '\u0001H' : ''));
      });
      st.since = res.since; st.last = Date.now(); st.err = ''; persist();
      /* the settings (theme, colours, timer options) travel with the solves; a problem here never breaks the solve sync */
      var sp = B && B.settingsSync ? B.settingsSync(function (fn, body) { return rpc(body, fn); }, st.code).catch(function () { return false; }) : Promise.resolve(false);
      return sp.then(function (changed) { busy = false; return { sent: sent, got: res.pulled.length, applied: res.applied, settings: !!changed }; });
    }).catch(function (e) { busy = false; st.err = e && e.message || ''; persist(); throw e; });
  }

  /* a tiny question the server answers in a blink: has anything changed since my last sync? */
  function poll() {
    if (!configured() || !st.code || busy) return Promise.resolve(false);
    var disk = load(); if (disk.code === st.code && disk.since && disk.since > (st.since || '')) { st = disk; st.map = st.map || {}; st.hashes = st.hashes || {}; }
    var sat = 0; try { sat = +localStorage.ztSetAt || 0; } catch (e) {}
    return once({ p_code: st.code, p_since: st.since || null, p_settings_at: sat }, 'zt_poll').then(function (r) { return !!(r && r.changed); }, function () { return false; });
  }

  function makeCode() {
    var a = new Uint8Array(20); crypto.getRandomValues(a);
    var ch = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789', out = '';
    for (var i = 0; i < a.length; i++) { out += ch[a[i] % ch.length]; if (i % 5 === 4 && i < a.length - 1) out += '-'; }
    return out;
  }
  window.ZTSync = {
    configured: configured, state: function () { return st; }, makeCode: makeCode, sync: sync, poll: poll,
    setCode: function (c) { c = String(c || '').trim().toUpperCase(); if (c.length < 16) return false; st.code = c; st.since = null; st.hashes = {}; st.map = {}; persist(); return true; },
    signOut: function () { st = { map: {}, hashes: {} }; persist(); },
    setNick: function (n) { st.nick = n; persist(); }, setAuto: function (v) { st.auto = !!v; persist(); }
  };
})();
