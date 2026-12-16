/* ZTimer Battle: race another cuber head to head.
   One player creates a battle and shares the 5-character code (or a link), the other joins with it.
   The host's scramble goes to both players, each player solves with their own timer, and the two times are compared.
   Messages travel over Supabase Realtime "broadcast" (the same project the sync uses). Nothing is stored on the server,
   so no SQL has to be run. When no server is set up, two tabs of the same browser can still battle each other (for testing). */
(function () {
  'use strict';
  var CFG = window.ZT_SYNC_CONFIG || { url: '', key: '' };
  var ME = rid(), S = null, host = null, tickId = null, raf = null;
  var NEED_FPS = 0;

  function rid() { return Math.random().toString(36).slice(2, 10); }
  function code5() { var a = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789', c = ''; for (var i = 0; i < 5; i++) c += a.charAt(Math.floor(Math.random() * a.length)); return c; }
  function configured() { return !!(CFG.url && CFG.key && !window.ZT_BATTLE_LOCAL); }
  function ui() { return window.ZT_UI || {}; }
  function fmt(ms) { if (ms === Infinity || ms == null) return 'DNF'; var t = Math.floor(ms / 10) / 100; return t.toFixed(2); }
  function myName() { var n = ''; try { n = localStorage.ztBattleName || ''; } catch (e) {} return n || 'Cuber'; }
  function setName(n) { try { localStorage.ztBattleName = n; } catch (e) {} }

  /* ---------------------------------------------------------------- transport */
  /* Supabase Realtime speaks the Phoenix channel protocol (JSON text frames, version 1.0.0) */
  function SbTransport(code, onMsg, onStatus) {
    var self = this, ws = null, ref = 0, hb = null, closed = false, topic = 'realtime:ztbattle-' + code, joined = false, retry = 0;
    function url() { return CFG.url.replace(/^http/, 'ws').replace(/\/$/, '') + '/realtime/v1/websocket?apikey=' + encodeURIComponent(CFG.key) + '&vsn=1.0.0'; }
    function raw(o) { try { ws.send(JSON.stringify(o)); } catch (e) {} }
    function connect() {
      if (closed) return;
      try { ws = new WebSocket(url()); } catch (e) { onStatus('error'); return; }
      ws.onopen = function () {
        retry = 0;
        ref++; raw({ topic: topic, event: 'phx_join', payload: { config: { broadcast: { self: false, ack: false }, presence: { key: '' }, postgres_changes: [] }, access_token: CFG.key }, ref: String(ref), join_ref: String(ref) });
        clearInterval(hb); hb = setInterval(function () { ref++; raw({ topic: 'phoenix', event: 'heartbeat', payload: {}, ref: String(ref) }); }, 25000);
      };
      ws.onmessage = function (ev) {
        var m; try { m = JSON.parse(ev.data); } catch (e) { return; }
        if (m.topic !== topic) return;
        if (m.event === 'phx_reply' && m.payload && m.payload.status === 'ok' && !joined) { joined = true; onStatus('open'); }
        else if (m.event === 'phx_reply' && m.payload && m.payload.status === 'error' && !joined) { onStatus('error'); }
        else if (m.event === 'broadcast' && m.payload && m.payload.payload) onMsg(m.payload.payload);
        else if (m.event === 'phx_error' || m.event === 'phx_close') { joined = false; onStatus('lost'); }
      };
      ws.onclose = function () { clearInterval(hb); if (closed) return; joined = false; onStatus('lost'); retry++; setTimeout(connect, Math.min(8000, 800 * retry)); };
      ws.onerror = function () {};
    }
    self.send = function (obj) { if (!joined) return; ref++; raw({ topic: topic, event: 'broadcast', payload: { type: 'broadcast', event: 'm', payload: obj }, ref: String(ref) }); };
    self.close = function () { closed = true; clearInterval(hb); try { ws.close(); } catch (e) {} };
    connect();
  }
  /* same browser, two tabs: used when no server is configured, and for testing */
  function LocalTransport(code, onMsg, onStatus) {
    var ch = new BroadcastChannel('ztbattle-' + code);
    ch.onmessage = function (e) { onMsg(e.data); };
    setTimeout(function () { onStatus('open'); }, 50);
    this.send = function (o) { ch.postMessage(o); };
    this.close = function () { ch.close(); };
  }
  function makeTransport(code, onMsg, onStatus) { return configured() ? new SbTransport(code, onMsg, onStatus) : new LocalTransport(code, onMsg, onStatus); }

  /* ---------------------------------------------------------------- match state */
  function fresh(role, code, rounds) {
    return { role: role, code: code, rounds: rounds, opp: null, round: 0, scramble: '', puzzle: '', results: {}, phase: 'room', readyMe: false, readyOpp: false,
      st: 'idle', t0: 0, ms: 0, p2: false, dnf: false, lastSeen: Date.now(), status: 'connecting', note: '', joinTries: 0, over: false, countdownAt: 0 };
  }
  function need() { return Math.ceil(S.rounds / 2); }
  function eff(r) { if (!r) return null; return r.dnf ? Infinity : r.ms + (r.p2 ? 2000 : 0); }
  function winnerOf(n) {
    var r = S.results[n]; if (!r || !r.me || !r.opp) return null;
    var a = eff(r.me), b = eff(r.opp);
    if (a === Infinity && b === Infinity) return 'tie';
    if (a === b) return 'tie';
    return a < b ? 'me' : 'opp';
  }
  function score() { var w = { me: 0, opp: 0 }; Object.keys(S.results).forEach(function (n) { var x = winnerOf(+n); if (x === 'me' || x === 'opp') w[x]++; }); return w; }
  function matchOver() { var w = score(); return w.me >= need() || w.opp >= need() || (S.round >= S.rounds && !!winnerOf(S.round)); }

  function send(o) { o.from = ME; if (S && S.tp) S.tp.send(o); }
  function onMsg(m) {
    if (!S || !m || m.from === ME) return;
    S.lastSeen = Date.now();
    switch (m.t) {
      case 'join':
        if (S.role !== 'host') break;
        if (S.oppId && S.oppId !== m.from) { send({ t: 'full', to: m.from }); break; }
        S.oppId = m.from; S.opp = m.name || 'Cuber';
        send({ t: 'welcome', to: m.from, name: S.me, rounds: S.rounds, puzzle: S.puzzleName });
        if (S.round > 0) sendRound();
        draw(); break;
      case 'full': if (m.to === ME) { S.note = 'This battle already has two players.'; S.status = 'full'; draw(); } break;
      case 'welcome':
        if (S.role !== 'guest' || m.to !== ME) break;
        S.oppId = m.from; S.opp = m.name || 'Cuber'; S.rounds = m.rounds; S.puzzleName = m.puzzle; S.note = ''; draw(); break;
      case 'round':
        if (S.role !== 'guest' || (m.to && m.to !== ME)) break;
        if (m.n === S.round && S.scramble === m.scramble) break;
        newRound(m.n, m.scramble, m.puzzle); break;
      case 'ready': if (m.n === S.round) { S.readyOpp = true; maybeCountdown(); draw(); } break;
      case 'result':
        if (m.n === S.round || S.results[m.n]) { (S.results[m.n] = S.results[m.n] || {}).opp = { ms: m.ms, p2: m.p2, dnf: m.dnf }; draw(); }
        else if (S.role === 'guest') send({ t: 'resync' });
        break;
      case 'resync': if (S.role === 'host' && S.round > 0) sendRound(); break;
      case 'rematch': S.results = {}; S.round = 0; S.over = false; S.phase = 'room'; S.scramble = ''; draw(); break;
      case 'leave': S.opp = null; S.oppId = null; S.note = 'Your opponent left the battle.'; if (S.phase !== 'over') S.phase = 'room'; draw(); break;
      case 'ping': break;
    }
  }
  function sendRound() { send({ t: 'round', n: S.round, scramble: S.scramble, puzzle: S.puzzleName }); }
  function newRound(n, scramble, puzzle) {
    S.round = n; S.scramble = scramble; S.puzzleName = puzzle || S.puzzleName; S.phase = 'play'; S.readyMe = false; S.readyOpp = false; S.st = 'idle'; S.ms = 0; S.p2 = false; S.dnf = false; S.countdownAt = 0; S.note = ''; S.myDone = false;
    S.results[n] = S.results[n] || {}; draw();
  }
  function hostStartRound() {
    if (S.role !== 'host' || !S.opp) return;
    var n = S.round + 1; S.note = 'Getting a scramble…'; draw();
    ui().nextScramble(function (txt) { newRound(n, txt, S.puzzleName); sendRound(); });
  }
  function maybeCountdown() { if (S.readyMe && S.readyOpp && !S.countdownAt && S.st === 'idle') { S.countdownAt = Date.now(); S.phase = 'play'; } }

  /* ---------------------------------------------------------------- the timer */
  var holdT = null;
  function padDown() {
    if (!S || S.phase !== 'play') return;
    if (S.st === 'run') { stop(); return; }
    if (S.st === 'idle' && S.countdownAt && Date.now() - S.countdownAt >= 3000 && !S.myDone) {
      S.st = 'hold'; S.holdAt = Date.now(); draw(); holdT = setTimeout(function () { if (S && S.st === 'hold') { S.st = 'armed'; draw(); } }, 300);
    }
  }
  function padUp() {
    if (!S) return;
    if (S.st === 'armed') { S.st = 'run'; S.t0 = performance.now(); loop(); draw(); }
    else if (S.st === 'hold') { clearTimeout(holdT); S.st = 'idle'; draw(); }
  }
  function loop() { cancelAnimationFrame(raf); raf = requestAnimationFrame(function () { if (S && S.st === 'run') { var e = document.getElementById('zbt-time'); if (e) e.textContent = fmt(performance.now() - S.t0); loop(); } }); }
  function stop() {
    S.ms = Math.round(performance.now() - S.t0); S.st = 'done'; S.myDone = true; cancelAnimationFrame(raf);
    mine(); announce(); draw();
  }
  function mine() { var r = S.results[S.round] = S.results[S.round] || {}; r.me = { ms: S.ms, p2: S.p2, dnf: S.dnf }; }
  function announce() { send({ t: 'result', n: S.round, ms: S.ms, p2: S.p2, dnf: S.dnf }); }

  /* ---------------------------------------------------------------- screens */
  var $root = null;
  function el(tag, cls, txt) { var e = $('<' + tag + '></' + tag + '>'); if (cls) e.addClass(cls); if (txt != null) e.text(txt); return e; }
  function card(title) { var c = el('div', 'zocard zbt-card'); if (title) c.append(el('h3', null, title)); return c; }
  function btn(txt, cls, fn) { return el('button', 'zbt-btn ' + (cls || ''), txt).on('click', fn); }

  function render(body) {
    $root = body;
    if (!S) lobby(); else draw();
    if (!tickId) tickId = setInterval(tick, 1000);
  }
  function tick() {
    if (!S || !$root || !$root.is(':visible')) return;
    if (S.tp) { if (S.role === 'guest' && !S.opp) { S.joinTries++; if (S.joinTries % 2 === 0) send({ t: 'join', name: S.me }); } send({ t: 'ping' }); }
    if (S.phase === 'play' && S.countdownAt && S.st === 'idle') draw();
    if (S.opp && Date.now() - S.lastSeen > 20000 && !S.offline) { S.offline = true; draw(); } else if (S.offline && Date.now() - S.lastSeen <= 20000) { S.offline = false; draw(); }
  }

  function lobby() {
    $root.empty(); var pre = ''; try { pre = (new URLSearchParams(location.search).get('battle') || '').toUpperCase(); } catch (e) {}
    var w = el('div', 'zbt');
    var c1 = card('Battle another cuber'); w.append(c1);
    c1.append(el('p', 'zbt-sub', 'Both of you get the same scramble. Whoever solves it faster wins the round.'));
    var nm = el('input', 'zbt-in').attr({ type: 'text', maxlength: 16, placeholder: 'Your name', value: myName() === 'Cuber' ? '' : myName() }); c1.append(el('label', 'zbt-lab', 'Your name'), nm);
    var c2 = card('Start a battle'); w.append(c2);
    var rs = el('select', 'zbt-in'); [[1, 'Single race'], [3, 'Best of 3'], [5, 'Best of 5'], [7, 'Best of 7']].forEach(function (o) { $('<option></option>').val(o[0]).text(o[1]).appendTo(rs); }); rs.val('3');
    c2.append(el('label', 'zbt-lab', 'Format'), rs, el('p', 'zbt-sub', 'You are the host: the puzzle is the one on your timer page (' + (ui().puzzleName ? ui().puzzleName() : '3x3x3') + ').'),
      btn('Create battle', 'pri', function () { setName($.trim(nm.val()) || 'Cuber'); create(+rs.val()); }));
    var c3 = card('Join a battle'); w.append(c3);
    var cd = el('input', 'zbt-in zbt-code').attr({ type: 'text', maxlength: 5, placeholder: 'CODE', value: pre, autocapitalize: 'characters' });
    c3.append(el('label', 'zbt-lab', 'Battle code'), cd, btn('Join', 'pri', function () { var v = $.trim(cd.val()).toUpperCase(); if (v.length < 4) { ui().toast('Type the battle code first'); return; } setName($.trim(nm.val()) || 'Cuber'); join(v); }));
    if (!configured()) w.append(el('p', 'zbt-sub zbt-warn', 'No online server is set up, so a battle only works between two tabs of this browser.'));
    $root.append(w);
  }
  function connect(role, code, rounds) {
    S = fresh(role, code, rounds); S.me = myName(); S.puzzleName = ui().puzzleName ? ui().puzzleName() : 'Puzzle';
    S.tp = makeTransport(code, onMsg, function (st) {
      if (!S) return; S.status = st;
      if (st === 'open' && S.role === 'guest') send({ t: 'join', name: S.me });
      draw();
    });
  }
  function create(rounds) { connect('host', code5(), rounds); draw(); }
  function join(code) { connect('guest', code, 3); draw(); }
  function leave(silent) { if (S) { if (!silent) send({ t: 'leave' }); try { S.tp.close(); } catch (e) {} } S = null; cancelAnimationFrame(raf); clearTimeout(holdT); if ($root) lobby(); }

  function link() { return location.origin + location.pathname + '?battle=' + S.code; }
  function scoreBar() {
    var w = score(), b = el('div', 'zbt-score');
    b.append(el('div', 'zbt-p').append(el('b', null, S.me || myName()), el('span', null, String(w.me))), el('div', 'zbt-vs', S.round ? 'Round ' + Math.min(S.round, S.rounds) + ' / ' + S.rounds : 'First to ' + need()), el('div', 'zbt-p opp').append(el('b', null, S.opp || '…'), el('span', null, String(w.opp))));
    return b;
  }

  function draw() {
    if (!S || !$root) return;
    $root.empty(); var w = el('div', 'zbt'); $root.append(w);
    var top = card(); w.append(top);
    if (S.status === 'error') top.append(el('p', 'zbt-warn', 'Could not reach the battle server. Check your connection and try again.'));
    if (S.status === 'lost') top.append(el('p', 'zbt-warn', 'Connection lost, trying to reconnect…'));
    if (S.note) top.append(el('p', 'zbt-warn', S.note));
    if (S.offline) top.append(el('p', 'zbt-warn', 'Your opponent seems to be offline.'));
    top.append(scoreBar());

    if (S.phase === 'room') {
      var rc = card('Battle code'); w.append(rc);
      if (S.role === 'host') {
        rc.append(el('div', 'zbt-codebig', S.code), el('p', 'zbt-sub', 'Send this code, or the link, to your opponent.'),
          btn('Copy link', '', function () { try { navigator.clipboard.writeText(link()); ui().toast('Link copied'); } catch (e) { ui().toast(link()); } }),
          btn('Share', '', function () { if (navigator.share) navigator.share({ title: 'ZTimer battle', text: 'Battle me on ZTimer!', url: link() }).catch(function () {}); else { try { navigator.clipboard.writeText(link()); ui().toast('Link copied'); } catch (e) {} } }));
        rc.append(el('p', 'zbt-status', S.opp ? S.opp + ' joined.' : 'Waiting for your opponent…'));
        if (S.opp) rc.append(btn(S.round > 0 ? 'Rematch' : 'Start the battle', 'pri', function () { if (S.round > 0) { send({ t: 'rematch' }); S.results = {}; S.round = 0; } hostStartRound(); }));
      } else {
        rc.append(el('div', 'zbt-codebig', S.code), el('p', 'zbt-status', S.opp ? 'Joined ' + S.opp + '’s battle. Waiting for the host to start…' : (S.status === 'full' ? '' : (S.joinTries > 4 ? 'No battle found with this code yet. Still trying…' : 'Looking for the battle…'))));
      }
      w.append(btn('Leave battle', 'ghost', function () { leave(); }));
      return;
    }

    /* playing */
    var pc = card(S.puzzleName + ' · scramble'); w.append(pc);
    pc.append(el('div', 'zbt-scr', S.scramble));
    var r = S.results[S.round] || {}, both = r.me && r.opp, win = both ? winnerOf(S.round) : null;
    var pad = el('div', 'zbt-pad'); w.append(pad);
    var timeEl = el('div', 'zbt-time').attr('id', 'zbt-time'), msg = el('div', 'zbt-msg');
    pad.append(timeEl, msg);
    var cdLeft = S.countdownAt ? 3 - Math.floor((Date.now() - S.countdownAt) / 1000) : 0;
    if (!S.readyMe) { timeEl.text('Ready?'); msg.text('Read the scramble, then press Ready'); pad.addClass('idle'); }
    else if (!S.readyOpp) { timeEl.text('Ready'); msg.text('Waiting for ' + (S.opp || 'your opponent') + '…'); pad.addClass('idle'); }
    else if (S.st === 'idle' && cdLeft > 0) { timeEl.text(String(cdLeft)); msg.text('Get ready'); pad.addClass('cd'); }
    else if (S.st === 'idle') { timeEl.text('0.00'); msg.text('Hold the timer, release to start'); pad.addClass('go'); }
    else if (S.st === 'hold') { timeEl.text('0.00'); msg.text('Keep holding…'); pad.addClass('hold'); }
    else if (S.st === 'armed') { timeEl.text('0.00'); msg.text('Release!'); pad.addClass('armed'); }
    else if (S.st === 'run') { timeEl.text(fmt(performance.now() - S.t0)); msg.text('Tap to stop'); pad.addClass('run'); }
    else { var mt = S.results[S.round] && S.results[S.round].me; timeEl.text(mt ? (mt.dnf ? 'DNF' : fmt(eff(mt)) + (mt.p2 ? ' (+2)' : '')) : fmt(S.ms)); msg.text(both ? '' : 'Waiting for ' + (S.opp || 'your opponent') + '…'); pad.addClass('done'); }
    pad.on('pointerdown', function (e) { e.preventDefault(); padDown(); }).on('pointerup pointercancel pointerleave', function () { padUp(); });

    var act = el('div', 'zbt-act'); w.append(act);
    if (!S.readyMe) act.append(btn('Ready', 'pri', function () { S.readyMe = true; send({ t: 'ready', n: S.round }); maybeCountdown(); draw(); }));
    if (S.st === 'done') {
      act.append(btn(S.p2 ? '+2 on' : '+2', S.p2 ? 'on' : '', function () { S.p2 = !S.p2; mine(); announce(); draw(); }), btn(S.dnf ? 'DNF on' : 'DNF', S.dnf ? 'on' : '', function () { S.dnf = !S.dnf; mine(); announce(); draw(); }));
    }
    if (!S.readyMe || S.st === 'idle' && !S.myDone) {
      /* nothing else yet */
    }
    if (both) {
      var res = card(); w.append(res);
      var line = function (who, x) { return el('div', 'zbt-resline').append(el('span', null, who), el('b', null, x.dnf ? 'DNF' : fmt(eff(x)) + (x.p2 ? ' (+2)' : ''))); };
      res.append(line(S.me || myName(), r.me), line(S.opp || 'Opponent', r.opp));
      var over = matchOver(), sc = score();
      res.append(el('div', 'zbt-verdict ' + (win === 'me' ? 'win' : win === 'opp' ? 'lose' : 'tie'), win === 'me' ? 'You won this round!' : win === 'opp' ? (S.opp || 'Your opponent') + ' won this round.' : 'This round is a tie.'));
      if (over) {
        res.append(el('div', 'zbt-final ' + (sc.me > sc.opp ? 'win' : sc.me < sc.opp ? 'lose' : 'tie'), sc.me > sc.opp ? 'You won the battle ' + sc.me + '–' + sc.opp : sc.me < sc.opp ? (S.opp || 'Your opponent') + ' won the battle ' + sc.opp + '–' + sc.me : 'The battle ends in a tie'));
        if (S.role === 'host') res.append(btn('Rematch', 'pri', function () { send({ t: 'rematch' }); S.results = {}; S.round = 0; hostStartRound(); }));
        else res.append(el('p', 'zbt-sub', 'The host can start a rematch.'));
      } else if (S.role === 'host') res.append(btn('Next round', 'pri', function () { hostStartRound(); }));
      else res.append(el('p', 'zbt-sub', 'Waiting for the host to start the next round…'));
    }
    w.append(btn('Leave battle', 'ghost', function () { leave(); }));
  }

  /* space bar works like touching the timer */
  $(document).on('keydown', function (e) { if (S && S.phase === 'play' && $root && $root.is(':visible') && e.which === 32 && !/INPUT|TEXTAREA|SELECT/.test((e.target || {}).tagName || '')) { e.preventDefault(); e.stopPropagation(); if (!e.originalEvent.repeat) padDown(); } });
  $(document).on('keyup', function (e) { if (S && S.phase === 'play' && $root && $root.is(':visible') && e.which === 32) { e.preventDefault(); padUp(); } });

  window.ZT_BATTLE = { render: render, _state: function () { return S; }, _winnerOf: function (n) { return S && winnerOf(n); } };
})();
