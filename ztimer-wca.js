/* ZTimer Web: the WCA page, laid out like the app's.
   Top bar: Competitors | Competitions | Live, then two buttons: world records and rankings.
   Data comes from the WCA website API, WCA Live and the unofficial WCA static API (same as the app). */
(function () {
  'use strict';
  var WCA = 'https://www.worldcubeassociation.org/api/v0', LIVE = 'https://live.worldcubeassociation.org/api',
    RAW = 'https://raw.githubusercontent.com/robiningelbrecht/wca-rest-api/refs/heads/v1';
  var EVENTS = [['333', '3x3x3'], ['222', '2x2x2'], ['444', '4x4x4'], ['555', '5x5x5'], ['666', '6x6x6'], ['777', '7x7x7'], ['333bf', '3x3x3 Blindfolded'], ['333fm', '3x3x3 Fewest Moves'],
    ['333oh', '3x3x3 One-Handed'], ['clock', 'Clock'], ['minx', 'Megaminx'], ['pyram', 'Pyraminx'], ['skewb', 'Skewb'], ['sq1', 'Square-1'], ['444bf', '4x4x4 Blindfolded'], ['555bf', '5x5x5 Blindfolded'], ['333mbf', '3x3x3 Multi-Blind'], ['fto', 'Face-Turning Octahedron']];
  var EVN = {}; EVENTS.forEach(function (e) { EVN[e[0]] = e[1]; });
  var CONTINENTS = [['world', 'World'], ['africa', 'Africa'], ['asia', 'Asia'], ['europe', 'Europe'], ['north-america', 'North America'], ['oceania', 'Oceania'], ['south-america', 'South America']];
  var ROUNDS = { '1': 'First round', '2': 'Second round', '3': 'Semi final', '4': 'Final' };
  var $ = window.jQuery;

  function ls(k, d) { try { var v = localStorage.getItem(k); return v == null ? d : JSON.parse(v); } catch (e) { return d; } }
  function lsSet(k, v) { try { localStorage.setItem(k, JSON.stringify(v)); } catch (e) {} }
  /* flags as real pictures (the app's sprite sheet), so they also show on Windows, where flag emoji turn into letters */
  var FLAG_CODES = "ad,ae,af,ag,ai,al,am,ao,aq,ar,as,at,au,aw,ax,az,ba,bb,bd,be,bf,bg,bh,bi,bj,bl,bm,bn,bo,bq,br,bs,bt,bv,bw,by,bz,ca,cc,cd,cf,cg,ch,ci,ck,cl,cm,cn,co,cp,cr,cu,cv,cw,cx,cy,cz,de,dg,dj,dk,dm,do,dz,ec,ee,eg,eh,er,es,et,eu,fi,fj,fk,fm,fo,fr,ga,gb,gd,ge,gf,gg,gh,gi,gl,gm,gn,gp,gq,gr,gs,gt,gu,gw,gy,hk,hm,hn,hr,ht,hu,ic,id,ie,il,im,in,io,iq,ir,is,it,je,jm,jo,jp,ke,kg,kh,ki,km,kn,kp,kr,kw,ky,kz,la,lb,lc,li,lk,lr,ls,lt,lu,lv,ly,ma,mc,md,me,mf,mg,mh,mk,ml,mm,mn,mo,mp,mq,mr,ms,mt,mu,mv,mw,mx,my,mz,na,nc,ne,nf,ng,ni,nl,no,np,nr,nu,nz,om,pa,pc,pe,pf,pg,ph,pk,pl,pm,pn,pr,ps,pt,pw,py,qa,re,ro,rs,ru,rw,sa,sb,sc,sd,se,sg,sh,si,sj,sk,sl,sm,sn,so,sr,ss,st,sv,sx,sy,sz,tc,td,tf,tg,th,tj,tk,tl,tm,tn,to,tr,tt,tv,tw,tz,ua,ug,um,un,us,uy,uz,va,vc,ve,vg,vi,vn,vu,wf,ws,xk,xx,ye,yt,za,zm,zw".split(',');
  var FLAG_IDX = {}; FLAG_CODES.forEach(function (c, k) { FLAG_IDX[c.toUpperCase()] = k; });
  var FLAG_NAMES = null;
  function nrm(s) { return String(s || '').toLowerCase().replace(/&/g, 'and').normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/[^a-z ]/g, ' ').replace(/\s+/g, ' ').trim(); }
  function flagCode(v) {
    v = String(v || '').trim(); if (!v) return '';
    if (v.length === 2) return FLAG_IDX[v.toUpperCase()] != null ? v.toUpperCase() : '';
    if (!FLAG_NAMES) {
      FLAG_NAMES = {};
      try { var dn = new Intl.DisplayNames(['en'], { type: 'region' }); Object.keys(FLAG_IDX).forEach(function (c) { var n = dn.of(c); if (n) FLAG_NAMES[nrm(n)] = c; }); } catch (e) {}
      var al = ['korea', 'KR', 'south korea', 'KR', 'north korea', 'KP', 'czech republic', 'CZ', 'czechia', 'CZ', 'russia', 'RU', 'taiwan', 'TW', 'hong kong', 'HK', 'hong kong china', 'HK', 'macau', 'MO', 'macau china', 'MO', 'palestine', 'PS', 'vietnam', 'VN', 'iran', 'IR', 'laos', 'LA', 'moldova', 'MD', 'syria', 'SY', 'tanzania', 'TZ', 'turkey', 'TR', 'turkiye', 'TR', 'eswatini', 'SZ', 'swaziland', 'SZ', 'cape verde', 'CV', 'congo', 'CG', 'ivory coast', 'CI', 'brunei', 'BN', 'bolivia', 'BO', 'venezuela', 'VE', 'micronesia', 'FM', 'kosovo', 'XK', 'north macedonia', 'MK', 'macedonia', 'MK', 'myanmar', 'MM', 'united states', 'US', 'usa', 'US', 'united kingdom', 'GB', 'uk', 'GB', 'east timor', 'TL', 'timor leste', 'TL', 'gambia', 'GM', 'bahamas', 'BS', 'dr congo', 'CD'];
      for (var k = 0; k + 1 < al.length; k += 2) FLAG_NAMES[al[k]] = al[k + 1];
    }
    return FLAG_NAMES[nrm(v)] || '';
  }
  /* a flag picture for an ISO code or a country name; a globe when it is unknown */
  function flagEl(v, big) {
    var c = flagCode(v), k = c ? FLAG_IDX[c] : null, W = big ? 40 : 24, H = big ? 30 : 18;
    if (k == null) return $('<span class="zflag zflag-none"></span>').text('\uD83C\uDF10');
    return $('<span class="zflag" role="img"></span>').attr('aria-label', c).css({ width: W, height: H, backgroundSize: (16 * W) + 'px ' + (17 * H) + 'px', backgroundPosition: (-(k % 16) * W) + 'px ' + (-Math.floor(k / 16) * H) + 'px' });
  }
  function flag(iso) { return ''; }
  function esc(s) { return String(s == null ? '' : s); }
  function get(url) { return fetch(url).then(function (r) { if (!r.ok) throw new Error('HTTP ' + r.status); return r.json(); }); }
  function post(body) { return fetch(LIVE, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) }).then(function (r) { if (!r.ok) throw new Error('HTTP ' + r.status); return r.json(); }); }
  function offline(e) { return !navigator.onLine ? 'No internet connection.' : 'Could not load this from the WCA (' + (e && e.message || 'error') + ').'; }

  /* a time like the WCA writes it: centiseconds, -1 DNF, -2 DNS */
  function fmt(v, ev, avg) {
    v = +v; if (v === -1) return 'DNF'; if (v === -2) return 'DNS'; if (!v || v < 0) return '-';
    if (ev === '333fm') return avg ? (v / 100).toFixed(2) : String(v);
    if (ev === '333mbf') { var s = String(v); if (s.length < 9) return s; var dd = +s.slice(0, 2), t = +s.slice(2, 7), miss = +s.slice(7), solved = 99 - dd + miss; var sec = t === 99999 ? 0 : t, m = Math.floor(sec / 60);
      return solved + '/' + (solved + miss) + ' ' + m + ':' + ('0' + (sec % 60)).slice(-2); }
    var cs = v % 100, sec2 = Math.floor(v / 100), mm = Math.floor(sec2 / 60), hh = Math.floor(mm / 60);
    if (hh) return hh + ':' + ('0' + (mm % 60)).slice(-2) + ':' + ('0' + (sec2 % 60)).slice(-2) + '.' + ('0' + cs).slice(-2);
    if (mm) return mm + ':' + ('0' + (sec2 % 60)).slice(-2) + '.' + ('0' + cs).slice(-2);
    return sec2 + '.' + ('0' + cs).slice(-2);
  }
  function iso(d) { return d.getFullYear() + '-' + ('0' + (d.getMonth() + 1)).slice(-2) + '-' + ('0' + d.getDate()).slice(-2); }
  function dates(a, b) {
    if (!a) return ''; var A = new Date(a + 'T12:00:00'), B = new Date((b || a) + 'T12:00:00'), mo = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
    if (a === b || !b) return mo[A.getMonth()] + ' ' + A.getDate() + ', ' + A.getFullYear();
    if (A.getMonth() === B.getMonth() && A.getFullYear() === B.getFullYear()) return mo[A.getMonth()] + ' ' + A.getDate() + '\u2013' + B.getDate() + ', ' + A.getFullYear();
    return mo[A.getMonth()] + ' ' + A.getDate() + ' \u2013 ' + mo[B.getMonth()] + ' ' + B.getDate() + ', ' + B.getFullYear();
  }

  /* ---- skeletons: boxes shaped like the page, pulsing while data loads ---- */
  function sk(kind) {
    var w = $('<div class="zw-sk"></div>');
    function bar(wd, h) { return $('<i class="zw-skb"></i>').css({ width: wd, height: h }); }
    function card() { return $('<div class="zw-skc"></div>'); }
    if (kind === 'comps' || kind === 'list') for (var i = 0; i < 6; i++) w.append(card().css('animation-delay', i * 90 + 'ms').append($('<div class="zw-skr"></div>').append($('<i class="zw-skb zw-skdot"></i>'), $('<div style="flex:1"></div>').append(bar(150 - (i % 3) * 20, 15).css('margin-bottom', 8), bar(96, 11)), bar(40, 16))));
    else if (kind === 'profile') {
      w.append(card().append($('<div class="zw-skr"></div>').append($('<i class="zw-skb zw-skdot" style="width:60px;height:60px"></i>'), $('<div></div>').append(bar(170, 20).css('margin-bottom', 8), bar(110, 12)))));
      for (var j = 0; j < 7; j++) w.append(card().css('animation-delay', j * 80 + 'ms').append($('<div class="zw-skr"></div>').append(bar(26, 26), bar(110, 14), $('<div style="flex:1"></div>'), bar(54, 14), bar(54, 14))));
    } else if (kind === 'round') {
      w.append(card().append($('<div class="zw-skr"></div>').append(bar(30, 30), bar(30, 30), bar(30, 30), bar(30, 30), bar(30, 30), bar(30, 30))));
      for (var k = 0; k < 8; k++) w.append(card().css({ 'animation-delay': k * 70 + 'ms', padding: '10px 14px' }).append($('<div class="zw-skr"></div>').append(bar(22, 14), $('<div style="flex:1"></div>').append(bar(150 - (k % 3) * 20, 14)), bar(48, 14), bar(48, 14))));
    } else for (var q = 0; q < 6; q++) w.append(card().css('animation-delay', q * 90 + 'ms').append($('<div class="zw-skr"></div>').append(bar(22, 14), bar(140, 14), $('<div style="flex:1"></div>'), bar(56, 14))));
    return w;
  }
  function err(box, msg, retry) {
    box.empty().append($('<div class="zw-msg"></div>').append($('<p></p>').text(msg), retry ? $('<button class="zw-btn"></button>').text('Try again').on('click', retry) : ''));
  }


  /* ---- worked out from a person's results: Top %, progress graph ---- */
  function compYear(cid) { var m = /(\d{4})$/.exec(cid || ''); return m ? +m[1] : 0; }
  function monYear(d) { var A = new Date(d + 'T12:00:00'); return ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'][A.getMonth()] + ' ' + A.getFullYear(); }
  function regionName(iso) { try { return iso ? new Intl.DisplayNames(['en'], { type: 'region' }).of(String(iso).toUpperCase()) || iso : ''; } catch (e) { return iso || ''; } }
  function ordinal(n) { var v = n % 100, s = ['th', 'st', 'nd', 'rd']; return n.toLocaleString() + (s[(v - 20) % 10] || s[v] || s[0]); }
  function abbr(n) { return n >= 1000 ? (n >= 10000 ? Math.round(n / 1000) : (n / 1000).toFixed(1).replace(/\.0$/, '')) + 'k' : String(n); }
  /* every competition of a person, oldest first, with the personal bests (single and average) it set */
  function walkComps(R) {
    var by = {}, order = [];
    R.forEach(function (x) { if (!by[x.competition_id]) { by[x.competition_id] = []; order.push(x.competition_id); } by[x.competition_id].push(x); });
    if (order.length > 1 && compYear(order[0]) >= compYear(order[order.length - 1])) order.reverse(); /* the WCA lists the newest first */
    var bs = {}, ba = {}, out = [];
    order.forEach(function (cid) {
      var ev = {};
      by[cid].forEach(function (x) {
        var e = ev[x.event_id] || (ev[x.event_id] = { s: 0, a: 0 });
        if (x.best > 0 && (!e.s || x.best < e.s)) e.s = x.best;
        if (x.average > 0 && (!e.a || x.average < e.a)) e.a = x.average;
      });
      var pbs = 0, rows = [];
      Object.keys(ev).forEach(function (k) {
        var e = ev[k], ns = e.s > 0 && (!bs[k] || e.s < bs[k]), na = e.a > 0 && (!ba[k] || e.a < ba[k]);
        if (ns) { bs[k] = e.s; pbs++; } if (na) { ba[k] = e.a; pbs++; }
        rows.push({ ev: k, s: bs[k] || 0, a: ba[k] || 0, cs: e.s, ca: e.a, ns: ns, na: na, hs: e.s > 0, ha: e.a > 0 });
      });
      out.push({ id: cid, pbs: pbs, ev: rows });
    });
    return out;
  }
  function compDates(cid) {
    var m = ls('ztWcaDates', {}); if (m[cid]) return Promise.resolve(m[cid]);
    return get(WCA + '/competitions/' + encodeURIComponent(cid)).then(function (c) { var d = ls('ztWcaDates', {}); d[cid] = [c.start_date, c.end_date || c.start_date]; lsSet('ztWcaDates', d); return d[cid]; });
  }
  /* how many cubers are ranked in a region, for Top %. The unofficial WCA API keeps a list per region, event and kind. */
  var CONT_SLUG = { '_africa': 'africa', '_asia': 'asia', '_europe': 'europe', '_north america': 'north-america', '_oceania': 'oceania', '_south america': 'south-america' };
  var CONT_NAME = { 'africa': 'Africa', 'asia': 'Asia', 'europe': 'Europe', 'north-america': 'North America', 'oceania': 'Oceania', 'south-america': 'South America' };
  function continentOf(iso2) {
    var m = ls('ztWcaCont', null);
    function pick(mm) { return mm && mm[String(iso2).toUpperCase()] || ''; }
    if (m) return Promise.resolve(pick(m));
    return get(WCA + '/countries').then(function (a) {
      var mm = {}; (Array.isArray(a) ? a : (a.items || [])).forEach(function (c) { var k = String(c.continentId || c.continent_id || '').toLowerCase(); if (c.iso2 && CONT_SLUG[k]) mm[String(c.iso2).toUpperCase()] = CONT_SLUG[k]; });
      lsSet('ztWcaCont', mm); return pick(mm);
    });
  }
  function rankTotal(d) {
    if (!d) return 0; var p = d.pagination || {}, items = d.items || (Array.isArray(d) ? d : []);
    var n = +(p.total || p.totalItems || p.count || d.total || d.totalItems || d.count || 0);
    if (!n && !d.pagination && items.length && [25, 50, 100, 200, 250, 500, 1000].indexOf(items.length) < 0) n = items.length;
    return n || 0;
  }
  function totalRanked(region, type, ev) {
    var key = region + '|' + type + '|' + ev, c = ls('ztWcaTot', {}), now = Date.now();
    if (c[key] && now - c[key][1] < 6048e5) return Promise.resolve(c[key][0]);
    var names = /^[a-z-]{2,}$/.test(region) && region.length > 2 || region === 'world' ? [region] : [region.toUpperCase(), region.toLowerCase()], i = 0;
    function tryNext() {
      var base = RAW + '/rank/' + names[i] + '/' + type + '/' + ev;
      return get(base + '.json').catch(function () { return get(base + '-page-1.json'); }).catch(function (e) { if (++i < names.length) return tryNext(); throw e; });
    }
    return tryNext().then(function (d) { var n = rankTotal(d); if (n) { var cc = ls('ztWcaTot', {}); cc[key] = [n, now]; lsSet('ztWcaTot', cc); } return n; });
  }
  function drawTop(box, person, pr) {
    var evs = EVENTS.filter(function (e) { return pr[e[0]] && ((pr[e[0]].single && pr[e[0]].single.best) || (pr[e[0]].average && pr[e[0]].average.best)); });
    if (!evs.length) return;
    var st = { ev: pr['333'] ? '333' : evs[0][0], avg: false }, card = $('<div class="zw-card zw-top"></div>').appendTo(box), my = 0;
    card.append($('<span class="zw-kick"></span>').text('Where you stand'));
    var pe = $('<div class="zw-pills zw-evs"></div>').appendTo(card), pt = $('<div class="zw-pills"></div>').appendTo(card), tiles = $('<div class="zw-tiles"></div>').appendTo(card);
    var cont = null;
    function draw() {
      var tok = ++my; pe.empty(); pt.empty(); tiles.empty();
      evs.forEach(function (e) { $('<button class="zw-ev"></button>').append($('<span class="zpi zpi-ev-' + e[0] + ' zev"></span>')).toggleClass('on', e[0] === st.ev).attr('title', e[1]).on('click', function () { st.ev = e[0]; var o = pr[e[0]]; if (st.avg && !(o.average && o.average.best)) st.avg = false; if (!st.avg && !(o.single && o.single.best)) st.avg = true; draw(); }).appendTo(pe); });
      var o = pr[st.ev] || {};
      [['Single', false], ['Average', true]].forEach(function (t) { if (!(o[t[1] ? 'average' : 'single'] && o[t[1] ? 'average' : 'single'].best)) return; $('<button class="zw-pill"></button>').text(t[0]).toggleClass('on', t[1] === st.avg).on('click', function () { st.avg = t[1]; draw(); }).appendTo(pt); });
      var rec = o[st.avg ? 'average' : 'single'] || {}, type = st.avg ? 'average' : 'single';
      [['World', 'tw', rec.world_rank, 'world'], ['Continent', 'tc', rec.continent_rank, 'cont'], ['Country', 'tn', rec.country_rank, 'country']].forEach(function (r) {
        var t = $('<div class="zw-tile ' + r[1] + '"></div>').appendTo(tiles), nm = $('<small></small>').text(r[3] === 'country' ? (regionName(person.country_iso2) || 'Country').toUpperCase() : r[0].toUpperCase()), big = $('<b></b>').text(r[2] ? ordinal(r[2]) : '-'), sm = $('<span></span>');
        t.append(nm, big, sm);
        if (!r[2]) { sm.text('No ranking'); return; }
        sm.text('ranked');
        var region = r[3] === 'world' ? Promise.resolve('world') : r[3] === 'country' ? Promise.resolve(person.country_iso2 || '') : (cont ? Promise.resolve(cont) : continentOf(person.country_iso2).then(function (c) { cont = c; return c; }));
        region.then(function (reg) {
          if (r[3] === 'cont') nm.text((CONT_NAME[reg] || 'Continent').toUpperCase());
          if (!reg) throw new Error('no region');
          return totalRanked(reg, type, st.ev);
        }).then(function (n) {
          if (tok !== my || !n || n < r[2]) return;
          big.text('Top ' + Math.max(1, Math.ceil(r[2] / n * 100)) + '%'); sm.text(ordinal(r[2]) + ' of ' + abbr(n) + ' cubers');
        }).catch(function () {});
      });
    }
    draw();
  }

  /* competition names (and dates and countries) for the graph and the table, looked up 4 at a time and remembered */
  var META_Q = [], META_RUN = 0;
  function compMeta(cid, cb) {
    var m = ls('ztWcaMeta', {}); if (m[cid]) { cb(m[cid]); return; }
    META_Q.push([cid, cb]); metaPump();
  }
  function metaPump() {
    while (META_RUN < 4 && META_Q.length) {
      (function (j) {
        META_RUN++;
        get(WCA + '/competitions/' + encodeURIComponent(j[0])).then(function (w) { var m = ls('ztWcaMeta', {}); m[j[0]] = { n: w.name, s: w.start_date, e: w.end_date || w.start_date, i: w.country_iso2 || '' }; lsSet('ztWcaMeta', m); j[1](m[j[0]]); }).catch(function () { j[1](null); }).then(function () { META_RUN--; metaPump(); });
      })(META_Q.shift());
    }
  }
  /* a smooth line through the points that never swings past them (monotone cubic) */
  function smoothPath(xs, ys) {
    var m = xs.length; if (!m) return ''; var d = 'M' + xs[0].toFixed(1) + ' ' + ys[0].toFixed(1); if (m === 1) return d;
    if (m === 2) return d + 'L' + xs[1].toFixed(1) + ' ' + ys[1].toFixed(1);
    var dx = [], sl = [], t = [], i;
    for (i = 0; i < m - 1; i++) { dx[i] = xs[i + 1] - xs[i]; sl[i] = dx[i] ? (ys[i + 1] - ys[i]) / dx[i] : 0; }
    t[0] = sl[0]; t[m - 1] = sl[m - 2];
    for (i = 1; i < m - 1; i++) t[i] = sl[i - 1] * sl[i] <= 0 ? 0 : (sl[i - 1] + sl[i]) / 2;
    for (i = 0; i < m - 1; i++) {
      if (sl[i] === 0) { t[i] = 0; t[i + 1] = 0; } else { var a = t[i] / sl[i], b = t[i + 1] / sl[i], h = a * a + b * b; if (h > 9) { var tau = 3 / Math.sqrt(h); t[i] = tau * a * sl[i]; t[i + 1] = tau * b * sl[i]; } }
    }
    for (i = 0; i < m - 1; i++) { var k = dx[i] / 3; d += 'C' + (xs[i] + k).toFixed(1) + ' ' + (ys[i] + t[i] * k).toFixed(1) + ' ' + (xs[i + 1] - k).toFixed(1) + ' ' + (ys[i + 1] - t[i + 1] * k).toFixed(1) + ' ' + xs[i + 1].toFixed(1) + ' ' + ys[i + 1].toFixed(1); }
    return d;
  }
  function starPts(cx, cy, r) { var p = []; for (var i = 0; i < 10; i++) { var a = -Math.PI / 2 + i * Math.PI / 5, rr = i % 2 ? r * 0.45 : r; p.push((cx + rr * Math.cos(a)).toFixed(1) + ',' + (cy + rr * Math.sin(a)).toFixed(1)); } return p.join(' '); }

  /* progress per event: a smooth graph you can zoom and tap, or a table. Lower times are lower on the graph, so getting faster goes down. */
  /* a small rounded "PB" tag above the point, the same badge the timer shows */
  function pbMark(x, y, cls) { return '<g class="' + cls + '"><circle cx="' + x.toFixed(1) + '" cy="' + y.toFixed(1) + '" r="2.8" class="zw-pbdot"/><rect x="' + (x - 13).toFixed(1) + '" y="' + (y - 24).toFixed(1) + '" width="26" height="14" rx="4.5"/><text x="' + x.toFixed(1) + '" y="' + (y - 13.6).toFixed(1) + '" text-anchor="middle">PB</text></g>'; }
  function drawProgress(box, comps) {
    var have = {}; comps.forEach(function (c) { c.ev.forEach(function (r) { if (r.hs || r.ha) have[r.ev] = 1; }); });
    var evs = EVENTS.filter(function (e) { return have[e[0]] && e[0] !== '333mbf'; });
    if (!evs.length) return;
    var st = { ev: have['333'] ? '333' : evs[0][0], table: false, sel: -1, start: 0, span: 1 }, card = $('<div class="zw-card zw-prog"></div>').appendTo(box);
    card.append($('<span class="zw-kick"></span>').text('Progress'));
    var pe = $('<div class="zw-pills zw-evs"></div>').appendTo(card), pm = $('<div class="zw-pills"></div>').appendTo(card), area = $('<div></div>').appendTo(card);
    function pointsOf() { var out = []; comps.forEach(function (c) { c.ev.forEach(function (r) { if (r.ev === st.ev && (r.hs || r.ha)) out.push({ id: c.id, s: r.s, a: r.a, cs: r.cs, ca: r.ca, ns: r.ns, na: r.na }); }); }); return out; }
    function render() {
      pe.empty(); pm.empty(); area.empty();
      evs.forEach(function (e) { $('<button class="zw-ev"></button>').append($('<span class="zpi zpi-ev-' + e[0] + ' zev"></span>')).toggleClass('on', e[0] === st.ev).attr('title', e[1]).on('click', function () { st.ev = e[0]; st.sel = -1; st.start = 0; st.span = 0; render(); }).appendTo(pe); });
      ['Graph', 'Table'].forEach(function (n, i) { $('<button class="zw-pill"></button>').text(n).toggleClass('on', (i === 1) === st.table).on('click', function () { st.table = i === 1; render(); }).appendTo(pm); });
      var pts = pointsOf(), noAvg = st.ev === '333fm';
      if (st.table) return table(pts, noAvg);
      if (pts.length < 2) { area.append($('<p class="zw-note" style="color:var(--zt-ink)"></p>').text('Not enough data to show a graph for this event. It needs results from at least two competitions.')); return; }
      graph(pts, noAvg);
    }
    function nameCell(el, cid) { el.text(cid); compMeta(cid, function (m) { if (m && m.n) el.text(m.n); }); }
    function table(pts, noAvg) {
      if (!pts.length) { area.append($('<p class="zw-note" style="color:var(--zt-ink)"></p>').text('No results in this event yet.')); return; }
      var t = $('<div class="zw-ptab"></div>').appendTo(area);
      t.append($('<div class="zw-ptr zw-pth"></div>').append($('<span class="zw-grow"></span>').text('Competition'), $('<b></b>').text('Single'), noAvg ? '' : $('<b></b>').text('Average')));
      pts.slice().reverse().forEach(function (p) {
        var nm = $('<span class="zw-grow"></span>'); nameCell(nm, p.id);
        t.append($('<div class="zw-ptr"></div>').append(nm, $('<b></b>').text(p.cs ? fmt(p.cs, st.ev, false) : '-').append(p.ns ? $('<i class="zw-bdg b-pb"></i>').text('PB') : ''), noAvg ? '' : $('<b></b>').text(p.ca ? fmt(p.ca, st.ev, true) : '-').append(p.na ? $('<i class="zw-bdg b-pb"></i>').text('PB') : '')));
      });
      area.append($('<p class="zw-sm" style="color:var(--zt-ink)"></p>').text('PB = a new personal best at that competition'));
    }
    function graph(pts, noAvg) {
      var n = pts.length, full = n - 1, W = 640, H = 250, L = 56, Rr = 14, T = 14, B = 28, pw = W - L - Rr, ph = H - T - B;
      if (!st.span || st.span > full) { st.span = full; st.start = 0; }
      var leg = $('<div class="zw-leg"></div>').appendTo(area).append($('<span class="zw-l1"></span>').text('Single'), noAvg ? '' : $('<span class="zw-l2"></span>').text('Average'), $('<span class="zw-sm"><i class="zw-bdg b-pb">PB</i> new personal best</span>'));
      var chart = $('<div class="zw-chart"></div>').appendTo(area), svgBox = $('<div></div>').appendTo(chart), tip = $('<div class="zw-tip"></div>').appendTo(chart), hint = $('<p class="zw-sm" style="color:var(--zt-ink)"></p>').appendTo(area);
      function clamp() { st.span = Math.max(Math.min(3, full), Math.min(full, st.span)); st.start = Math.max(0, Math.min(full - st.span, st.start)); }
      function zoomed() { return st.span < full - 0.01; }
      function zoomAt(frac, f) { var at = st.start + frac * st.span; st.span *= f; clamp(); st.start = at - frac * st.span; clamp(); paint(); }
      function showTip() {
        if (st.sel < 0) { tip.hide(); hint.text('Tap a point to see that competition. Pinch or scroll to zoom, drag to move.'); return; }
        hint.text(''); var p = pts[st.sel]; tip.empty().show();
        var head = $('<b class="zw-tn"></b>').text(p.id).appendTo(tip), dt = $('<div class="zw-td"></div>').appendTo(tip);
        compMeta(p.id, function (m) { if (m && st.sel >= 0 && pts[st.sel] === p) { head.text(m.n); dt.text(m.s || ''); } });
        function row(l, v, pb) { var r = $('<div class="zw-tr"></div>').append($('<span></span>').text(l), $('<b></b>').text(v)); if (pb) r.append($('<i class="zw-bdg b-pb"></i>').text('PB')); tip.append(r); }
        row('Best single', p.cs ? fmt(p.cs, st.ev, false) : '-', p.ns);
        if (!noAvg) row('Best average', p.ca ? fmt(p.ca, st.ev, true) : '-', p.na);
        /* next to the chosen point, kept inside the chart */
        var fx = (L + (st.sel - st.start) / st.span * pw) / W; tip.css({ left: Math.max(2, Math.min(60, fx * 100 - 18)) + '%', top: '8px' });
      }
      function paint() {
        clamp();
        function X(i) { return L + (i - st.start) / st.span * pw; }
        var lo = Infinity, hi = 0; pts.forEach(function (p, i) { if (i < st.start - 1.01 || i > st.start + st.span + 1.01) return; if (p.s) { lo = Math.min(lo, p.s); hi = Math.max(hi, p.s); } if (!noAvg && p.a) { lo = Math.min(lo, p.a); hi = Math.max(hi, p.a); } });
        if (lo === Infinity) { lo = 0; hi = 1; } if (hi === lo) { hi += 1; lo -= 1; } var pd = (hi - lo) * 0.12; lo -= pd; hi += pd;
        function Y(v) { return T + (hi - v) / (hi - lo) * ph; }
        var g = '<svg viewBox="0 0 ' + W + ' ' + H + '" class="zw-svg" role="img" aria-label="Progress"><defs><clipPath id="zwcp"><rect x="' + (L - 6) + '" y="' + (T - 8) + '" width="' + (pw + 14) + '" height="' + (ph + 14) + '"/></clipPath></defs>';
        for (var k = 0; k <= 4; k++) { var v = lo + (hi - lo) * k / 4, y = Y(v); g += '<line x1="' + L + '" x2="' + (W - Rr) + '" y1="' + y.toFixed(1) + '" y2="' + y.toFixed(1) + '" class="zw-gl"/><text x="' + (L - 6) + '" y="' + (y + 4).toFixed(1) + '" text-anchor="end" class="zw-gt">' + fmt(Math.round(v), st.ev, false) + '</text>'; }
        var lastYear = 0, shownX = -99;
        pts.forEach(function (p, i) { var x = X(i); if (x < L - 1 || x > W - Rr + 1) return; var yr = compYear(p.id); if (yr && yr !== lastYear) { lastYear = yr; if (x - shownX > 44) { shownX = x; g += '<text x="' + x.toFixed(1) + '" y="' + (H - 8) + '" text-anchor="middle" class="zw-gt">' + yr + '</text>'; } } });
        g += '<g clip-path="url(#zwcp)">';
        function line(key, cls) { var xs = [], ys = []; pts.forEach(function (p, i) { if (p[key]) { xs.push(X(i)); ys.push(Y(p[key])); } }); return xs.length > 1 ? '<path d="' + smoothPath(xs, ys) + '" class="' + cls + '"/>' : ''; }
        if (!noAvg) g += line('a', 'zw-la'); g += line('s', 'zw-ls');
        pts.forEach(function (p, i) {
          var x = X(i); if (x < L - 12 || x > W - Rr + 12) return;
          if (p.s) g += p.ns ? pbMark(x, Y(p.s), 'zw-ps') : '<circle cx="' + x.toFixed(1) + '" cy="' + Y(p.s).toFixed(1) + '" r="2.6" class="zw-pd"/>';
          if (!noAvg && p.a) g += p.na ? pbMark(x, Y(p.a), 'zw-pa') : '<circle cx="' + x.toFixed(1) + '" cy="' + Y(p.a).toFixed(1) + '" r="2.2" class="zw-pad"/>';
        });
        if (st.sel >= 0) { var sp = pts[st.sel], sx = X(st.sel); g += '<line x1="' + sx.toFixed(1) + '" x2="' + sx.toFixed(1) + '" y1="' + T + '" y2="' + (T + ph) + '" class="zw-cross"/>'; if (sp.s) g += '<circle cx="' + sx.toFixed(1) + '" cy="' + Y(sp.s).toFixed(1) + '" r="5" class="zw-sel1"/>'; if (!noAvg && sp.a) g += '<circle cx="' + sx.toFixed(1) + '" cy="' + Y(sp.a).toFixed(1) + '" r="5" class="zw-sel2"/>'; }
        g += '</g>';
        svgBox.html(g + '</svg>'); chart.css('touch-action', zoomed() ? 'none' : 'pan-y');
        showTip();
      }
      /* touch and mouse: tap or click = choose a competition, drag = move (when zoomed), pinch or wheel = zoom */
      var el = chart[0], ptrs = {}, moved = 0, pinch = 0;
      function frac(cx) { var r = el.getBoundingClientRect(); return Math.max(0, Math.min(1, ((cx - r.left) / r.width * W - L) / pw)); }
      el.addEventListener('pointerdown', function (e) { ptrs[e.pointerId] = e.clientX; moved = 0; pinch = 0; try { el.setPointerCapture(e.pointerId); } catch (x) {} });
      el.addEventListener('pointermove', function (e) {
        if (!(e.pointerId in ptrs)) return;
        var ids = Object.keys(ptrs), prev = ptrs[e.pointerId]; ptrs[e.pointerId] = e.clientX;
        if (ids.length >= 2) {
          var xs = ids.map(function (i) { return ptrs[i]; }), d = Math.abs(xs[0] - xs[1]); moved = 99;
          if (pinch && d > 4) zoomAt(frac((xs[0] + xs[1]) / 2), pinch / d); pinch = d; return;
        }
        moved += Math.abs(e.clientX - prev);
        if (zoomed() && moved > 4) { var r = el.getBoundingClientRect(); st.start -= (e.clientX - prev) / r.width * W / pw * st.span; paint(); }
      });
      function up(e) {
        var was = e.pointerId in ptrs, n0 = Object.keys(ptrs).length; delete ptrs[e.pointerId]; pinch = 0;
        if (was && n0 === 1 && moved < 6 && e.type === 'pointerup') { var i = Math.round(st.start + frac(e.clientX) * st.span); st.sel = Math.max(0, Math.min(n - 1, i)); paint(); }
      }
      el.addEventListener('pointerup', up); el.addEventListener('pointercancel', up);
      el.addEventListener('wheel', function (e) { e.preventDefault(); zoomAt(frac(e.clientX), e.deltaY < 0 ? 0.8 : 1.25); }, { passive: false });
      el.addEventListener('dblclick', function () { if (zoomed()) { st.start = 0; st.span = full; paint(); } else zoomAt(0.5, 0.4); });
      paint();
    }
    render();
  }

  /* ---- person data, shared by the profile, the competition summary and the comparison ---- */
  var PCACHE = {};
  function loadPerson(id) {
    var c = PCACHE[id]; if (c && Date.now() - c.t < 6e5) return Promise.resolve(c);
    return Promise.all([get(WCA + '/persons/' + id), get(WCA + '/persons/' + id + '/results')]).then(function (r) { return (PCACHE[id] = { t: Date.now(), P: r[0], R: r[1] }); });
  }
  var ROUND_NAMES = { '0': 'Qualification round', h: 'Qualification round', '1': 'First round', d: 'First round', '2': 'Second round', e: 'Second round', '3': 'Semi final', g: 'Semi final', b: 'B final', c: 'Final', f: 'Final' };
  var ROUND_RANK = { h: 10, '0': 19, d: 20, '1': 29, b: 39, '2': 50, e: 59, g: 70, '3': 79, c: 90, f: 99 };
  function roundName(t) { return ROUND_NAMES[t] || t; }
  function roundRank(t) { return ROUND_RANK[t] != null ? ROUND_RANK[t] : 100; }
  function isFinal(t) { return t === 'f' || t === 'c'; }
  function recTag(v) { v = String(v == null ? '' : v).trim(); return !v || v === 'null' || v.length > 3 ? '' : v; }
  /* a result with its record colour and a small tag at the top right: WR red, NR green, CR amber, PR blue (like the app) */
  function rv(value, tag, isPr) {
    tag = recTag(tag); var k = tag ? (tag === 'WR' ? 'wr' : tag === 'NR' ? 'nr' : 'cr') : (isPr ? 'pr' : ''), t = tag || (isPr ? 'PR' : '');
    var c = $('<span class="zw-rv' + (k ? ' k-' + k : '') + '"></span>').append($('<b></b>').text(value));
    if (t) c.append($('<i class="zw-bdg"></i>').text(t));
    return c;
  }
  function plainName(id) { return String(id || '').replace(/(\d{4})$/, ' $1'); }
  function shortName(n) { n = String(n || '').replace(/\s*\(.*\)\s*$/, '').trim(); return n.split(' ')[0] || n; }
  /* all the solves of a round in order; on a five-solve average the best and the worst are in brackets, like the WCA */
  function solvesText(at, ev) {
    if (!at || !at.length) return '';
    var n = at.length, v = at.map(Number), bi = -1, wi = -1, i, allSet = v.every(function (x) { return x !== 0; });
    if (n === 5 && allSet && ev !== '333mbf') {
      for (i = 0; i < n; i++) if (v[i] > 0 && (bi < 0 || v[i] < v[bi])) bi = i;
      for (i = n - 1; i >= 0; i--) {
        if (i === bi) continue;
        if (wi < 0) { wi = i; continue; }
        var iBad = v[i] < 0, wBad = v[wi] < 0;
        if (iBad && !wBad) wi = i; else if (iBad === wBad && !iBad && v[i] > v[wi]) wi = i;
      }
    }
    return v.map(function (x, k) { if (!x) return ''; var t = fmt(x, ev, false); return k === bi || k === wi ? '(' + t + ')' : t; }).filter(Boolean).join('  ');
  }
  function diffTxt(a, b, ev, avg) {
    if (!a || !b || ev === '333mbf') return '';
    if (ev === '333fm' && !avg) return Math.abs(a - b) + (Math.abs(a - b) === 1 ? ' move' : ' moves');
    return (Math.abs(a - b) / 100).toFixed(2) + 's';
  }

  /* ---- Previous results: tabs like the new WCA site (Results, Competitions, Records), and the WCA-style table ---- */
  function drawHistory(box, R, onComp) {
    var evSet = {}, by = {}, order = []; R.forEach(function (x) { evSet[x.event_id] = 1; if (!by[x.competition_id]) { by[x.competition_id] = 1; order.push(x.competition_id); } });
    var evs = EVENTS.filter(function (e) { return evSet[e[0]]; });
    if (!evs.length) return;
    if (order.length > 1 && compYear(order[0]) < compYear(order[order.length - 1])) order.reverse();   /* newest first */
    var pos = {}; order.forEach(function (c, i) { pos[c] = i; });
    var st = { tab: 'results', ev: evSet['333'] ? '333' : evs[0][0], shown: 15, scope: 'world' }, wrap = $('<div></div>').appendTo(box);
    function line(cls, cells) { var r = $('<div class="zw-hl ' + cls + '"></div>'); cells.forEach(function (c) { r.append(c); }); return r; }
    function cell(cls, txt) { return $('<span class="zw-hc ' + cls + '"></span>').text(txt == null ? '' : txt); }
    function res(value, tag, isPr) { var c = $('<span class="zw-hc zw-hs"></span>'); if (!value) return c; return c.append(rv(value, tag, isPr)); }
    /* one table of results for one event, laid out like the WCA: competition, round, place, single, average, solves */
    function table(host, rows, ev, pr, limit) {
      var card = $('<div class="zw-card zw-htab"></div>').appendTo(host), t = $('<div class="zw-ht"></div>').appendTo($('<div class="zw-hscroll"></div>').appendTo(card)), last = '', lim = Math.min(limit, rows.length);
      t.append(line('zw-hh', [cell('zw-hcomp', 'Competition'), cell('zw-hround', 'Round'), cell('zw-hplace', 'Place'), cell('zw-hs', 'Single'), cell('zw-hs', 'Average'), cell('zw-hsolves', 'Solves')]));
      rows.slice(0, lim).forEach(function (x, i) {
        var cid = x.competition_id, f = pr[cid + '|' + x.round_type_id] || [false, false], cc = $('<span class="zw-hc zw-hcomp"></span>');
        if (cid !== last) { var a = $('<a class="zw-clink" role="button" tabindex="0"></a>').text(plainName(cid)).on('click keydown', function (e) { if (e.type === 'keydown' && e.which !== 13) return; onComp(cid); }).appendTo(cc); compMeta(cid, function (m) { if (m && m.n) a.text(m.n); }); }
        last = cid;
        t.append(line(i % 2 ? 'zw-ha' : '', [cc, cell('zw-hround', roundName(x.round_type_id)), cell('zw-hplace', x.pos > 0 ? x.pos : ''),
          res(x.best ? fmt(x.best, ev, false) : '', x.regional_single_record, f[0]), res(x.average ? fmt(x.average, ev, true) : '', x.regional_average_record, f[1]), cell('zw-hsolves', solvesText(x.attempts, ev))]));
      });
      return lim;
    }
    function sortRows(rows) { return rows.sort(function (a, b) { return (pos[a.competition_id] - pos[b.competition_id]) || (roundRank(b.round_type_id) - roundRank(a.round_type_id)); }); }
    function draw() {
      wrap.empty().append($('<h4 class="zw-h"></h4>').text('Results'));
      var tb = $('<div class="zw-wtabs"></div>').appendTo(wrap);
      [['results', 'Results'], ['comps', 'Competitions'], ['records', 'Records']].forEach(function (t) { $('<button class="zw-wtab"></button>').text(t[1]).toggleClass('on', st.tab === t[0]).on('click', function () { st.tab = t[0]; st.shown = 15; draw(); }).appendTo(tb); });
      if (st.tab === 'comps') {
        var lim = Math.min(st.shown, order.length);
        order.slice(0, lim).forEach(function (cid) {
          var nm = $('<b></b>').text(plainName(cid)), dt = $('<span class="zw-sm"></span>'), n = {}; R.forEach(function (x) { if (x.competition_id === cid) n[x.event_id] = 1; });
          compMeta(cid, function (m) { if (m) { if (m.n) nm.text(m.n); dt.text(dates(m.s, m.e)); } });
          wrap.append($('<div class="zw-card zw-row zw-uprow"></div>').append($('<div class="zw-grow"></div>').append(nm, dt, $('<span class="zw-sm"></span>').text(Object.keys(n).length + (Object.keys(n).length === 1 ? ' event' : ' events'))), $('<i class="zw-chev"></i>')).on('click', function () { onComp(cid); }));
        });
        if (lim < order.length) wrap.append($('<button class="zw-btn"></button>').text('Show more (' + (order.length - lim) + ' left)').on('click', function () { st.shown += 15; draw(); }));
        return;
      }
      if (st.tab === 'records') {
        var sc = $('<div class="zw-pills"></div>').appendTo(wrap);
        [['world', 'History of World Records'], ['cont', 'History of Continental Records'], ['nat', 'History of National Records']].forEach(function (o) { $('<button class="zw-pill"></button>').text(o[1]).toggleClass('on', st.scope === o[0]).on('click', function () { st.scope = o[0]; draw(); }).appendTo(sc); });
        function isRec(t) { t = recTag(t); return st.scope === 'world' ? t === 'WR' : st.scope === 'nat' ? t === 'NR' : (t && t !== 'WR' && t !== 'NR'); }
        var any = false;
        evs.forEach(function (e) {
          var rows = sortRows(R.filter(function (x) { return x.event_id === e[0] && (isRec(x.regional_single_record) || isRec(x.regional_average_record)); }));
          if (!rows.length) return; any = true;
          wrap.append($('<h4 class="zw-h zw-evh"></h4>').append($('<span class="zpi zpi-ev-' + e[0] + ' zev"></span>'), document.createTextNode(' ' + e[1])));
          table(wrap, rows, e[0], {}, 200);
        });
        if (!any) wrap.append($('<p class="zw-note"></p>').text('No records in this list yet.'));
        return;
      }
      var pe = $('<div class="zw-pills zw-evs"></div>').appendTo(wrap);
      evs.forEach(function (e) { $('<button class="zw-ev"></button>').append($('<span class="zpi zpi-ev-' + e[0] + ' zev"></span>')).toggleClass('on', e[0] === st.ev).attr('title', e[1]).on('click', function () { st.ev = e[0]; st.shown = 15; draw(); }).appendTo(pe); });
      var rows = R.filter(function (x) { return x.event_id === st.ev; });
      /* a result is a personal record when it beat everything this person did before it */
      var chron = rows.slice().sort(function (a, b) { return (pos[b.competition_id] - pos[a.competition_id]) || (roundRank(a.round_type_id) - roundRank(b.round_type_id)); }), bs = 0, ba = 0, pr = {};
      chron.forEach(function (x) {
        var f = [false, false]; if (x.best > 0 && (!bs || x.best < bs)) { f[0] = true; bs = x.best; } if (x.average > 0 && (!ba || x.average < ba)) { f[1] = true; ba = x.average; }
        pr[x.competition_id + '|' + x.round_type_id] = f;
      });
      sortRows(rows);
      wrap.append($('<h4 class="zw-h zw-evh"></h4>').append($('<span class="zpi zpi-ev-' + st.ev + ' zev"></span>'), document.createTextNode(' ' + (EVN[st.ev] || st.ev))));
      var lim2 = table(wrap, rows, st.ev, pr, st.shown);
      if (lim2 < rows.length) wrap.append($('<button class="zw-btn"></button>').text('Show more (' + (rows.length - lim2) + ' left)').on('click', function () { st.shown += 15; draw(); }));
      wrap.append($('<p class="zw-note"></p>').text('Tap a competition name to see how they did there. Results come from the WCA website.'));
    }
    draw();
  }

  /* ---- Kinch score: how close a person is to the world records, event by event (100 = a world record in every event) ---- */
  var WRC = null;
  function getWR() {
    if (WRC) return Promise.resolve(WRC);
    return get('ztimer-wr-history.json').then(function (d) {
      var b = {}; (d.order || []).forEach(function (id) { var e = d.events[id] || {}; b[id] = {}; ['single', 'average'].forEach(function (k) { var cur = (e[k] || []).filter(function (r) { return r.current; }); if (cur.length) b[id][k] = cur[cur.length - 1].v; }); }); return b;
    }).catch(function () { return {}; }).then(function (b) {
      return get(WCA + '/records').then(function (r) { var w = r.world_records || {}; Object.keys(w).forEach(function (k) { b[k] = b[k] || {}; if (w[k].single) b[k].single = w[k].single; if (w[k].average) b[k].average = w[k].average; }); return b; }).catch(function () { return b; });
    }).then(function (b) { WRC = b; return b; });
  }
  function mbfPts(v) { var dd = Math.floor(v / 1e7); return dd <= 0 ? 0 : 99 - dd; }
  /* one event: average against the world record average; blindfold events use whichever of single and average is closer; multi-blind uses points */
  function evScore(ev, pr, wr) {
    var w = wr[ev] || {}, p = pr[ev] || {}, s = p.single && p.single.best > 0 ? p.single.best : 0, a = p.average && p.average.best > 0 ? p.average.best : 0, rs = s && w.single ? w.single / s : 0, ra = a && w.average ? w.average / a : 0;
    if (ev === '333mbf') { var mine = s ? mbfPts(s) : 0, top = w.single ? mbfPts(w.single) : 0; return mine > 0 && top > 0 ? Math.min(100, mine / top * 100) : 0; }
    if (ev === '333bf' || ev === '444bf' || ev === '555bf') return Math.min(100, Math.max(rs, ra) * 100);
    return Math.min(100, ra * 100);
  }
  function kinchOf(pr, wr) {
    var ids = Object.keys(wr).filter(function (k) { return EVN[k] && (wr[k].single || wr[k].average); });
    var rows = ids.map(function (k) { return { ev: k, v: evScore(k, pr, wr) }; });
    rows.sort(function (a, b) { return EVENTS.map(function (e) { return e[0]; }).indexOf(a.ev) - EVENTS.map(function (e) { return e[0]; }).indexOf(b.ev); });
    var tot = rows.reduce(function (n, r) { return n + r.v; }, 0);
    return { rows: rows, total: rows.length ? tot / rows.length : 0 };
  }
  function drawKinch(box, person, pr) {
    var card = $('<div class="zw-card zw-kinch"></div>').appendTo(box);
    card.append($('<span class="zw-kick"></span>').text('Kinch score'));
    var body = $('<div></div>').appendTo(card).append($('<p class="zw-sm"></p>').text('Working it out\u2026'));
    getWR().then(function (wr) {
      var k = kinchOf(pr, wr), done = k.rows.filter(function (r) { return r.v > 0; }).length; body.empty();
      body.append($('<div class="zw-big"></div>').append($('<b></b>').text(k.total.toFixed(2))), $('<span class="zw-sm zw-blk"></span>').text('Average over ' + k.rows.length + ' events (' + done + ' with a result). 100 would be a world record in every event.'));
      var sortBy = false, list = $('<div class="zw-kl"></div>').appendTo(body), tg = $('<div class="zw-pills"></div>').insertBefore(list);
      function paint() {
        tg.empty(); list.empty();
        [['By event', false], ['Best first', true]].forEach(function (o) { $('<button class="zw-pill"></button>').text(o[0]).toggleClass('on', sortBy === o[1]).on('click', function () { sortBy = o[1]; paint(); }).appendTo(tg); });
        (sortBy ? k.rows.slice().sort(function (a, b) { return b.v - a.v; }) : k.rows).forEach(function (r) {
          list.append($('<div class="zw-kr"></div>').append($('<span class="zpi zpi-ev-' + r.ev + ' zev"></span>').attr('title', EVN[r.ev]), $('<span class="zw-kbar"></span>').append($('<i></i>').css('width', r.v.toFixed(1) + '%')), $('<b></b>').text(r.v ? r.v.toFixed(2) : '-')));
        });
      }
      paint();
    }).catch(function (e) { body.empty().append($('<p class="zw-sm"></p>').text('Could not load the world records (' + (e && e.message || 'error') + ').')); });
    return card;
  }
  /* ---- Sum of ranks: add up a person's ranks over all events (missing events count as last place + 1) ---- */
  function drawSumRanks(box, person, pr) {
    var st = { scope: 'world', type: 'single' }, card = $('<div class="zw-card zw-sor"></div>').appendTo(box), my = 0;
    card.append($('<span class="zw-kick"></span>').text('Sum of ranks'));
    var ps = $('<div class="zw-pills"></div>').appendTo(card), pt = $('<div class="zw-pills"></div>').appendTo(card), out = $('<div></div>').appendTo(card);
    var cont = null;
    function regionOf() {
      if (st.scope === 'world') return Promise.resolve('world');
      if (st.scope === 'country') return Promise.resolve(person.country_iso2 || '');
      return cont ? Promise.resolve(cont) : continentOf(person.country_iso2).then(function (c) { cont = c; return c; });
    }
    function draw() {
      var tok = ++my; ps.empty(); pt.empty(); out.empty();
      [['World', 'world'], ['Continent', 'cont'], ['Country', 'country']].forEach(function (o) { $('<button class="zw-pill"></button>').text(o[0]).toggleClass('on', st.scope === o[1]).on('click', function () { st.scope = o[1]; draw(); }).appendTo(ps); });
      [['Single', 'single'], ['Average', 'average']].forEach(function (o) { $('<button class="zw-pill"></button>').text(o[0]).toggleClass('on', st.type === o[1]).on('click', function () { st.type = o[1]; draw(); }).appendTo(pt); });
      var key = st.scope === 'world' ? 'world_rank' : st.scope === 'cont' ? 'continent_rank' : 'country_rank', evs = EVENTS.filter(function (e) { return st.type === 'single' || e[0] !== '333mbf'; }), have = [], miss = [], sum = 0;
      evs.forEach(function (e) { var r = pr[e[0]] && pr[e[0]][st.type]; if (r && r[key] > 0) { have.push(e[0]); sum += r[key]; } else miss.push(e[0]); });
      if (!have.length) { out.append($('<p class="zw-sm"></p>').text('No ' + st.type + ' ranks in this region yet.')); return; }
      var big = $('<div class="zw-big"></div>').append($('<b></b>').text(sum.toLocaleString())).appendTo(out), sm = $('<span class="zw-sm zw-blk"></span>').text(have.length + ' of ' + evs.length + ' events ranked' + (miss.length ? ' (' + miss.length + ' without a ' + st.type + ' result are not counted yet)' : '')).appendTo(out);
      if (!miss.length) return;
      regionOf().then(function (reg) {
        if (!reg) throw new Error('no region');
        return Promise.all(miss.map(function (ev) { return totalRanked(reg, st.type, ev).then(function (n) { return n ? n + 1 : 0; }, function () { return 0; }); }));
      }).then(function (fills) {
        if (tok !== my) return; var add = 0, ok = 0; fills.forEach(function (v) { if (v) { add += v; ok++; } });
        if (!ok) return;
        big.empty().append($('<b></b>').text((sum + add).toLocaleString()));
        sm.text(have.length + ' ranked events' + (ok === miss.length ? ' plus ' + ok + ' missing ones counted as last place + 1' : ' plus ' + ok + ' of ' + miss.length + ' missing ones counted as last place + 1'));
      }).catch(function () {});
    }
    draw();
    return card;
  }

  /* upcoming competitions a competitor is registered for. The WCA has no public list of that, so the next competitions in their country are checked one by one. */
  function drawUpcoming(box, wcaId, iso, openFn, R) {
    if (!wcaId || !iso || iso.length !== 2) return;
    var card = $('<div class="zw-card zw-up"></div>').appendTo(box), list = $('<div></div>').appendTo(card), found = [], countries = [iso.toUpperCase()], gen = 0;
    card.prepend($('<span class="zw-kick"></span>').text('Upcoming competitions'));
    var reg = ls('ztWcaReg', {});
    function note(t) { return $('<p class="zw-sm" style="color:var(--zt-ink)"></p>').text(t); }
    function show(done, i, total) {
      list.empty();
      found.forEach(function (c) {
        var fl = $('<span class="zw-fl"></span>').append(flagEl(c.country_iso2 || iso));
        /* a competition that has not started has no live results, so this opens its own page */
        list.append($('<div class="zw-uprow"></div>').append(fl, $('<div class="zw-grow"></div>').append($('<b></b>').text(c.name), $('<span class="zw-sm"></span>').text(dates(c.start_date, c.end_date))))
          .on('click', function () { openFn({ id: c.id, wcaId: c.id, name: c.name, startDate: c.start_date, endDate: c.end_date, iso: c.country_iso2 || iso }); }));
      });
      if (!found.length) list.append(note(done ? 'Not registered for any upcoming competition in ' + countries.map(regionName).join(', ') + ' (the next ' + total + ' were checked).' : 'Checking registrations\u2026 ' + i + ' of ' + total));
      else if (!done) list.append(note('Still checking\u2026 ' + i + ' of ' + total));
    }
    function run() {
      var my = ++gen, today = iso8(new Date()); found = []; list.empty().append(note('Checking registrations\u2026'));
      Promise.all(countries.map(function (cc, k) {
        return get(WCA + '/competitions?country_iso2=' + encodeURIComponent(cc) + '&start=' + today + '&sort=start_date').then(function (a) { return (Array.isArray(a) ? a : []).slice(0, k ? 15 : 30); }).catch(function () { return []; });
      })).then(function (lists) {
        var seen = {}, comps = []; lists.forEach(function (l) { l.forEach(function (c) { if (!seen[c.id]) { seen[c.id] = 1; comps.push(c); } }); });
        comps.sort(function (x, y) { return String(x.start_date).localeCompare(String(y.start_date)); });
        if (!comps.length) { show(true, 0, 0); return; }
        var next = 0, fin = 0;
        function launch() {
          if (my !== gen || !card.closest('body').length || next >= comps.length) return;
          var c = comps[next++], key = wcaId + '|' + c.id, hit = reg[key];
          function done(r) {
            if (my !== gen) return;
            reg[key] = r ? 1 : 0; if (r) { found.push(c); found.sort(function (x, y) { return String(x.start_date).localeCompare(String(y.start_date)); }); }
            fin++; show(fin >= comps.length, fin, comps.length); launch();
          }
          if (hit !== undefined && reg[key + '|t'] > Date.now() - 18e5) { done(hit); return; }
          get(WCA + '/competitions/' + encodeURIComponent(c.id) + '/wcif/public').then(function (w) {
            var r = (w.persons || []).some(function (p) { return String(p.wcaId).toUpperCase() === wcaId.toUpperCase() && p.registration && p.registration.status === 'accepted'; });
            reg[key + '|t'] = Date.now(); lsSet('ztWcaReg', reg); done(r);
          }).catch(function () { done(false); });
        }
        for (var k = 0; k < 3; k++) launch();
      });
    }
    /* any other country can be added; the countries this person competed in lately are checked too */
    var sel = $('<select class="zw-btn zw-sel"></select>').append($('<option value=""></option>').text('Check another country\u2026')).appendTo(card);
    get(WCA + '/countries').then(function (a) {
      (Array.isArray(a) ? a : []).slice().sort(function (x, y) { return String(x.name).localeCompare(String(y.name)); }).forEach(function (c) { if (c.iso2) sel.append($('<option></option>').val(c.iso2).text(c.name)); });
    }).catch(function () { sel.hide(); });
    sel.on('change', function () { var v = sel.val(); sel.val(''); if (v && countries.indexOf(v) < 0) { countries.push(v); run(); } });
    var recent = [], started = false;
    (R || []).forEach(function (x) { if (recent.length < 6 && recent.indexOf(x.competition_id) < 0) recent.push(x.competition_id); });
    function go() { if (started) return; started = true; run(); }
    if (!recent.length) { go(); return; }
    var pending = recent.length;
    list.append(note('Checking registrations\u2026'));
    recent.forEach(function (cid) { compMeta(cid, function (m) { if (m && m.i && countries.indexOf(m.i) < 0 && countries.length < 5) countries.push(m.i); if (--pending <= 0) go(); }); });
    setTimeout(go, 2500);
  }
  function iso8(d) { return d.getFullYear() + '-' + ('0' + (d.getMonth() + 1)).slice(-2) + '-' + ('0' + d.getDate()).slice(-2); }

  window.zWcaApp = function (body, ctx) {
    var zs = ctx.zs, icon = ctx.icon, view = 'results', sub = null;
    var root = $('<div class="zw"></div>').appendTo(body);
    var bar = $('<div class="zw-bar"></div>').appendTo(root), main = $('<div class="zw-main"></div>').appendTo(root);
    var timer = null;
    function stopTimer() { clearInterval(timer); timer = null; }

    /* top bar: Competitors | Competitions | Live, then records and rankings */
    var tabs = $('<div class="zw-tabs"></div>').appendTo(bar);
    var tR = $('<button class="zw-tab"></button>').text('Competitors').appendTo(tabs), tC = $('<button class="zw-tab"></button>').text('Competitions').appendTo(tabs), tL = $('<button class="zw-tab"></button>').text('Live').appendTo(tabs);
    var bRec = $('<button class="zw-ib" title="World records" aria-label="World records"></button>').append(icon('records')).appendTo(bar);
    var bRank = $('<button class="zw-ib" title="Rankings" aria-label="Rankings"></button>').append(icon('rankings')).appendTo(bar);
    function setView(v, s) {
      stopTimer(); view = v; sub = s || null;
      tR.toggleClass('on', v === 'results'); tC.toggleClass('on', v === 'comps'); tL.toggleClass('on', v === 'live'); bRec.toggleClass('on', v === 'records'); bRank.toggleClass('on', v === 'rankings');
      main.empty();
      ({ results: results, comps: compsView, live: live, records: records, rankings: rankings })[v]();
    }
    tR.on('click', function () { setView('results'); }); tC.on('click', function () { setView('comps'); }); tL.on('click', function () { setView('live'); });
    bRec.on('click', function () { setView('records'); }); bRank.on('click', function () { setView('rankings'); });
    function back(label, fn) { return $('<button class="zw-back"></button>').attr({ title: label, 'aria-label': label }).append(icon('back')).on('click', fn); }

    /* ---------------- Competitors: find a competitor, open their profile ---------------- */
    var lastQ = '';
    function saved() { return ls('ztWcaSaved', []); }
    function results() {
      var box = $('<div></div>').appendTo(main), inp = $('<input class="zw-search" type="search" placeholder="WCA ID or name" autocomplete="off" autocapitalize="off">').val(lastQ).appendTo(box),
        list = $('<div class="zw-list"></div>').appendTo(box), t = null, tok = 0;
      function showSaved() {
        list.empty(); var s = saved();
        if (!s.length) { list.append($('<p class="zw-note"></p>').text('Search for a competitor by name or WCA ID. People you open are saved here.')); return; }
        list.append($('<h4 class="zw-h"></h4>').text('Saved'));
        s.forEach(function (p) { list.append(personRow(p.id, p.name, p.iso, '')); });
      }
      function personRow(id, name, isoc, extra) {
        return $('<div class="zw-card zw-row"></div>').append($('<span class="zw-fl"></span>').append(flagEl(isoc)),
          $('<div class="zw-grow"></div>').append($('<b></b>').text(name), $('<span class="zw-sm"></span>').text(id + (extra ? '  \u00B7  ' + extra : ''))), $('<i class="zw-chev"></i>'))
          .on('click', function () { profile(id); });
      }
      function search(q) {
        var my = ++tok; list.empty().append(sk('list'));
        get(WCA + '/search/users?persons_table=true&q=' + encodeURIComponent(q)).then(function (d) {
          if (my !== tok) return; list.empty(); var res = (d.result || []).slice(0, 25);
          if (!res.length) { list.append($('<p class="zw-note"></p>').text('No competitors found.')); return; }
          res.forEach(function (p) { list.append(personRow(p.wca_id, p.name, p.country_iso2, p.country_iso2)); });
        }).catch(function (e) { if (my === tok) err(list, offline(e), function () { search(q); }); });
      }
      inp.on('input', function () {
        lastQ = inp.val().trim(); clearTimeout(t);
        if (lastQ.length < 2) { tok++; showSaved(); return; }
        t = setTimeout(function () { if (/^\d{4}[A-Za-z]{4}\d{2}$/.test(lastQ)) profile(lastQ.toUpperCase()); else search(lastQ); }, 350);
      });
      if (lastQ.length >= 2) inp.trigger('input'); else showSaved();
    }
    /* every part of the competitor page can be moved and switched off (kept on this device) */
    var SECS = [['card', 'Competitor card'], ['medals', 'Medal collection'], ['recs', 'Record collection'], ['top', 'Where you stand'], ['upcoming', 'Upcoming competitions'], ['history', 'Previous results'], ['pr', 'Personal records'], ['progress', 'Progress graph'], ['kinch', 'Kinch score'], ['sor', 'Sum of ranks']];
    var custOpen = false;
    function layoutPref() {
      var p = ls('ztWcaLayout', {}) || {}, ids = SECS.map(function (x) { return x[0]; }), order = (p.order || []).filter(function (i) { return ids.indexOf(i) >= 0; });
      ids.forEach(function (i) { if (order.indexOf(i) < 0) order.push(i); });
      return { order: order, hide: p.hide || {} };
    }
    function drawCustomize(host, id) {
      var card = $('<div class="zw-card zw-cust"></div>').appendTo(host);
      card.append($('<span class="zw-kick"></span>').text('Customize this page'), $('<p class="zw-sm" style="color:var(--zt-ink)"></p>').text('Choose what shows and in which order. This is kept on this device.'));
      var lay = layoutPref();
      function save() { lsSet('ztWcaLayout', lay); profile(id); }
      lay.order.forEach(function (sid, i) {
        var name = SECS.filter(function (x) { return x[0] === sid; })[0][1];
        var row = $('<div class="zw-cu"></div>').appendTo(card), cb = $('<input type="checkbox">').prop('checked', !lay.hide[sid]).on('change', function () { if (this.checked) delete lay.hide[sid]; else lay.hide[sid] = 1; save(); });
        row.append($('<label class="zw-grow"></label>').append(cb, document.createTextNode(' ' + name)));
        $('<button class="zw-mv" title="Move up"></button>').text('\u25B2').prop('disabled', i === 0).on('click', function () { lay.order.splice(i - 1, 0, lay.order.splice(i, 1)[0]); save(); }).appendTo(row);
        $('<button class="zw-mv" title="Move down"></button>').text('\u25BC').prop('disabled', i === lay.order.length - 1).on('click', function () { lay.order.splice(i + 1, 0, lay.order.splice(i, 1)[0]); save(); }).appendTo(row);
      });
      $('<button class="zw-btn"></button>').text('Reset to the default order').on('click', function () { lsSet('ztWcaLayout', {}); profile(id); }).appendTo(card);
    }
    /* the table of personal records, laid out like the WCA website: NR CR WR | Single Average | WR CR NR */
    function drawPR(host, pr) {
      var ids = EVENTS.map(function (e) { return e[0]; }).filter(function (k) { return pr[k]; });
      if (!ids.length) return;
      var W = [176, 64, 64, 64, 84, 84, 64, 64, 64], heads = ['Event', 'NR', 'CR', 'WR', 'Single', 'Average', 'WR', 'CR', 'NR'];
      host.append($('<h4 class="zw-h"></h4>').text('Personal records'));
      var card = $('<div class="zw-card zw-htab"></div>').appendTo(host), t = $('<div class="zw-ht zw-pr2"></div>').appendTo($('<div class="zw-hscroll"></div>').appendTo(card));
      function cell(txt, i, cls) { return $('<span class="zw-pc ' + (i === 0 ? 'l ' : '') + (cls || '') + '"></span>').css('width', W[i] + 'px').text(txt); }
      var hr = $('<div class="zw-hl zw-hh"></div>').appendTo(t); heads.forEach(function (h, i) { hr.append(cell(h, i, 'b')); });
      ids.forEach(function (ev, n) {
        var x = pr[ev], s1 = x.single, a1 = x.average, row = $('<div class="zw-hl' + (n % 2 ? ' zw-ha' : '') + '"></div>').appendTo(t);
        function rk(o, key) { return o && o.best > 0 && o[key] > 0 ? o[key] : ''; }
        function rc(o, key, i) { var v = rk(o, key); return cell(v, i, 'rk' + (v === 1 ? ' one' : v > 1 && v <= 10 ? ' top' : '')); }
        row.append($('<span class="zw-pc l"></span>').css('width', W[0] + 'px').append($('<span class="zpi zpi-ev-' + ev + ' zev"></span>'), document.createTextNode(' ' + (EVN[ev] || ev))),
          rc(s1, 'country_rank', 1), rc(s1, 'continent_rank', 2), rc(s1, 'world_rank', 3),
          cell(s1 && s1.best > 0 ? fmt(s1.best, ev, false) : '', 4, 'b'), cell(a1 && a1.best > 0 ? fmt(a1.best, ev, true) : '', 5, 'b'),
          rc(a1, 'world_rank', 6), rc(a1, 'continent_rank', 7), rc(a1, 'country_rank', 8));
      });
    }
    function profile(id) {
      stopTimer(); main.empty().append(back('Competitors', function () { setView('results'); }));
      var box = $('<div></div>').appendTo(main).append(sk('profile'));
      loadPerson(id).then(function (d) {
        var P = d.P, R = d.R, person = P.person || {}, s = saved().filter(function (x) { return x.id !== id; });
        s.unshift({ id: id, name: person.name, iso: person.country_iso2 }); lsSet('ztWcaSaved', s.slice(0, 20));
        box.empty();
        var med = P.medals || {}, rec = P.records || {}, comps = walkComps(R), pr = P.personal_records || {};
        box.append($('<div class="zw-actions"></div>').append($('<button class="zw-btn"></button>').text('Compare with a friend').on('click', function () { compare(id); }),
          $('<button class="zw-btn"></button>').text(custOpen ? 'Done' : 'Customize').on('click', function () { custOpen = !custOpen; profile(id); })));
        if (custOpen) drawCustomize(box, id);
        var lay = layoutPref(), build = {
          card: function (h) {
            var av = person.avatar && (person.avatar.thumb_url || person.avatar.url), solved = 0;
            R.forEach(function (x) { (x.attempts || []).forEach(function (a) { if (a > 0) solved++; }); });
            var yrs = R.map(function (x) { return compYear(x.competition_id); }).filter(Boolean), career = yrs.length ? Math.max.apply(null, yrs) - Math.min.apply(null, yrs) + 1 : 0;
            var gender = { m: 'Male', f: 'Female', o: 'Other' }[String(person.gender || '').toLowerCase()] || '';
            function kv(k, v) { return v === '' || v == null ? '' : $('<div class="zw-kv"></div>').append($('<b></b>').text(k), $('<span></span>').text(v)); }
            var card = $('<div class="zw-card zw-prof2"></div>').appendTo(h);
            card.append($('<div class="zw-ph"></div>').append(av ? $('<img class="zw-av" alt="">').attr('src', av) : $('<span class="zw-flb"></span>').append(flagEl(person.country_iso2, true)),
              $('<h3></h3>').append(av ? $('<span class="zw-flin"></span>').append(flagEl(person.country_iso2)) : '', document.createTextNode(' ' + (person.name || id)))));
            card.append($('<div class="zw-kvs"></div>').append(kv('WCA ID', id), kv('Region', regionName(person.country_iso2)), kv('Gender', gender), kv('Competitions', P.competition_count || 0), kv('Completed solves', solved.toLocaleString())));
            var tot = (rec.total != null ? rec.total : (rec.world || 0) + (rec.continental || 0) + (rec.national || 0)), medals = (med.total != null ? med.total : (med.gold || 0) + (med.silver || 0) + (med.bronze || 0));
            card.append($('<span class="zw-kick"></span>').text('Achievements'), $('<div class="zw-ach"></div>').append(
              $('<div></div>').append($('<small></small>').text('Records'), $('<b></b>').text(tot)), $('<div></div>').append($('<small></small>').text('Career'), $('<b></b>').text(career + (career === 1 ? ' year' : ' years'))), $('<div></div>').append($('<small></small>').text('Medals'), $('<b></b>').text(medals))));
          },
          medals: function (h) {
            var g = med.gold || 0, s2 = med.silver || 0, b2 = med.bronze || 0; if (!(g + s2 + b2)) return;
            h.append($('<div class="zw-coll zw-medals"></div>').append($('<span class="zw-kick"></span>').text('Medal collection'), $('<div class="zw-nums"></div>').append(
              $('<div></div>').append($('<b></b>').text(g), $('<small></small>').text('Gold')), $('<div></div>').append($('<b></b>').text(s2), $('<small></small>').text('Silver')), $('<div></div>').append($('<b></b>').text(b2), $('<small></small>').text('Bronze')))));
          },
          recs: function (h) {
            var w = rec.world || 0, c = rec.continental || 0, n = rec.national || 0; if (!(w + c + n)) return;
            h.append($('<div class="zw-coll zw-recs"></div>').append($('<span class="zw-kick"></span>').text('Record collection'), $('<div class="zw-nums"></div>').append(
              $('<div></div>').append($('<b></b>').text(w), $('<small></small>').text('World')), $('<div></div>').append($('<b></b>').text(c), $('<small></small>').text('Continental')), $('<div></div>').append($('<b></b>').text(n), $('<small></small>').text('National')))));
          },
          top: function (h) { drawTop(h, person, pr); },
          upcoming: function (h) { drawUpcoming(h, id, person.country_iso2, function (c) { sub = c; setView('comps', c); }, R); },
          history: function (h) { drawHistory(h, R, function (cid) { summary(id, cid); }); },
          pr: function (h) { drawPR(h, pr); },
          progress: function (h) { drawProgress(h, comps); },
          kinch: function (h) { drawKinch(h, person, pr); },
          sor: function (h) { drawSumRanks(h, person, pr); }
        };
        lay.order.forEach(function (sid) { if (!lay.hide[sid]) build[sid]($('<div></div>').appendTo(box)); });
      }).catch(function (e) { box.empty(); err(box, offline(e), function () { profile(id); }); });
    }
    function rankTxt(o) { return 'WR ' + (o.world_rank || '-') + (o.continent_rank ? '  CR ' + o.continent_rank : '') + (o.country_rank ? '  NR ' + o.country_rank : ''); }

    /* ---------------- Competition summary: how one person did at one competition ---------------- */
    function summary(id, cid) {
      stopTimer(); main.empty().append(back('Profile', function () { profile(id); }));
      var box = $('<div></div>').appendTo(main).append(sk('profile'));
      loadPerson(id).then(function (d) {
        var person = d.P.person || {}, R = d.R.filter(function (x) { return x.competition_id === cid; });
        box.empty();
        if (!R.length) { box.append($('<p class="zw-note"></p>').text('No results found for this competition.')); return; }
        var comps = walkComps(d.R), idx = -1; comps.forEach(function (c, i) { if (c.id === cid) idx = i; });
        var cur = idx >= 0 ? comps[idx] : { pbs: 0, ev: [] }, prevS = {}, prevA = {};
        for (var i = 0; i < idx; i++) comps[i].ev.forEach(function (r) { if (r.cs > 0 && (!prevS[r.ev] || r.cs < prevS[r.ev])) prevS[r.ev] = r.cs; if (r.ca > 0 && (!prevA[r.ev] || r.ca < prevA[r.ev])) prevA[r.ev] = r.ca; });
        /* header */
        var hs = $('<span class="zw-sm"></span>'), hn = $('<b></b>').text(plainName(cid)), hf = $('<span class="zw-fl"></span>'), meta = null;
        box.append($('<div class="zw-card zw-row zw-comphd"></div>').append(hf, $('<div class="zw-grow"></div>').append(hn, hs, $('<span class="zw-sm"></span>').text(person.name + '  \u00B7  ' + (person.wca_id || id)))));
        compMeta(cid, function (m) { meta = m; if (!m) return; hn.text(m.n); hs.text(dates(m.s, m.e) + (countryName(m.i) ? '  \u00B7  ' + countryName(m.i) : '')); hf.empty().append(flagEl(m.i)); });
        box.append($('<div class="zw-actions"></div>').append($('<button class="zw-btn"></button>').text('Open competition').on('click', function () {
          var c = plain({ id: cid, wcaId: cid, name: meta ? meta.n : plainName(cid), startDate: meta ? meta.s : '', endDate: meta ? meta.e : '', iso: meta ? meta.i : '' }); sub = c; setView('comps', c);
        })));
        /* totals */
        var evSeen = {}, gold = 0, silver = 0, bronze = 0, recs = 0, nsolves = 0, nrounds = R.length;
        R.forEach(function (x) {
          evSeen[x.event_id] = 1; if (recTag(x.regional_single_record)) recs++; if (recTag(x.regional_average_record)) recs++;
          (x.attempts || []).forEach(function (a) { if (a) nsolves++; });
          if (isFinal(x.round_type_id) && x.best > 0) { if (x.pos === 1) gold++; else if (x.pos === 2) silver++; else if (x.pos === 3) bronze++; }
        });
        var tiles = [[Object.keys(evSeen).length, 'Events'], [nrounds, 'Rounds'], [nsolves, 'Solves'], [cur.pbs, 'New PBs'], [gold + silver + bronze, 'Podiums'], [recs, 'Records']];
        var tg = $('<div class="zw-card zw-sumt"></div>').appendTo(box).append($('<span class="zw-kick"></span>').text('Summary'));
        var gr = $('<div class="zw-stats"></div>').appendTo(tg);
        tiles.forEach(function (t) { gr.append($('<div class="zw-stat"></div>').append($('<b></b>').text(t[0]), $('<span></span>').text(t[1]))); });
        if (gold + silver + bronze) tg.append($('<span class="zw-sm zw-blk"></span>').text(gold + ' gold, ' + silver + ' silver, ' + bronze + ' bronze'));
        /* one card per event */
        EVENTS.forEach(function (e) {
          var rows = R.filter(function (x) { return x.event_id === e[0]; }).sort(function (a, b) { return roundRank(a.round_type_id) - roundRank(b.round_type_id); });
          if (!rows.length) return;
          var row = null; cur.ev.forEach(function (r) { if (r.ev === e[0]) row = r; });
          var card = $('<div class="zw-card"></div>').appendTo(box).append($('<div class="zw-pe"></div>').append($('<span class="zpi zpi-ev-' + e[0] + ' zev"></span>'), $('<b></b>').text(' ' + e[1])));
          rows.forEach(function (x) {
            var isBestS = row && row.ns && x.best > 0 && x.best === row.cs, isBestA = row && row.na && x.average > 0 && x.average === row.ca;
            card.append($('<div class="zw-sr"></div>').append($('<span class="zw-srr"></span>').text(roundName(x.round_type_id)), $('<span class="zw-sm zw-srp"></span>').text(x.pos > 0 ? '#' + x.pos : ''),
              $('<span class="zw-grow"></span>'), $('<span class="zw-srv"></span>').append($('<small></small>').text('Single'), x.best ? rv(fmt(x.best, e[0], false), x.regional_single_record, isBestS) : $('<b></b>').text('-')),
              $('<span class="zw-srv"></span>').append($('<small></small>').text('Average'), x.average ? rv(fmt(x.average, e[0], true), x.regional_average_record, isBestA) : $('<b></b>').text('-'))));
            var st = solvesText(x.attempts, e[0]); if (st) card.append($('<div class="zw-att"></div>').text(st));
          });
          if (row && (row.ns || row.na)) {
            var chips = $('<div class="zw-chips"></div>').appendTo(card);
            if (row.ns) chips.append($('<span class="zw-chip"></span>').text('New single PB ' + fmt(row.cs, e[0], false) + (prevS[e[0]] ? '  (' + diffTxt(prevS[e[0]], row.cs, e[0], false) + ' faster than ' + fmt(prevS[e[0]], e[0], false) + ')' : '  (first one)')));
            if (row.na) chips.append($('<span class="zw-chip"></span>').text('New average PB ' + fmt(row.ca, e[0], true) + (prevA[e[0]] ? '  (' + diffTxt(prevA[e[0]], row.ca, e[0], true) + ' faster than ' + fmt(prevA[e[0]], e[0], true) + ')' : '  (first one)')));
          }
        });
      }).catch(function (e) { box.empty(); err(box, offline(e), function () { summary(id, cid); }); });
    }

    /* ---------------- Compare with a friend: two people's WCA results side by side ---------------- */
    function compare(aId, bId) {
      stopTimer(); main.empty().append(back('Profile', function () { profile(aId); }));
      var box = $('<div></div>').appendTo(main);
      if (!bId) { pickFriend(box, aId); return; }
      box.append(sk('profile'));
      Promise.all([loadPerson(aId), loadPerson(bId), getWR().catch(function () { return {}; })]).then(function (r) { box.empty(); drawCompare(box, aId, bId, r[0], r[1], r[2]); })
        .catch(function (e) { box.empty(); err(box, offline(e), function () { compare(aId, bId); }); });
    }
    function pickFriend(box, aId) {
      box.append($('<h3 class="zw-title"></h3>').text('Compare with a friend'));
      var inp = $('<input class="zw-search" type="search" placeholder="Friend\u2019s WCA ID or name" autocomplete="off" autocapitalize="off">').appendTo(box), list = $('<div class="zw-list"></div>').appendTo(box), t = null, tok = 0;
      function row(id, name, isoc) {
        return $('<div class="zw-card zw-row"></div>').append($('<span class="zw-fl"></span>').append(flagEl(isoc)), $('<div class="zw-grow"></div>').append($('<b></b>').text(name), $('<span class="zw-sm"></span>').text(id)), $('<i class="zw-chev"></i>')).on('click', function () { compare(aId, id); });
      }
      function showSaved() {
        list.empty(); var s = saved().filter(function (x) { return x.id !== aId; });
        if (!s.length) { list.append($('<p class="zw-note"></p>').text('Type your friend\u2019s name or WCA ID. People whose profile you opened are listed here.')); return; }
        list.append($('<h4 class="zw-h"></h4>').text('Saved')); s.forEach(function (p) { list.append(row(p.id, p.name, p.iso)); });
      }
      function search(q) {
        var my = ++tok; list.empty().append(sk('list'));
        get(WCA + '/search/users?persons_table=true&q=' + encodeURIComponent(q)).then(function (d) {
          if (my !== tok) return; list.empty(); var res = (d.result || []).filter(function (p) { return p.wca_id && p.wca_id !== aId; }).slice(0, 25);
          if (!res.length) { list.append($('<p class="zw-note"></p>').text('No competitors found.')); return; }
          res.forEach(function (p) { list.append(row(p.wca_id, p.name, p.country_iso2)); });
        }).catch(function (e) { if (my === tok) err(list, offline(e), function () { search(q); }); });
      }
      inp.on('input', function () {
        var q = inp.val().trim(); clearTimeout(t);
        if (q.length < 2) { tok++; showSaved(); return; }
        t = setTimeout(function () { if (/^\d{4}[A-Za-z]{4}\d{2}$/.test(q)) compare(aId, q.toUpperCase()); else search(q); }, 350);
      });
      showSaved();
    }
    function drawCompare(box, aId, bId, A, B, wr) {
      var pa = A.P.person || {}, pb = B.P.person || {}, ra = A.P.personal_records || {}, rb = B.P.personal_records || {};
      var na = shortName(pa.name), nb = shortName(pb.name); if (na === nb) { na = pa.name; nb = pb.name; }
      function head(p, id, cls) { return $('<div class="zw-vsp ' + cls + '"></div>').append($('<span class="zw-fl"></span>').append(flagEl(p.country_iso2, true)), $('<b></b>').text(p.name), $('<span class="zw-sm"></span>').text(id)).on('click', function () { profile(id); }); }
      box.append($('<div class="zw-card zw-vs"></div>').append(head(pa, aId, 'a'), $('<span class="zw-vsx"></span>').text('VS'), head(pb, bId, 'b')));
      box.append($('<div class="zw-actions"></div>').append($('<button class="zw-btn"></button>').text('Swap').on('click', function () { compare(bId, aId); }), $('<button class="zw-btn"></button>').text('Change friend').on('click', function () { compare(aId); })));
      /* who is faster in how many events */
      var sw = [0, 0], aw = [0, 0], tie = 0, both = [];
      EVENTS.forEach(function (e) {
        var x = ra[e[0]] || {}, y = rb[e[0]] || {}, ok = false;
        [['single', sw], ['average', aw]].forEach(function (k) {
          var u = x[k[0]] && x[k[0]].best > 0 ? x[k[0]].best : 0, v = y[k[0]] && y[k[0]].best > 0 ? y[k[0]].best : 0; if (!u || !v) return; ok = true;
          if (u < v) k[1][0]++; else if (v < u) k[1][1]++; else tie++;
        });
        if (ok) both.push(e);
      });
      var sum = $('<div class="zw-card"></div>').appendTo(box).append($('<span class="zw-kick"></span>').text('Who is faster'));
      var kg = kinchOf(ra, wr), kh = kinchOf(rb, wr), gr = $('<div class="zw-stats zw-stats2"></div>').appendTo(sum);
      function duel(lbl, a, b, dec, higher) { var w = a === b ? '' : (higher ? a > b : a < b) ? 'a' : 'b'; return $('<div class="zw-duel"></div>').append($('<small></small>').text(lbl), $('<div></div>').append($('<b class="' + (w === 'a' ? 'win' : '') + '"></b>').text(dec ? a.toFixed(2) : a), $('<i></i>').text(':'), $('<b class="' + (w === 'b' ? 'win' : '') + '"></b>').text(dec ? b.toFixed(2) : b))); }
      gr.append(duel('Single PBs won', sw[0], sw[1], false, true), duel('Average PBs won', aw[0], aw[1], false, true));
      sum.append($('<span class="zw-sm zw-blk"></span>').text(na + ' on the left, ' + nb + ' on the right. ' + both.length + (both.length === 1 ? ' event' : ' events') + ' both of you have results in' + (tie ? ', ' + tie + ' tied' : '') + '.'));
      var gr2 = $('<div class="zw-stats zw-stats2"></div>').appendTo(sum);
      gr2.append(duel('Kinch score', kg.total, kh.total, true, true));
      /* sum of ranks over the events both are ranked in, so it is fair */
      var sr = [0, 0], cnt = 0; EVENTS.forEach(function (e) { var u = ra[e[0]] && ra[e[0]].single, v = rb[e[0]] && rb[e[0]].single; if (u && v && u.world_rank > 0 && v.world_rank > 0) { sr[0] += u.world_rank; sr[1] += v.world_rank; cnt++; } });
      if (cnt) { gr2.append(duel('World rank sum (' + cnt + ' shared events)', sr[0], sr[1], false)); }
      /* event by event */
      box.append($('<h4 class="zw-h"></h4>').text('Event by event'));
      if (!both.length) box.append($('<p class="zw-note"></p>').text('You have no events in common yet.'));
      both.forEach(function (e) {
        var card = $('<div class="zw-card zw-cmp"></div>').appendTo(box).append($('<div class="zw-pe"></div>').append($('<span class="zpi zpi-ev-' + e[0] + ' zev"></span>'), $('<b></b>').text(' ' + e[1])));
        card.append($('<div class="zw-cr zw-ch"></div>').append('<span></span>', $('<span></span>').text(na), $('<span></span>').text(nb)));
        [['Single', 'single', false], ['Average', 'average', true]].forEach(function (k) {
          var u = ra[e[0]] && ra[e[0]][k[1]], v = rb[e[0]] && rb[e[0]][k[1]], ub = u && u.best > 0 ? u.best : 0, vb = v && v.best > 0 ? v.best : 0; if (!ub && !vb) return;
          var w = ub && vb ? (ub < vb ? 'a' : vb < ub ? 'b' : '') : (ub ? 'a' : 'b');
          function c(o, best, mine) { var s = $('<span class="zw-cc"></span>').toggleClass('win', w === mine); if (!best) return s.append($('<b></b>').text('-')); s.append($('<b></b>').text(fmt(best, e[0], k[2])), $('<em></em>').text(rankTxt(o))); if (w === mine && ub && vb) s.append($('<small></small>').text(diffTxt(ub, vb, e[0], k[2]) + ' faster')); return s; }
          card.append($('<div class="zw-cr"></div>').append($('<span class="zw-sm"></span>').text(k[0]), c(u, ub, 'a'), c(v, vb, 'b')));
        });
      });
      /* the rounds they competed in against each other */
      var ca = {}, shared = []; A.R.forEach(function (x) { (ca[x.competition_id] = ca[x.competition_id] || []).push(x); });
      var order = []; B.R.forEach(function (x) { if (ca[x.competition_id] && order.indexOf(x.competition_id) < 0) order.push(x.competition_id); });
      var wins = [0, 0], ties = 0, rounds = 0;
      order.forEach(function (cid) {
        var evs = [];
        EVENTS.forEach(function (e) {
          var xa = ca[cid].filter(function (x) { return x.event_id === e[0]; }), xb = B.R.filter(function (x) { return x.competition_id === cid && x.event_id === e[0]; }), best = null;
          xa.forEach(function (u) { xb.forEach(function (v) { if (u.round_type_id === v.round_type_id && (!best || roundRank(u.round_type_id) > roundRank(best[0].round_type_id))) best = [u, v]; }); });
          if (!best) return; evs.push([e, best[0], best[1]]); rounds++;
          if (best[0].pos > 0 && best[1].pos > 0) { if (best[0].pos < best[1].pos) wins[0]++; else if (best[1].pos < best[0].pos) wins[1]++; else ties++; }
        });
        if (evs.length) shared.push({ cid: cid, evs: evs });
      });
      box.append($('<h4 class="zw-h"></h4>').text('Head to head at competitions'));
      if (!shared.length) { box.append($('<p class="zw-note"></p>').text('You have not been in the same round at a competition yet.')); return; }
      box.append($('<div class="zw-card"></div>').append($('<div class="zw-big"></div>').append($('<b></b>').text(wins[0] + ' : ' + wins[1])), $('<span class="zw-sm zw-blk"></span>').text(na + ' finished ahead ' + wins[0] + (wins[0] === 1 ? ' time, ' : ' times, ') + nb + ' ' + wins[1] + (wins[1] === 1 ? ' time' : ' times') + (ties ? ', ' + ties + (ties === 1 ? ' tie' : ' ties') : '') + ', in ' + rounds + (rounds === 1 ? ' shared round at ' : ' shared rounds at ') + shared.length + (shared.length === 1 ? ' competition' : ' competitions') + ' (the last round you both competed in, for each event).')));
      var hh = $('<div></div>').appendTo(box), shown = 6;
      function drawShared() {
        hh.empty();
        shared.slice(0, shown).forEach(function (s) {
          var cn = $('<b class="zw-cn"></b>').text(plainName(s.cid)); compMeta(s.cid, function (m) { if (m && m.n) cn.text(m.n + (m.s ? '  \u00B7  ' + m.s : '')); });
          var card = $('<div class="zw-card"></div>').append(cn);
          s.evs.forEach(function (z) {
            var u = z[1], v = z[2], e = z[0], w = u.pos > 0 && v.pos > 0 ? (u.pos < v.pos ? 'a' : v.pos < u.pos ? 'b' : '') : '';
            function side(x, mine) { return $('<span class="zw-cc"></span>').toggleClass('win', w === mine).append($('<b></b>').text('#' + (x.pos || '-')), $('<em></em>').text((x.best ? fmt(x.best, e[0], false) : '-') + (x.average > 0 ? '  /  ' + fmt(x.average, e[0], true) : ''))); }
            card.append($('<div class="zw-cr"></div>').append($('<span class="zw-pe"></span>').append($('<span class="zpi zpi-ev-' + e[0] + ' zev"></span>'), $('<span class="zw-sm"></span>').text(roundName(u.round_type_id))), side(u, 'a'), side(v, 'b')));
          });
          hh.append(card);
        });
        if (shared.length > shown) hh.append($('<button class="zw-btn"></button>').text('Show more').on('click', function () { shown += 6; drawShared(); }));
      }
      drawShared();
      box.append($('<p class="zw-note"></p>').text('Results come from the WCA website. Green marks the faster time or the better place.'));
    }

    /* ---------------- Live: competitions, then one competition's rounds ---------------- */
    var liveTab = 0, comps = null, liveQ = '';
    function stars() { return ls('ztWcaStars', []); }
    function starInfo() { return ls('ztWcaStarInfo', {}); }
    function plain(c) { return { id: c.id, wcaId: c.wcaId || c.id, name: c.name, startDate: c.startDate || '', endDate: c.endDate || c.startDate || '', iso: c.iso || '' }; }
    /* stars a competition (or un-stars it) and keeps its name and dates, so the Competitions page can list it. Returns true when now starred. */
    function toggleStar(c) {
      var a = stars(), k = a.indexOf(c.id), m = starInfo();
      if (k >= 0) a.splice(k, 1); else { a.push(c.id); m[c.id] = plain(c); lsSet('ztWcaStarInfo', m); }
      lsSet('ztWcaStars', a); return k < 0;
    }
    function recentComps() { return ls('ztWcaRecent', []); }
    function pushRecent(c) { var a = recentComps().filter(function (x) { return x.id !== c.id; }); a.unshift(plain(c)); lsSet('ztWcaRecent', a.slice(0, 15)); }
    function status(c) { var today = iso(new Date()); return c.endDate < today ? 'Finished' : c.startDate > today ? 'Upcoming' : 'Live'; }
    var STAR_SVG = '<svg viewBox="0 0 24 24" width="24" height="24" aria-hidden="true"><path fill="currentColor" d="M12 17.27 18.18 21l-1.64-7.03L22 9.24l-7.19-.61L12 2 9.19 8.63 2 9.24l5.46 4.73L5.82 21z"/></svg>';
    /* the country of a competition (its flag): looked up once, 4 at a time, and remembered */
    var ISO_Q = [], ISO_RUN = 0;
    function compIso(id, cb) {
      var m = ls('ztWcaCompIso', {}); if (m[id] !== undefined) { cb(m[id]); return; }
      ISO_Q.push([id, cb]); isoPump();
    }
    function isoPump() {
      while (ISO_RUN < 4 && ISO_Q.length) {
        (function (j) {
          ISO_RUN++;
          get(WCA + '/competitions/' + encodeURIComponent(j[0])).then(function (w) { var m = ls('ztWcaCompIso', {}); m[j[0]] = w.country_iso2 || ''; lsSet('ztWcaCompIso', m); j[1](m[j[0]]); }).catch(function () { j[1](''); }).then(function () { ISO_RUN--; isoPump(); });
        })(ISO_Q.shift());
      }
    }
    function countryName(iso) { try { return iso ? new Intl.DisplayNames(['en'], { type: 'region' }).of(String(iso).toUpperCase()) : ''; } catch (e) { return ''; } }
    /* puts the flag of a competition into a box */
    function fillFlag(box, c) {
      if (c.iso) { box.append(flagEl(c.iso)); return; }
      compIso(c.id, function (iso) { if (iso) { c.iso = iso; box.empty().append(flagEl(iso)); } });
    }
    /* one competition in a list: flag, name, dates, status and a star */
    function compCard(c, redraw, from) {
      var st = stars().indexOf(c.id) >= 0, s = c.startDate ? status(c) : '';
      var fl = $('<span class="zw-fl"></span>'); fillFlag(fl, c);
      return $('<div class="zw-card zw-row"></div>').append(fl, $('<div class="zw-grow"></div>').append($('<b></b>').text(c.name), $('<span class="zw-sm"></span>').text(c.startDate ? dates(c.startDate, c.endDate) : '')),
        s ? $('<span class="zw-badge"></span>').addClass('s' + s.charAt(0)).text(s) : '',
        $('<button class="zw-star" aria-label="Star"></button>').toggleClass('on', st).html(STAR_SVG).on('click', function (e) { e.stopPropagation(); toggleStar(c); redraw(); }))
        .on('click', function () { sub = c; setView(from, c); });
    }
    function live() {
      if (sub) return openComp(sub, 'live');
      var head = $('<div></div>').appendTo(main), inp = $('<input class="zw-search" type="search" placeholder="Search competitions" autocomplete="off">').val(liveQ).appendTo(head),
        pills = $('<div class="zw-pills"></div>').appendTo(head), list = $('<div class="zw-list"></div>').appendTo(main), t = null;
      ['Right now', 'Upcoming', 'Past', 'Starred'].forEach(function (n, i) { $('<button class="zw-pill"></button>').text(n).toggleClass('on', i === liveTab).on('click', function () { liveTab = i; pills.children().removeClass('on').eq(i).addClass('on'); draw(); }).appendTo(pills); });
      function card(c) { return compCard(c, draw, 'live'); }
      function draw() {
        list.empty(); if (comps === null) { list.append(sk('comps')); return; }
        var q = liveQ.toLowerCase(), today = iso(new Date()), out = comps.filter(function (c) { return !q || c.name.toLowerCase().indexOf(q) >= 0; });
        if (!q) {
          if (liveTab === 0) out = out.filter(function (c) { return c.startDate <= today && c.endDate >= today; });
          else if (liveTab === 1) out = out.filter(function (c) { return c.startDate > today; }).sort(function (a, b) { return a.startDate < b.startDate ? -1 : 1; });
          else if (liveTab === 2) out = out.filter(function (c) { return c.endDate < today; }).sort(function (a, b) { return a.startDate < b.startDate ? 1 : -1; });
          else out = out.filter(function (c) { return stars().indexOf(c.id) >= 0; });
        }
        if (!out.length) list.append($('<p class="zw-note"></p>').text(liveTab === 3 && !q ? 'No favourites yet. Tap a star.' : 'No competitions found.'));
        out.forEach(function (c) { list.append(card(c)); });
      }
      function load(filter) {
        var from = new Date(); if (filter) from.setFullYear(from.getFullYear() - 20); else from.setDate(from.getDate() - 31);
        if (filter) list.empty().append(sk('comps'));
        post({ query: 'query($from: Date, $filter: String, $limit: Int) { competitions(from: $from, filter: $filter, limit: $limit) { id wcaId name shortName startDate endDate } }', variables: { from: iso(from), limit: filter ? 12 : 250, filter: filter || null } })
          .then(function (d) { comps = (d.data.competitions || []); draw(); }).catch(function (e) { err(list, offline(e), function () { comps = null; draw(); load(filter); }); });
      }
      inp.on('input', function () { liveQ = inp.val().trim(); clearTimeout(t); t = setTimeout(function () { if (liveQ.length >= 3) load(liveQ); else if (!liveQ) { comps = null; draw(); load(null); } else draw(); }, 400); });
      if (comps === null) { draw(); load(liveQ.length >= 3 ? liveQ : null); } else draw();
    }
    /* ---------------- Competitions: search any competition, starred and recent ones ---------------- */
    var compsQ = '', compsTab = 0;
    function compsView() {
      if (sub) return openComp(sub, 'comps');
      var head = $('<div></div>').appendTo(main), inp = $('<input class="zw-search" type="search" placeholder="Search competitions" autocomplete="off">').val(compsQ).appendTo(head),
        pills = $('<div class="zw-pills"></div>').appendTo(head), list = $('<div class="zw-list"></div>').appendTo(main), t = null, tok = 0;
      ['Starred', 'Recent'].forEach(function (n, i) { $('<button class="zw-pill"></button>').text(n).toggleClass('on', i === compsTab).on('click', function () { compsTab = i; compsQ = ''; inp.val(''); pills.show(); pills.children().removeClass('on').eq(i).addClass('on'); home(); }).appendTo(pills); });
      function home() {
        tok++; pills.show(); list.empty();
        var src;
        if (compsTab === 0) {
          var ids = stars(), info = starInfo(); src = ids.map(function (id) { return info[id] || plain({ id: id, name: id }); });
          var miss = src.filter(function (c) { return !c.startDate; }).slice(0, 8);
          if (miss.length) Promise.all(miss.map(function (c) { return get(WCA + '/competitions/' + encodeURIComponent(c.id)).then(function (w) { var m = starInfo(); m[c.id] = plain({ id: c.id, name: w.name, startDate: w.start_date, endDate: w.end_date, iso: w.country_iso2 }); lsSet('ztWcaStarInfo', m); }).catch(function () {}); })).then(function () { if (view === 'comps' && !sub && !compsQ) home(); });
        } else src = recentComps();
        if (!src.length) { list.append($('<p class="zw-note"></p>').text(compsTab === 0 ? 'No starred competitions yet. Tap the star on a competition to keep it here.' : 'Competitions you open are listed here. Search above to find one.')); return; }
        src.forEach(function (c) { list.append(compCard(c, home, 'comps')); });
      }
      function search(q) {
        var my = ++tok; pills.hide(); list.empty().append(sk('comps'));
        function parse(d) { var a = Array.isArray(d) ? d : (d.result || []); return a.map(function (x) { return plain({ id: x.id, name: x.name, startDate: x.start_date, endDate: x.end_date, iso: x.country_iso2 }); }).filter(function (c) { return c.id && c.name; }); }
        get(WCA + '/search/competitions?q=' + encodeURIComponent(q)).then(parse).catch(function () { return get(WCA + '/competitions?q=' + encodeURIComponent(q) + '&sort=-start_date').then(parse); }).then(function (out) {
          if (my !== tok) return; list.empty();
          out.sort(function (a, b) { return a.startDate < b.startDate ? 1 : -1; });
          if (!out.length) { list.append($('<p class="zw-note"></p>').text('No competitions found.')); return; }
          out.slice(0, 30).forEach(function (c) { list.append(compCard(c, function () { search(q); }, 'comps')); });
        }).catch(function (e) { if (my === tok) err(list, offline(e), function () { search(q); }); });
      }
      inp.on('input', function () { compsQ = inp.val().trim(); clearTimeout(t); if (compsQ.length < 2) { home(); return; } t = setTimeout(function () { search(compsQ); }, 350); });
      if (compsQ.length >= 2) search(compsQ); else home();
    }
    function openComp(c, from) {
      from = from || 'live'; pushRecent(c);
      main.empty().append(back(from === 'comps' ? 'Competitions' : 'Live', function () { sub = null; setView(from); }));
      var starBtn = $('<button class="zw-star" aria-label="Star"></button>').toggleClass('on', stars().indexOf(c.id) >= 0).html(STAR_SVG).on('click', function () { starBtn.toggleClass('on', toggleStar(c)); });
      var hf = $('<span class="zw-fl"></span>'), hs = $('<span class="zw-sm"></span>');
      function hsub() { hs.text((c.startDate ? dates(c.startDate, c.endDate) : '') + (c.iso && countryName(c.iso) ? (c.startDate ? '  \u00B7  ' : '') + countryName(c.iso) : '')); }
      hsub(); fillFlag(hf, c); if (!c.iso) compIso(c.id, function (iso) { if (iso) { c.iso = iso; hsub(); } });
      main.append($('<div class="zw-card zw-row zw-comphd"></div>').append(hf, $('<div class="zw-grow"></div>').append($('<b></b>').text(c.name), hs), starBtn));
      var tabsC = $('<div class="zw-pills"></div>').appendTo(main), box = $('<div></div>').appendTo(main).append(sk('round')), schedBox = $('<div style="display:none"></div>').appendTo(main), podBox = $('<div style="display:none"></div>').appendTo(main), evId = null, rd = 0, data = null, schedLoaded = false;
      function showTab(i) {
        tabsC.children().removeClass('on').eq(i).addClass('on'); box.toggle(i === 0); schedBox.toggle(i === 1); podBox.toggle(i === 2);
        if (i === 1 && !schedLoaded) { schedLoaded = true; loadSchedule(); }
      }
      ['Results', 'Schedule', 'Podiums'].forEach(function (n, i) { $('<button class="zw-pill"></button>').text(n).on('click', function () { showTab(i); }).appendTo(tabsC); });
      tabsC.children().eq(0).addClass('on');
      function loadSchedule() {
        schedBox.empty().append(sk('list'));
        get(WCA + '/competitions/' + encodeURIComponent(c.wcaId || c.id) + '/wcif/public').then(function (w) {
          schedBox.empty(); var days = {}, order = [];
          ((w.schedule && w.schedule.venues) || []).forEach(function (v) { (v.rooms || []).forEach(function (rm) { (rm.activities || []).forEach(function (a) {
            var t = new Date(a.startTime), key = t.toLocaleDateString(undefined, { timeZone: v.timezone || 'UTC', weekday: 'long', day: 'numeric', month: 'long' });
            if (!days[key]) { days[key] = []; order.push(key); }
            days[key].push({ t: t, e: new Date(a.endTime), n: a.name, room: rm.name, tz: v.timezone || 'UTC' });
          }); }); });
          if (!order.length) { schedBox.append($('<p class="zw-note"></p>').text('This competition has no schedule yet.')); return; }
          order.forEach(function (k) {
            var card = $('<div class="zw-card"></div>').append($('<b class="zw-cn"></b>').text(k));
            days[k].sort(function (a, b) { return a.t - b.t; }).forEach(function (a) {
              var f = function (d) { return d.toLocaleTimeString(undefined, { timeZone: a.tz, hour: '2-digit', minute: '2-digit' }); };
              card.append($('<div class="zw-hr"></div>').append($('<span class="zw-sm" style="min-width:88px"></span>').text(f(a.t) + ' \u2013 ' + f(a.e)), $('<span class="zw-grow"></span>').text(a.n), $('<span class="zw-sm"></span>').text(a.room)));
            });
            schedBox.append(card);
          });
        }).catch(function (e) { err(schedBox, offline(e), loadSchedule); });
      }
      function drawPodiums() {
        podBox.empty(); var any = false;
        (data.events || []).forEach(function (e) {
          var rounds = (e.rounds || []).slice().sort(function (a, b) { return a.number - b.number; }), r = rounds[rounds.length - 1];
          if (!r || !(r.results || []).length) return;
          var top = r.results.filter(function (x) { return x.ranking > 0 && x.ranking <= 3 && x.best; }).sort(function (a, b) { return a.ranking - b.ranking; });
          if (!top.length) return; any = true;
          var card = $('<div class="zw-card"></div>').append($('<div class="zw-pe"></div>').append($('<span class="zpi zpi-ev-' + e.eventId + ' zev"></span>'), $('<b></b>').text(' ' + (EVN[e.eventId] || e.eventId))));
          top.forEach(function (x) { var p = data.ppl[x.personId] || {};
            card.append($('<div class="zw-hr"></div>').append($('<span class="zw-c1"></span>').text(['\uD83E\uDD47', '\uD83E\uDD48', '\uD83E\uDD49'][x.ranking - 1]), $('<span class="zw-grow"></span>').text(p.name || ''), $('<b></b>').text(fmt(x.best, e.eventId, false)), $('<b></b>').text(x.average ? fmt(x.average, e.eventId, true) : ''))); });
          podBox.append(card);
        });
        if (!any) podBox.append($('<p class="zw-note"></p>').text('Podiums appear once finals have results.'));
      }
      var RO = ['0', '1', 'd', '2', 'e', '3', 'g', 'c', 'f'];
      /* a finished competition: the WCA's official results, put in the same shape as WCA Live's */
      function official() {
        return get(WCA + '/competitions/' + encodeURIComponent(c.id) + '/results').then(function (arr) {
          var evs = {}, ppl = {};
          (Array.isArray(arr) ? arr : []).forEach(function (x) {
            var key = x.wca_id || x.name; ppl[key] = { id: key, name: x.name, wcaId: x.wca_id || '', countryIso2: x.country_iso2 || '' };
            var e = evs[x.event_id] || (evs[x.event_id] = { eventId: x.event_id, rd: {} });
            (e.rd[x.round_type_id] = e.rd[x.round_type_id] || []).push({ personId: key, ranking: x.pos, best: x.best, average: x.average, attempts: x.attempts, singleRecordTag: x.regional_single_record, averageRecordTag: x.regional_average_record });
          });
          var events = EVENTS.filter(function (e) { return evs[e[0]]; }).map(function (e) {
            var o = evs[e[0]], ks = Object.keys(o.rd).sort(function (a, b) { var i = RO.indexOf(a), j = RO.indexOf(b); return (i < 0 ? 5 : i) - (j < 0 ? 5 : j); });
            return { eventId: e[0], rounds: ks.map(function (k, i) { return { number: i + 1, results: o.rd[k] }; }) };
          });
          return { events: events, persons: [], ppl: ppl };
        });
      }
      function load(quiet) {
        (from === 'comps' ? official() : get(LIVE + '/competitions/' + encodeURIComponent(c.wcaId || c.id) + '/results')).then(function (d) {
          data = d; if (from !== 'comps') { var ppl = {}; (d.persons || []).forEach(function (p) { ppl[p.id] = p; }); data.ppl = ppl; }
          if (!evId || !(d.events || []).some(function (e) { return e.eventId === evId; })) { evId = d.events && d.events[0] && d.events[0].eventId; rd = 0; }
          draw(); drawPodiums();
        }).catch(function (e) { if (!quiet) err(box, offline(e), function () { box.empty().append(sk('round')); load(); }); });
      }
      function draw() {
        box.empty(); var evs = data.events || [];
        if (!evs.length) { box.append($('<p class="zw-note"></p>').text(from === 'comps' ? 'This competition has no results yet.' : 'This competition has no results on WCA Live yet.')); return; }
        var pills = $('<div class="zw-pills zw-evs"></div>').appendTo(box);
        evs.forEach(function (e) { $('<button class="zw-ev"></button>').append($('<span class="zpi zpi-ev-' + e.eventId + ' zev"></span>')).toggleClass('on', e.eventId === evId).attr('title', EVN[e.eventId] || e.eventId).on('click', function () { evId = e.eventId; rd = 0; draw(); }).appendTo(pills); });
        var ev = evs.filter(function (e) { return e.eventId === evId; })[0], rounds = (ev.rounds || []).slice().sort(function (a, b) { return a.number - b.number; });
        if (!rounds.length) { box.append($('<p class="zw-note"></p>').text('No rounds yet.')); return; }
        if (rd >= rounds.length || !rd && rounds.length) rd = rd || rounds.length - 1;
        var rp = $('<div class="zw-pills"></div>').appendTo(box);
        rounds.forEach(function (r, i) { $('<button class="zw-pill"></button>').text(rounds.length > 1 && i === rounds.length - 1 ? 'Final' : 'Round ' + r.number).toggleClass('on', i === rd).on('click', function () { rd = i; draw(); }).appendTo(rp); });
        var r = rounds[rd], rows = (r.results || []).slice().sort(function (a, b) { return (a.ranking || 9999) - (b.ranking || 9999); }), card = $('<div class="zw-card zw-tbl"></div>').appendTo(box);
        card.append($('<div class="zw-tr zw-th"></div>').append('<span class="zw-c1">#</span>', '<span class="zw-grow">Name</span>', '<span class="zw-c3">Best</span>', '<span class="zw-c3">Avg</span>'));
        if (!rows.length) card.append($('<p class="zw-note"></p>').text('No results in this round yet.'));
        var att = zs('wcaAttempts');
        rows.forEach(function (x) {
          var p = data.ppl[x.personId] || {}, co = p.country || {}, tr = $('<div class="zw-tr"></div>').toggleClass('adv', !!x.advancing);
          var tag = function (t) { return t ? $('<sup class="zw-rec"></sup>').text(t) : ''; };
          tr.append($('<span class="zw-c1"></span>').text(x.ranking || '-'), $('<span class="zw-grow"></span>').append($('<span class="zw-pn"></span>').append(flagEl(co.iso2 || p.countryIso2), document.createTextNode(' ' + (p.name || ''))), p.wcaId ? $('<em class="zw-sm"></em>').text(p.wcaId) : ''),
            $('<span class="zw-c3"></span>').append($('<b></b>').text(fmt(x.best, evId, false)), tag(x.singleRecordTag)), $('<span class="zw-c3"></span>').append($('<b></b>').text(x.average ? fmt(x.average, evId, true) : '-'), tag(x.averageRecordTag)));
          card.append(tr);
          if (att && x.attempts && x.attempts.length) card.append($('<div class="zw-att"></div>').text(x.attempts.map(function (a) { return fmt(a, evId, false); }).join('   ')));
        });
        box.append($('<p class="zw-note"></p>').text(from === 'comps' ? 'Official results from the WCA.' : 'Results from WCA Live' + (zs('wcaAuto') ? ', refreshed every 30 seconds.' : '.')));
      }
      load();
      if (from !== 'comps') timer = setInterval(function () { if (zs('wcaAuto') && data) load(true); }, 30000);
    }

    /* ---------------- World records: the whole history of each event, like the app ---------------- */
    var rec = { ev: '333', avg: false }, wrData = null;
    function records() {
      main.append($('<h3 class="zw-title"></h3>').text('World records'));
      var ctl = $('<div></div>').appendTo(main), list = $('<div class="zw-list"></div>').appendTo(main);
      list.append(sk('list'));
      function draw() {
        var evs = $('<div class="zw-pills zw-evs"></div>'), tg = $('<div class="zw-pills"></div>');
        ctl.empty().append(evs, tg);
        wrData.order.forEach(function (id) { $('<button class="zw-ev"></button>').append($('<span class="zpi zpi-ev-' + id + ' zev"></span>')).toggleClass('on', id === rec.ev).attr('title', wrData.events[id].name).on('click', function () { rec.ev = id; draw(); }).appendTo(evs); });
        ['Single', 'Average'].forEach(function (n, i) { $('<button class="zw-pill"></button>').text(n).toggleClass('on', (i === 1) === rec.avg).on('click', function () { rec.avg = i === 1; draw(); }).appendTo(tg); });
        var e = wrData.events[rec.ev], rows = (e[rec.avg ? 'average' : 'single'] || []).slice().reverse();
        list.empty().append($('<h4 class="zw-h"></h4>').text(e.name));
        if (e.note) list.append($('<p class="zw-note"></p>').text(e.note));
        if (!rows.length) { list.append($('<p class="zw-note"></p>').text('No ' + (rec.avg ? 'average' : 'single') + ' records for this event.')); return; }
        rows.forEach(function (r) {
          list.append($('<div class="zw-card zw-wr"></div>').toggleClass('cur', !!r.current).append(
            $('<div class="zw-recv"></div>').append($('<b></b>').text(fmt(r.v, rec.ev, rec.avg)), r.current ? $('<span class="zw-badge sL">Current</span>') : '', r.tie ? $('<span class="zw-badge">Tied</span>') : ''),
            $('<div class="zw-recn"></div>').append(r.country ? flagEl(r.country) : '', document.createTextNode((r.country ? ' ' : '') + r.name + (r.country ? '  \u00B7  ' + r.country : ''))),
            $('<div class="zw-sm"></div>').text((r.comp || '') + '  \u00B7  ' + dates(r.d, r.d) + (r.round ? '  \u00B7  ' + r.round : ''))).on('click', function () { if (r.pid) { setView('results'); profile(r.pid); } }));
        });
        list.append($('<p class="zw-note"></p>').text('World records as marked by the WCA. Data: World Cube Association.'));
      }
      if (wrData) { draw(); return; }
      get('ztimer-wr-history.json').then(function (d) { wrData = d; draw(); }).catch(function (e) { err(list, offline(e), function () { setView('records'); }); });
    }

    /* ---------------- Rankings ---------------- */
    var rk = { region: 'world', avg: false, ev: '333' };
    function rankings() {
      var ctl = $('<div></div>').appendTo(main), list = $('<div class="zw-list"></div>').appendTo(main), my = 0;
      var reg = $('<select class="zw-sel"></select>').appendTo(ctl), evs = $('<div class="zw-pills zw-evs"></div>').appendTo(ctl), tg = $('<div class="zw-pills"></div>').appendTo(ctl);
      CONTINENTS.forEach(function (c) { $('<option></option>').val(c[0]).text(c[1]).appendTo(reg); }); reg.val(rk.region);
      reg.on('change', function () { rk.region = this.value; go(); });
      EVENTS.forEach(function (e) { $('<button class="zw-ev"></button>').append($('<span class="zpi zpi-ev-' + e[0] + ' zev"></span>')).toggleClass('on', e[0] === rk.ev).attr('title', e[1]).on('click', function () { rk.ev = e[0]; evs.children().removeClass('on'); $(this).addClass('on'); go(); }).appendTo(evs); });
      ['Single', 'Average'].forEach(function (n, i) { $('<button class="zw-pill"></button>').text(n).toggleClass('on', (i === 1) === rk.avg).on('click', function () { rk.avg = i === 1; tg.children().removeClass('on'); $(this).addClass('on'); go(); }).appendTo(tg); });
      function go() {
        var t = ++my; list.empty().append(sk('list'));
        var base = RAW + '/rank/' + rk.region + '/' + (rk.avg ? 'average' : 'single') + '/' + rk.ev;
        get(base + '.json').catch(function () { return get(base + '-page-1.json'); }).then(function (d) {
          if (t !== my) return; list.empty(); var items = (d.items || d || []).slice(0, 100);
          if (!items.length) { list.append($('<p class="zw-note"></p>').text('No ranking found for this event and region.')); return; }
          var names = ls('ztWcaNames', {}), pending = [];
          items.forEach(function (it, i) {
            var key = rk.region === 'world' ? 'world' : 'continent', rank = (it.rank && (it.rank[key] || it.rank.world)) || i + 1, nm = names[it.personId] || it.personName || '';
            var row = $('<div class="zw-card zw-row"></div>').append($('<span class="zw-c1"></span>').text(rank), $('<div class="zw-grow"></div>').append($('<b class="zw-nm"></b>').text(nm || it.personId), nm ? $('<span class="zw-sm"></span>').text(it.personId) : ''),
              $('<b></b>').text(fmt(it.best, rk.ev, rk.avg))).on('click', function () { setView('results'); profile(it.personId); });
            list.append(row); if (!nm && i < 50) pending.push([it.personId, row]);
          });
          (function next() {
            if (t !== my || !pending.length) { lsSet('ztWcaNames', names); return; }
            var batch = pending.splice(0, 8);
            Promise.all(batch.map(function (b) { return get(WCA + '/persons/' + b[0]).then(function (p) { names[b[0]] = p.person.name; b[1].find('.zw-nm').text(p.person.name); b[1].find('.zw-grow').append($('<span class="zw-sm"></span>').text(b[0])); }).catch(function () {}); })).then(next);
          })();
          list.append($('<p class="zw-note"></p>').text('Data: unofficial WCA public API, updated once a day.'));
        }).catch(function (e) { if (t === my) err(list, offline(e), go); });
      }
      go();
    }
    setView('results');
    return { stop: stopTimer };
  };
})();
