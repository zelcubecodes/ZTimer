/* ZTimer Web: sync with the ZTimer app through Supabase.
   The data that travels is the APP's format (puzzle type, category, time in ms, penalty 0/1/2, date in ms),
   not csTimer's. This file turns csTimer sessions into that format and back.
   Setup: put your Supabase URL and anon key in ztimer-sync-config.js (see supabase/README.md).

   How a solve is recognised (the same rules as the app, see SyncIdentity.java / SyncReconciler.java):
   - Every solve has a uid, a random id that is made once and then never changes. It is remembered in st.map
     (content key -> list of uids). The time, date and scramble are NOT an identity: two real solves can share them.
   - The content key is used for one thing only: to link a solve here that has never been synced to the server's copy of
     the same solve, one to one (a server copy is linked to at most one local solve). That is what keeps entering the sync
     code again, an interrupted sync or a second browser from adding anything twice.
   - A sync downloads first and fits it to what is here, then uploads what changed. Deletions travel as tombstones. */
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
  /* the id older versions made from date, time and scramble: only used to recognise ids that are already on the server */
  function legacyUid(date, time, scr) { return date + '-' + time + '-' + fnv(scr); }
  function newUid() {
    try { if (window.crypto && crypto.randomUUID) return crypto.randomUUID(); } catch (e) {}
    var a = new Uint8Array(16); crypto.getRandomValues(a); a[6] = (a[6] & 15) | 64; a[8] = (a[8] & 63) | 128;
    var h = Array.prototype.map.call(a, function (b) { return (b + 256).toString(16).slice(1); }).join('');
    return h.slice(0, 8) + '-' + h.slice(8, 12) + '-' + h.slice(12, 16) + '-' + h.slice(16, 20) + '-' + h.slice(20);
  }
  function pen2app(p) { return p === -1 ? 2 : p === 2000 ? 1 : 0; }
  function pen2web(p) { p = p % 100; return p === 2 ? -1 : p === 1 ? 2000 : 0; }
  /* what two copies of one solve have in common even when one only knows the time of day to the second */
  function keyOf(scr, cat, ts, tm, scrm) { return scr + '|' + cat + '|' + ts + '|' + tm + '|' + fnv(scrm); }
  function hashOf(puzzle, category, time, penalty, date, scramble, comment, history) {
    return fnv([puzzle, category, time, penalty, date, scramble, comment].join('\u0001') + (history ? '\u0001H' : ''));
  }

  function archAll() { try { return JSON.parse(localStorage.ztArchive || '{}'); } catch (e) { return {}; } }
  function load() { try { return JSON.parse(localStorage.ztSync || '{}'); } catch (e) { return {}; } }
  /* returns false when the browser has no room left (localStorage is about 5 MB for the whole site) */
  function save(s) { try { localStorage.ztSync = JSON.stringify(s); return true; } catch (e) { return false; } }
  /* st.map used to hold one uid per key; it now holds a list (several real solves can share a key) */
  function norm(s) {
    s.map = s.map || {}; s.hashes = s.hashes || {};
    Object.keys(s.map).forEach(function (k) { if (typeof s.map[k] === 'string') s.map[k] = [s.map[k]]; });
    return s;
  }
  var st = norm(load());
  function persist() { return save(st); }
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

  /* ---- uids ---- */
  /* Gives every row its uid: the n-th row with a given content key gets the n-th uid remembered for that key. Rows with
     the same key are interchangeable, so which of them gets which uid does not matter. A uid that older versions made
     and that the server already knows is reused, so upgrading uploads nothing again. */
  function assign(rows) {
    var seen = {}, used = {};
    rows.forEach(function (r) {
      var k = seen[r.key] || 0; seen[r.key] = k + 1;
      var list = st.map[r.key] || (st.map[r.key] = []);
      while (list.length <= k) {
        var lg = legacyUid(r.date, r.time, r.scramble);
        list.push(st.hashes[lg] && !used[lg] && list.indexOf(lg) < 0 ? lg : newUid());
      }
      if (used[list[k]]) list[k] = newUid();
      r.uid = list[k]; used[r.uid] = 1;
    });
  }
  /* forget uids of solves that no longer exist (the lists only ever hold uids of solves that are here) */
  function pruneMap(present) {
    Object.keys(st.map).forEach(function (k) {
      var l = st.map[k].filter(function (u) { return present[u]; });
      if (l.length) st.map[k] = l; else delete st.map[k];
    });
  }
  function forget(uids) {
    var any = false; for (var u in uids) { any = true; break; } if (!any) return;
    Object.keys(st.map).forEach(function (k) {
      var l = st.map[k].filter(function (u) { return !uids[u]; });
      if (l.length) st.map[k] = l; else delete st.map[k];
    });
  }
  function bind(key, uid) { var l = st.map[key] || (st.map[key] = []); if (l.indexOf(uid) < 0) l.push(uid); }
  function unbind(key, uid) { var l = st.map[key]; if (!l) return; var i = l.indexOf(uid); if (i >= 0) l.splice(i, 1); if (!l.length) delete st.map[key]; }
  function relabel(key, from, to) {
    var l = st.map[key] || (st.map[key] = []), i = l.indexOf(from), j = l.indexOf(to);
    if (j >= 0) { if (i >= 0) l.splice(i, 1); } else if (i >= 0) l[i] = to; else l.push(to);
  }

  /* ---- read everything the website has, in the app's format ---- */
  function sessionMeta() { try { return JSON.parse(kernel.getProp('sessionData')) || {}; } catch (e) { return {}; } }
  function entryKey(e, scr, cat) { return keyOf(scr, cat, Math.floor(Number(e[3])) || 0, Math.round(Number(e[0][1])) || 0, e[1] || ''); }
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
          var row = { key: keyOf(S.scr, S.cat, ts, tm, scrm), sess: S, i: i, puzzle: toApp(S.scr), category: S.cat, time: tm, penalty: pen2app(pen), date: date, scramble: scrm, comment: com, history: false };
          row.hash = hashOf(row.puzzle, row.category, row.time, row.penalty, row.date, row.scramble, row.comment, false);
          rows.push(row);
        });
      });
      /* solves archived on this website (the app's history): same rows, flagged, so archiving is not a delete */
      var all = archAll();
      Object.keys(all).forEach(function (k) {
        var ix = k.lastIndexOf('|'), name = k.slice(0, ix), scr = k.slice(ix + 1);
        if (SKIP[scr] || SKIP[toApp(scr)]) return;
        var pp = B.parseSess(name), cat = /^\d+$/.test(name) ? 'Normal' : (pp[1] || 'Normal');
        (all[k] || []).forEach(function (r, ai) {
          var tm = Math.round(Number(r.ms)) || 0, ts = Math.floor(Number(r.ts)) || 0, scrm = r.scr || '', com = r.cmt || '';
          var row = { key: keyOf(scr, cat, ts, tm, scrm), arch: k, ai: ai, aname: name, ascr: scr, puzzle: toApp(scr), category: cat, time: tm, penalty: pen2app(r.pen || 0), date: ts * 1000, scramble: scrm, comment: com, history: true };
          row.hash = hashOf(row.puzzle, row.category, row.time, row.penalty, row.date, row.scramble, row.comment, true);
          rows.push(row);
        });
      });
      /* Rows that are identical down to the second, the time, the scramble, the penalty and the comment are not real separate
         solves (a real solve takes time, so two cannot end in the same second with the same scramble). They are copies made by
         an old sync bug. They are left out of the sync (never uploaded, never deleted) until the user has looked at them. */
      var twin = {}, kept = [], held = [];
      rows.forEach(function (r) {
        if (r.scramble.length >= 5 && r.date > 0) {
          var sig = r.key + '|' + r.penalty + '|' + r.comment + '|' + (r.history ? 1 : 0);
          if (twin[sig]) { held.push(r); return; }
          twin[sig] = 1;
        }
        kept.push(r);
      });
      assign(kept);
      return { rows: kept, held: held, sessions: sess };
    });
  }
  function wire(r) { return { uid: r.uid, puzzle: r.puzzle, category: r.category, time: r.time, penalty: r.penalty, date: r.date, scramble: r.scramble, comment: r.comment, history: !!r.history }; }
  function pulledHash(p) {
    var cat = p.category || 'Normal', ts = Math.floor(p.date / 1000);
    return hashOf(p.puzzle, cat, p.time, pen2app(pen2web(p.penalty)), ts * 1000, p.scramble || '', p.comment || '', !!p.history);
  }
  function pulledKey(p) { return keyOf(toWebType(p.puzzle), p.category || 'Normal', Math.floor(p.date / 1000), p.time, p.scramble || ''); }
  function recOf(p) { return { ms: p.time, pen: pen2web(p.penalty), scr: p.scramble || '', cmt: p.comment || '', ts: Math.floor(p.date / 1000) }; }
  function entryOf(p, ts) { return [[pen2web(p.penalty), p.time], p.scramble || '', p.comment || '', ts === undefined ? Math.floor(p.date / 1000) : ts]; }

  /* ---- put solves from other devices into the website's sessions ----
     What is done for each solve the server sent:
       deleted        -> remove the solve that has that uid (wherever it is), and forget the uid for good;
       known uid      -> change it when the content differs;
       unknown uid    -> a solve here that was never synced and is the same solve is linked to the server's uid (not added again);
                         otherwise it is added. */
  function plan(snap, pulled) {
    var byUid = {}, fresh = {}, ops = { dels: [], edits: [], adds: [], links: [], forgets: {} };
    snap.rows.forEach(function (r) {
      byUid[r.uid] = r;
      if (st.hashes[r.uid] === undefined) (fresh[r.key] = fresh[r.key] || []).push(r);
    });
    var gone = {};
    pulled.forEach(function (p) {
      if (SKIP[p.puzzle]) return;
      if (p.deleted) {
        gone[p.uid] = 1; ops.forgets[p.uid] = 1;
        var r = byUid[p.uid];
        if (r) { ops.dels.push(r); delete byUid[p.uid]; var q = fresh[r.key]; if (q && q.indexOf(r) >= 0) q.splice(q.indexOf(r), 1); }
        return;
      }
      delete gone[p.uid]; delete ops.forgets[p.uid];
      var key = pulledKey(p), mine = byUid[p.uid];
      if (!mine) {
        var q2 = fresh[key], match = q2 && q2.shift();
        if (match) { ops.links.push({ row: match, from: match.uid, to: p.uid }); delete byUid[match.uid]; match.uid = p.uid; byUid[p.uid] = match; mine = match; }
      }
      if (!mine) { ops.adds.push({ p: p, key: key }); return; }
      var same = pulledHash(p) === mine.hash;
      if (!!p.history !== !!mine.history) ops.edits.push({ row: mine, p: p, key: key, move: true });
      else if (!same) ops.edits.push({ row: mine, p: p, key: key });
    });
    return ops;
  }

  function sessionName(B, scr, cat) {
    var name = B.puzzleName(scr) + ' / ' + cat;
    /* the website's first 3x3x3 category is the session simply called "1" */
    if (scr === '333' && cat === 'Normal' && !B.findSess(name)) { var legacy = B.sessionsList().filter(function (s) { return s.name === '1'; })[0]; if (legacy) name = '1'; }
    return name;
  }

  function applyPulled(B, pulled, snap) {
    if (!pulled.length) return Promise.resolve(0);
    var ops = plan(snap, pulled), changed = 0;
    /* identity bookkeeping first: it is only a list of ids, and it must be right even if the page is closed half way */
    ops.links.forEach(function (l) { relabel(l.row.key, l.from, l.to); });
    ops.edits.forEach(function (e) { if (e.key !== e.row.key) { unbind(e.row.key, e.row.uid); bind(e.key, e.row.uid); } });
    ops.adds.forEach(function (a) { bind(a.key, a.p.uid); });
    forget(ops.forgets);

    var groups = {}, arch = {};
    function G(name, scr, cat) { return groups[name] || (groups[name] = { name: name, scr: scr, cat: cat, dels: {}, edits: {}, adds: [] }); }
    function A(ak) { return arch[ak] || (arch[ak] = { del: {}, add: [] }); }
    function rowSess(r) { var S = r.sess; return G(S.name, S.scr, S.cat); }
    ops.dels.forEach(function (r) { if (r.history) A(r.arch).del[r.ai] = r.key; else rowSess(r).dels[r.i] = r.key; });
    ops.edits.forEach(function (e) {
      var r = e.row, p = e.p;
      if (e.move) {   /* archived or unarchived on another device */
        if (r.history) A(r.arch).del[r.ai] = r.key; else rowSess(r).dels[r.i] = r.key;
        var scr = toWebType(p.puzzle), cat = p.category || 'Normal';
        if (p.history) A(sessionName(B, scr, cat) + '|' + scr).add.push(recOf(p));
        else G(sessionName(B, scr, cat), scr, cat).adds.push(p);
      } else if (r.history) { A(r.arch).del[r.ai] = r.key; A(r.arch).add.push(recOf(p)); }
      else rowSess(r).edits[r.i] = { p: p, key: r.key };
    });
    ops.adds.forEach(function (a) {
      var p = a.p, scr = toWebType(p.puzzle), cat = p.category || 'Normal', name = sessionName(B, scr, cat);
      if (p.history) A(name + '|' + scr).add.push(recOf(p)); else G(name, scr, cat).adds.push(p);
    });

    var chain = Promise.resolve(), cur = B.sessSel().find('option:selected').text();
    Object.keys(groups).forEach(function (name) {
      chain = chain.then(function () {
        var g = groups[name], s = B.findSess(name), old = [];
        var get = s ? Promise.resolve(storage.get(parseInt(s.v, 10))).then(function (t) { old = t || []; }) : Promise.resolve();
        return get.then(function () {
          var out = [], did = false;
          old.forEach(function (e, i) {
            var key = g.dels[i] !== undefined || g.edits[i] ? entryKey(e, g.scr, g.cat) : null;
            /* the entry must still be the one that was read when the plan was made, or it is left alone */
            if (g.dels[i] !== undefined && key === g.dels[i]) { did = true; changed++; return; }
            var ed = g.edits[i];
            if (ed && key === ed.key) { e = entryOf(ed.p, e[3]); did = true; changed++; }
            out.push(e);
          });
          g.adds.forEach(function (p) { out.push(entryOf(p)); did = true; changed++; });
          if (!did) return;
          out.sort(function (a, b) { return (a[3] || 0) - (b[3] || 0); });
          return new Promise(function (res) { B.replaceSession(s ? s.v : null, name === '1' ? '1' : name, g.scr, out, res); });
        });
      });
    });
    return chain.then(function () {
      changed += applyArch(arch);
      var back = B.findSess(cur); if (back) B.goSession(back.v);
      return changed;
    });
  }
  /* archive changes that came from another device: arch[sessionName|puzzle] = {del: {index: key}, add: [records]} */
  function applyArch(arch) {
    var all = archAll(), n = 0;
    Object.keys(arch).forEach(function (ak) {
      var O = arch[ak], ix = ak.lastIndexOf('|'), name = ak.slice(0, ix), scr = ak.slice(ix + 1), pp = null, cat = null;
      var list = (all[ak] || []).slice(), keep = [];
      list.forEach(function (r, i) {
        if (O.del[i] !== undefined) {
          /* the record must still be the one that was read when the plan was made */
          if (!cat) { cat = /^\d+$/.test(name) ? 'Normal' : ((window.ZT_BRIDGE && ZT_BRIDGE.parseSess(name)[1]) || 'Normal'); }
          if (keyOf(scr, cat, Math.floor(Number(r.ts)) || 0, Math.round(Number(r.ms)) || 0, r.scr || '') === O.del[i]) { n++; return; }
        }
        keep.push(r);
      });
      O.add.forEach(function (r) { keep.push(r); n++; });
      all[ak] = keep;
    });
    if (n) { try { localStorage.ztArchive = JSON.stringify(all); } catch (e) {} }
    return n;
  }
  /* what the server has now for each solve it just sent, so it never bounces back */
  function settle(pulled) {
    pulled.forEach(function (p) {
      if (SKIP[p.puzzle]) return;
      if (p.deleted) { delete st.hashes[p.uid]; return; }
      st.hashes[p.uid] = pulledHash(p);
    });
  }

  /* ---- one full round: fit what changed elsewhere, then send what changed here ---- */
  var busy = false;
  function sync(B, opts) {
    opts = opts || {};
    if (!configured()) return Promise.reject(new Error('Sync server not set up yet. See supabase/README.md.'));
    if (!st.code) return Promise.reject(new Error('Create or enter a sync code first.'));
    if (busy) return Promise.resolve({ busy: true });
    busy = true;
    /* another tab may have synced a moment ago: start from what it saved, not from an old copy */
    var disk = load(); if (disk.code === st.code && disk.since) st = norm(disk);
    var nick = opts.nick !== undefined ? opts.nick : st.nick || null, nickSaved = null, sent = 0, got = 0, applied = 0, held = 0;
    function check(r) {
      if (r.error) { var e = new Error(r.error === 'nick_taken' ? 'That nickname is already taken.' : r.error === 'bad_nick' ? 'Nicknames are 3 to 20 letters, numbers or _.' : r.error === 'bad_code' ? 'The server refused the sync code.' : r.error === 'too_many' ? 'Too many solves in one go, please try again.' : 'The server had a problem' + (r.detail ? ': ' + r.detail : '.')); e.code = r.error; throw e; }
      return r;
    }
    /* sends items in batches of 500 and downloads everything that changed since `since`, following the server's paging */
    function exchange(items, since) {
      var i = 0, pulled = [];
      function step() {
        var batch = items.slice(i, i + 500); i += 500;
        return rpc({ p_code: st.code, p_nick: nick, p_since: since, p_solves: batch }).then(function (r) {
          check(r); nick = null; if (r.nick !== undefined && r.nick !== null) nickSaved = r.nick;
          since = r.server_time || since;
          (r.solves || []).forEach(function (s) { pulled.push(s); });
          if (r.more || i < items.length) return step();
        });
      }
      return step().then(function () { return { since: since, pulled: pulled }; });
    }
    return collect(B).then(function (snap) {
      held = snap.held.length;
      return exchange([], st.since || null).then(function (d) {
        got += d.pulled.length;
        return applyPulled(B, d.pulled, snap).then(function (n) {
          applied += n; settle(d.pulled); st.since = d.since; persist();   /* saved only after it is applied: an interrupted sync just does it again, harmlessly */
        });
      });
    }).then(function () { return collect(B); }).then(function (snap) {
      var present = {}; snap.rows.forEach(function (r) { present[r.uid] = 1; });
      var push = snap.rows.filter(function (r) { return st.hashes[r.uid] !== r.hash; });
      var gone = Object.keys(st.hashes).filter(function (u) { return !present[u]; });
      /* if everything seems to have vanished the sessions probably could not be read: do not tell the server to delete it all */
      if (gone.length && !snap.rows.length && !snap.held.length && Object.keys(st.hashes).length > 20) throw new Error('Sync paused: none of your solves could be read just now. Nothing was deleted. Reload the page and try again.');
      var items = push.map(wire).concat(gone.map(function (u) { return { uid: u, deleted: true, puzzle: 'other', time: 0, date: 0 }; }));
      if (!items.length) { pruneMap(present); return; }
      return exchange(items, st.since || null).then(function (u) {
        sent = items.length;
        push.forEach(function (r) { st.hashes[r.uid] = r.hash; });
        gone.forEach(function (x) { delete st.hashes[x]; });
        pruneMap(present);
        got += u.pulled.length;
        return applyPulled(B, u.pulled, snap).then(function (n) { applied += n; settle(u.pulled); st.since = u.since; persist(); });
      });
    }).then(function () {
      if (nickSaved !== null) st.nick = nickSaved;
      st.last = Date.now(); st.err = ''; st.held = held; var saved = persist();
      /* the settings (theme, colours, timer options, stars, layouts) travel with the solves; a problem here never breaks the solve sync */
      var sp = B && B.settingsSync ? B.settingsSync(function (fn, body) { return rpc(body, fn); }, st.code).catch(function () { return false; }) : Promise.resolve(false);
      return sp.then(function (changed) { busy = false; return { sent: sent, got: got, applied: applied, held: held, settings: !!changed, saved: saved }; });
    }).catch(function (e) { busy = false; st.err = e && e.message || ''; persist(); throw e; });
  }

  /* a tiny question the server answers in a blink: has anything changed since my last sync? */
  function poll() {
    if (!configured() || !st.code || busy) return Promise.resolve(false);
    var disk = load(); if (disk.code === st.code && disk.since && disk.since > (st.since || '')) st = norm(disk);
    var sat = 0; try { sat = +localStorage.ztSetAt || 0; } catch (e) {}
    return once({ p_code: st.code, p_since: st.since || null, p_settings_at: sat }, 'zt_poll').then(function (r) { return !!(r && r.changed); }, function () { return false; });
  }

  /* ---- copies made by the old sync bug: look at them, then remove them on request ---- */
  function findDuplicates(B) {
    return collect(B).then(function (snap) {
      var by = {}; snap.held.forEach(function (r) { (by[r.puzzle] = by[r.puzzle] || []).push(r); });
      return { extra: snap.held.length, byPuzzle: Object.keys(by).map(function (k) { return [k, by[k].length]; }), total: snap.rows.length + snap.held.length };
    });
  }
  /* removes the held-back copies (the first of each group stays). Returns how many were removed. */
  function removeDuplicates(B) {
    return collect(B).then(function (snap) {
      if (!snap.held.length) return 0;
      var drop = {}, dropArch = {};
      snap.held.forEach(function (r) { if (r.history) (dropArch[r.arch] = dropArch[r.arch] || {})[r.ai] = 1; else (drop[r.sess.name] = drop[r.sess.name] || { S: r.sess, idx: {} }).idx[r.i] = 1; });
      var chain = Promise.resolve(), n = 0;
      Object.keys(drop).forEach(function (name) {
        chain = chain.then(function () {
          var S = drop[name].S, idx = drop[name].idx, s = B.findSess(name);
          if (!s) return;
          return Promise.resolve(storage.get(parseInt(s.v, 10))).then(function (old) {
            var out = (old || []).filter(function (e, i) { if (idx[i]) { n++; return false; } return true; });
            return new Promise(function (res) { B.replaceSession(s.v, name === '1' ? '1' : name, S.scr, out, res); });
          });
        });
      });
      return chain.then(function () {
        var all = archAll(), changedArch = false;
        Object.keys(dropArch).forEach(function (ak) { all[ak] = (all[ak] || []).filter(function (r, i) { if (dropArch[ak][i]) { n++; changedArch = true; return false; } return true; }); });
        if (changedArch) { try { localStorage.ztArchive = JSON.stringify(all); } catch (e) {} }
        return n;
      });
    });
  }


  /* ---- categories ----
     A category is identified by the puzzle type and the category name (that is also how the app and the server identify it),
     not by csTimer's session number. Two sessions of the same puzzle with the same category name are one category. */
  function catKey(scr, name, parse) {
    var pp = parse(name);
    if (/^\d+$/.test(name)) return scr + '|Normal';
    if (!pp[1]) return null;                       /* a custom session name: left alone, never merged */
    return scr + '|' + pp[1].replace(/\s+/g, ' ').trim();
  }
  function catSessions(B) {
    var meta = sessionMeta();
    return B.sessionsList().filter(function (s) { return /^\d+$/.test(s.v); }).map(function (s) {
      var m = meta[parseInt(s.v, 10)] || {}, scr = (m.opt && m.opt.scrType) || '333';
      return { v: s.v, name: s.name, scr: scr, key: catKey(scr, s.name, B.parseSess) };
    });
  }
  /* groups of sessions that are really one category. The one named "Puzzle / Category" is kept in preference to a numbered one. */
  function planCategoryMerge(sessions) {
    var by = {};
    sessions.forEach(function (s) { if (s.key) (by[s.key] = by[s.key] || []).push(s); });
    return Object.keys(by).filter(function (k) { return by[k].length > 1; }).map(function (k) {
      var list = by[k].slice().sort(function (a, b) { var na = /^\d+$/.test(a.name) ? 1 : 0, nb = /^\d+$/.test(b.name) ? 1 : 0; return na - nb || (+a.v) - (+b.v); });
      return { key: k, scr: list[0].scr, sessions: list };
    });
  }
  function findCategoryDuplicates(B) {
    var groups = planCategoryMerge(catSessions(B));
    return Promise.all(groups.map(function (g) {
      return Promise.all(g.sessions.map(function (s) { return Promise.resolve(storage.get(parseInt(s.v, 10))).then(function (t) { return (t || []).length; }); })).then(function (n) {
        return { key: g.key, name: g.sessions[0].name, sessions: g.sessions.length, populated: n.filter(function (x) { return x > 0; }).length, solves: n.reduce(function (a, b) { return a + b; }, 0) };
      });
    }));
  }
  /* Merges every duplicate category into one session. Nothing is removed until the merged session exists and holds every solve:
     if anything does not add up, that group is left exactly as it was. */
  function mergeCategories(B, onBackup) {
    var groups = planCategoryMerge(catSessions(B)), done = { merged: 0, moved: 0, skipped: 0, newV: {} }, chain = Promise.resolve();
    function readAll(g) { return Promise.all(g.sessions.map(function (s) { return Promise.resolve(storage.get(parseInt(s.v, 10))).then(function (t) { return t || []; }); })); }
    if (onBackup) chain = chain.then(function () { return Promise.all(groups.map(readAll)).then(function (all) { return onBackup(groups.map(function (g, i) { return { key: g.key, sessions: g.sessions.map(function (s, j) { return { v: s.v, name: s.name, scr: s.scr, times: all[i][j] }; }) }; })); }); });
    groups.forEach(function (g) {
      chain = chain.then(function () {
        return readAll(g).then(function (all) {
          var total = all.reduce(function (n, t) { return n + t.length; }, 0), merged = [].concat.apply([], all).map(function (e, i) { return { e: e, i: i }; })
            .sort(function (a, b) { return ((a.e[3] || 0) - (b.e[3] || 0)) || a.i - b.i; }).map(function (x) { return x.e; });
          var keep = g.sessions[0], name = /^\d+$/.test(keep.name) ? B.puzzleName(g.scr) + ' / Normal' : keep.name, old = {};
          g.sessions.forEach(function (s) { old[s.v] = 1; });
          return new Promise(function (res) { B.replaceSession(null, name, g.scr, merged, res); }).then(function () {
            var made = catSessions(B).filter(function (s) { return s.name === name && s.scr === g.scr && !old[s.v]; })[0];
            if (!made) { done.skipped++; return; }
            return Promise.resolve(storage.get(parseInt(made.v, 10))).then(function (t) {
              if (!t || t.length !== total) { done.skipped++; return; }       /* does not add up: leave the old sessions alone (the extra one is harmless) */
              var c2 = Promise.resolve();
              g.sessions.forEach(function (s) { c2 = c2.then(function () { return new Promise(function (r2) { B.removeSession(s.v, r2); }); }); });
              return c2.then(function () { done.merged++; done.moved += total; done.newV[g.key] = made.v; });
            });
          });
        });
      });
    });
    return chain.then(function () { return done; });
  }

  function makeCode() {
    var a = new Uint8Array(20); crypto.getRandomValues(a);
    var ch = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789', out = '';
    for (var i = 0; i < a.length; i++) { out += ch[a[i] % ch.length]; if (i % 5 === 4 && i < a.length - 1) out += '-'; }
    return out;
  }
  window.ZTSync = {
    configured: configured, state: function () { return st; }, makeCode: makeCode, sync: sync, poll: poll,
    findDuplicates: findDuplicates, removeDuplicates: removeDuplicates,
    categories: { find: findCategoryDuplicates, merge: mergeCategories, plan: planCategoryMerge, sessions: catSessions },
    /* the ids stay: they are what recognises the same solves on the server when the same code is entered again */
    setCode: function (c) { c = String(c || '').trim().toUpperCase(); if (c.length < 16) return false; st.code = c; st.since = null; st.hashes = {}; persist(); return true; },
    signOut: function () { st = { map: {}, hashes: {} }; persist(); },
    setNick: function (n) { st.nick = n; persist(); }, setAuto: function (v) { st.auto = !!v; persist(); },
    _test: { collect: collect, plan: plan, assign: assign, keyOf: keyOf, hashOf: hashOf }
  };
})();
