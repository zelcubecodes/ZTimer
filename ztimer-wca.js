/* ZTimer Web: the WCA page, laid out like the app's.
   Top bar: Competitors | Competitions | Live, then two buttons: world records and rankings.
   Data comes from the WCA website API, WCA Live and the unofficial WCA static API (same as the app). */
(function () {
  'use strict';
  var WCA = 'https://www.worldcubeassociation.org/api/v0', LIVE = 'https://live.worldcubeassociation.org/api',
    RAW = 'https://raw.githubusercontent.com/robiningelbrecht/wca-rest-api/refs/heads/v1';
  var EVENTS = [['333', '3x3x3'], ['222', '2x2x2'], ['444', '4x4x4'], ['555', '5x5x5'], ['666', '6x6x6'], ['777', '7x7x7'], ['333bf', '3x3x3 Blindfolded'], ['333fm', '3x3x3 Fewest Moves'],
    ['333oh', '3x3x3 One-Handed'], ['clock', 'Clock'], ['minx', 'Megaminx'], ['pyram', 'Pyraminx'], ['skewb', 'Skewb'], ['sq1', 'Square-1'], ['444bf', '4x4x4 Blindfolded'], ['555bf', '5x5x5 Blindfolded'], ['333mbf', '3x3x3 Multi-Blind']];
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


  /* ---- worked out from a person's results: PR streak, Top %, progress graph ---- */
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
  function streakOf(comps) {
    var cur = 0, i = comps.length - 1, pbs = 0, best = 0, run = 0;
    while (i >= 0 && comps[i].pbs > 0) { cur++; pbs += comps[i].pbs; i--; }
    comps.forEach(function (c) { run = c.pbs > 0 ? run + 1 : 0; if (run > best) best = run; });
    return { cur: cur, best: best, pbs: pbs, first: cur ? comps[comps.length - cur].id : null, last: cur ? comps[comps.length - 1].id : null };
  }
  function compDates(cid) {
    var m = ls('ztWcaDates', {}); if (m[cid]) return Promise.resolve(m[cid]);
    return get(WCA + '/competitions/' + encodeURIComponent(cid)).then(function (c) { var d = ls('ztWcaDates', {}); d[cid] = [c.start_date, c.end_date || c.start_date]; lsSet('ztWcaDates', d); return d[cid]; });
  }
  function drawStreak(box, comps) {
    if (!comps.length) return;
    var s = streakOf(comps), card = $('<div class="zw-card zw-streak"></div>').appendTo(box);
    card.append($('<span class="zw-kick"></span>').text('Personal record streak'));
    if (!s.cur) {
      card.append($('<div class="zw-big"></div>').text('No streak right now'), $('<span class="zw-sm"></span>').text('The latest competition set no new personal bests. Longest streak: ' + s.best + (s.best === 1 ? ' comp' : ' comps')));
      return;
    }
    card.append($('<div class="zw-big"></div>').append($('<b></b>').text(s.cur), document.createTextNode(s.cur === 1 ? ' comp, all PBs' : ' comps, all PBs')));
    var sub = $('<span class="zw-sm"></span>').text(s.pbs + ' personal best' + (s.pbs === 1 ? '' : 's') + (s.best > s.cur ? '  \u00B7  longest ' + s.best + ' comps' : '')).appendTo(card);
    Promise.all([compDates(s.first), compDates(s.last)]).then(function (d) {
      var a = d[0][0], b = d[1][1], wk = Math.max(1, Math.round((new Date(b + 'T12:00:00') - new Date(a + 'T12:00:00')) / 6048e5));
      sub.text((monYear(a) === monYear(b) ? monYear(a) : monYear(a) + ' \u2013 ' + monYear(b)) + '  \u00B7  ' + s.pbs + ' personal best' + (s.pbs === 1 ? '' : 's') + '  \u00B7  ' + wk + ' week' + (wk === 1 ? '' : 's'));
    }).catch(function () {});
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
        t.append($('<div class="zw-ptr"></div>').append(nm, $('<b></b>').text((p.cs ? fmt(p.cs, st.ev, false) : '-') + (p.ns ? ' \u2605' : '')), noAvg ? '' : $('<b></b>').text((p.ca ? fmt(p.ca, st.ev, true) : '-') + (p.na ? ' \u2605' : ''))));
      });
      area.append($('<p class="zw-sm" style="color:var(--zt-ink)"></p>').text('\u2605 = a new personal best at that competition'));
    }
    function graph(pts, noAvg) {
      var n = pts.length, full = n - 1, W = 640, H = 250, L = 56, Rr = 14, T = 14, B = 28, pw = W - L - Rr, ph = H - T - B;
      if (!st.span || st.span > full) { st.span = full; st.start = 0; }
      var leg = $('<div class="zw-leg"></div>').appendTo(area).append($('<span class="zw-l1"></span>').text('Single'), noAvg ? '' : $('<span class="zw-l2"></span>').text('Average'), $('<span class="zw-sm"></span>').text('\u2605 new personal best'));
      var chart = $('<div class="zw-chart"></div>').appendTo(area), tools = $('<div class="zw-pills"></div>').appendTo(area), tip = $('<div class="zw-tip"></div>').appendTo(area);
      function clamp() { st.span = Math.max(Math.min(3, full), Math.min(full, st.span)); st.start = Math.max(0, Math.min(full - st.span, st.start)); }
      function zoomed() { return st.span < full - 0.01; }
      function zoomAt(frac, f) { var at = st.start + frac * st.span; st.span *= f; clamp(); st.start = at - frac * st.span; clamp(); paint(); }
      [['+', function () { zoomAt(0.5, 0.6); }], ['\u2212', function () { zoomAt(0.5, 1.6); }], ['Reset zoom', function () { st.start = 0; st.span = full; paint(); }]].forEach(function (b) { $('<button class="zw-pill"></button>').text(b[0]).on('click', b[1]).appendTo(tools); });
      function showTip() {
        if (st.sel < 0) { tip.text('Tap or click a point to see that competition. Pinch, scroll or use + and \u2212 to zoom, drag to move.'); return; }
        var p = pts[st.sel]; tip.empty();
        var head = $('<b></b>').text(p.id).appendTo(tip); compMeta(p.id, function (m) { if (m && st.sel >= 0 && pts[st.sel] === p) head.text(m.n + (m.s ? '  \u00B7  ' + m.s : '')); });
        tip.append($('<div></div>').text('Single: ' + (p.cs ? fmt(p.cs, st.ev, false) : '-') + (p.ns ? '  \u2605 new PB' : '')));
        if (!noAvg) tip.append($('<div></div>').text('Average: ' + (p.ca ? fmt(p.ca, st.ev, true) : '-') + (p.na ? '  \u2605 new PB' : '')));
        tip.append($('<div class="zw-sm"></div>').text('Best so far: ' + (p.s ? fmt(p.s, st.ev, false) : '-') + (noAvg ? '' : '   \u00B7   average ' + (p.a ? fmt(p.a, st.ev, true) : '-'))));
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
          if (p.s) g += p.ns ? '<polygon points="' + starPts(x, Y(p.s), 6.5) + '" class="zw-ps"/>' : '<circle cx="' + x.toFixed(1) + '" cy="' + Y(p.s).toFixed(1) + '" r="2.6" class="zw-pd"/>';
          if (!noAvg && p.a) g += p.na ? '<polygon points="' + starPts(x, Y(p.a), 5.5) + '" class="zw-pa"/>' : '<circle cx="' + x.toFixed(1) + '" cy="' + Y(p.a).toFixed(1) + '" r="2.2" class="zw-pad"/>';
        });
        if (st.sel >= 0) { var sp = pts[st.sel], sx = X(st.sel); g += '<line x1="' + sx.toFixed(1) + '" x2="' + sx.toFixed(1) + '" y1="' + T + '" y2="' + (T + ph) + '" class="zw-cross"/>'; if (sp.s) g += '<circle cx="' + sx.toFixed(1) + '" cy="' + Y(sp.s).toFixed(1) + '" r="5" class="zw-sel1"/>'; if (!noAvg && sp.a) g += '<circle cx="' + sx.toFixed(1) + '" cy="' + Y(sp.a).toFixed(1) + '" r="5" class="zw-sel2"/>'; }
        g += '</g>';
        chart.html(g + '</svg>').css('touch-action', zoomed() ? 'none' : 'pan-y');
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

  /* upcoming competitions a competitor is registered for. The WCA has no public list of that, so the next competitions in their country are checked one by one. */
  function drawUpcoming(box, wcaId, iso, openFn) {
    if (!wcaId || !iso || iso.length !== 2) return;
    var card = $('<div class="zw-card zw-up"></div>').appendTo(box), list = $('<div></div>').appendTo(card), found = [];
    card.prepend($('<span class="zw-kick"></span>').text('Upcoming competitions'));
    var msg = $('<p class="zw-sm" style="color:var(--zt-ink)"></p>').text('Checking registrations\u2026').appendTo(list);
    var today = iso8(new Date()), reg = ls('ztWcaReg', {});
    function show(done, i, total) {
      list.empty();
      found.forEach(function (c) {
        var fl = $('<span class="zw-fl"></span>').append(flagEl(c.country_iso2 || iso));
        list.append($('<div class="zw-uprow"></div>').append(fl, $('<div class="zw-grow"></div>').append($('<b></b>').text(c.name), $('<span class="zw-sm"></span>').text(dates(c.start_date, c.end_date))))
          .on('click', function () { openFn({ id: c.id, wcaId: c.id, name: c.name, startDate: c.start_date, endDate: c.end_date, iso: c.country_iso2 || iso }); }));
      });
      if (!found.length) list.append($('<p class="zw-sm" style="color:var(--zt-ink)"></p>').text(done ? 'Not registered for any upcoming competition in ' + regionName(iso) + ' (the next ' + total + ' were checked).' : 'Checking registrations\u2026 ' + i + ' of ' + total));
      else if (!done) list.append($('<p class="zw-sm" style="color:var(--zt-ink)"></p>').text('Still checking\u2026 ' + i + ' of ' + total));
    }
    get(WCA + '/competitions?country_iso2=' + encodeURIComponent(iso.toUpperCase()) + '&start=' + today + '&sort=start_date').then(function (arr) {
      var comps = (Array.isArray(arr) ? arr : []).slice(0, 30), i = 0;
      function next() {
        if (!card.closest('body').length) return;
        if (i >= comps.length) { show(true, i, comps.length); return; }
        var c = comps[i], key = wcaId + '|' + c.id, hit = reg[key];
        function done(r) { reg[key] = r ? 1 : 0; if (r) found.push(c); i++; show(i >= comps.length, i, comps.length); next(); }
        if (hit !== undefined && reg[key + '|t'] > Date.now() - 18e5) { done(hit); return; }
        get(WCA + '/competitions/' + encodeURIComponent(c.id) + '/wcif/public').then(function (w) {
          var r = (w.persons || []).some(function (p) { return String(p.wcaId).toUpperCase() === wcaId.toUpperCase() && p.registration && p.registration.status === 'accepted'; });
          reg[key + '|t'] = Date.now(); lsSet('ztWcaReg', reg); done(r);
        }).catch(function () { done(false); });
      }
      next();
    }).catch(function () { list.empty().append($('<p class="zw-sm" style="color:var(--zt-ink)"></p>').text('Could not check upcoming competitions.')); });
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
    function profile(id) {
      stopTimer(); main.empty().append(back('Competitors', function () { setView('results'); }));
      var box = $('<div></div>').appendTo(main).append(sk('profile'));
      Promise.all([get(WCA + '/persons/' + id), get(WCA + '/persons/' + id + '/results')]).then(function (r) {
        var P = r[0], R = r[1], person = P.person || {}, s = saved().filter(function (x) { return x.id !== id; });
        s.unshift({ id: id, name: person.name, iso: person.country_iso2 }); lsSet('ztWcaSaved', s.slice(0, 20));
        box.empty();
        var med = P.medals || {}, rec = P.records || {}, comps = walkComps(R);
        box.append($('<div class="zw-card zw-prof"></div>').append($('<span class="zw-flb"></span>').append(flagEl(person.country_iso2, true)),
          $('<div></div>').append($('<h3></h3>').text(person.name), $('<span class="zw-sm"></span>').text(id + '  \u00B7  ' + (person.country_iso2 || '')),
            $('<span class="zw-sm"></span>').text((P.competition_count || 0) + ' competitions  \u00B7  ' + (med.gold || 0) + ' gold, ' + (med.silver || 0) + ' silver, ' + (med.bronze || 0) + ' bronze'),
            (rec.world_record_count ? $('<span class="zw-sm"></span>').text(rec.world_record_count + ' world records') : ''))));
        var sBox = $('<div></div>').appendTo(box), tBox = $('<div></div>').appendTo(box);
        drawStreak(sBox, comps); drawTop(tBox, person, P.personal_records || {});
        /* personal records */
        var pr = P.personal_records || {}, tbl = $('<div class="zw-card zw-pr"></div>').append($('<h4 class="zw-h"></h4>').text('Personal records'));
        tbl.append($('<div class="zw-prr zw-prh"></div>').append('<span></span>', $('<span></span>').text('Single'), $('<span></span>').text('Average')));
        EVENTS.forEach(function (e) {
          var x = pr[e[0]]; if (!x) return;
          function cell(o, avg) { return o ? $('<span></span>').append($('<b></b>').text(fmt(o.best, e[0], avg)), $('<em></em>').text(rankTxt(o))) : $('<span>-</span>'); }
          tbl.append($('<div class="zw-prr"></div>').append($('<span class="zw-pe"></span>').append($('<span class="zpi zpi-ev-' + e[0] + ' zev"></span>'), document.createTextNode(' ' + e[1])), cell(x.single, false), cell(x.average, true)));
        });
        box.append(tbl);
        drawProgress($('<div></div>').appendTo(box), comps);
        drawUpcoming($('<div></div>').appendTo(box), id, person.country_iso2, function (c) { sub = c; setView('comps', c); });
        /* previous results, newest competition first */
        var by = {}, order = [];
        R.forEach(function (x) { if (!by[x.competition_id]) { by[x.competition_id] = []; order.push(x.competition_id); } by[x.competition_id].push(x); });
        var hist = $('<div></div>').appendTo(box), shown = 8;
        function drawHist() {
          hist.empty().append($('<h4 class="zw-h"></h4>').text('Previous results'));
          order.slice(0, shown).forEach(function (cid) {
            var c = $('<div class="zw-card"></div>').append($('<b class="zw-cn"></b>').text(cid.replace(/(\d{4})$/, ' $1')));
            by[cid].forEach(function (x) {
              c.append($('<div class="zw-hr"></div>').append($('<span class="zw-pe"></span>').append($('<span class="zpi zpi-ev-' + x.event_id + ' zev"></span>'), document.createTextNode(' ' + (EVN[x.event_id] || x.event_id))),
                $('<span class="zw-sm"></span>').text((x.pos > 0 ? '#' + x.pos : '') + (x.round_type_id === 'f' || x.round_type_id === 'c' ? '' : ' ' + x.round_type_id)),
                $('<span class="zw-grow"></span>'), $('<b></b>').text(fmt(x.best, x.event_id, false)), $('<b></b>').text(x.average > 0 || x.average < 0 ? fmt(x.average, x.event_id, true) : '')));
              if (x.attempts && x.attempts.length) c.append($('<div class="zw-att"></div>').text(x.attempts.map(function (a) { return fmt(a, x.event_id, false); }).join('  ')));
            });
            hist.append(c);
          });
          if (order.length > shown) hist.append($('<button class="zw-btn"></button>').text('Show more').on('click', function () { shown += 8; drawHist(); }));
        }
        drawHist();
      }).catch(function (e) { box.empty(); err(box, offline(e), function () { profile(id); }); });
    }
    function rankTxt(o) { return 'WR ' + (o.world_rank || '-') + (o.continent_rank ? '  CR ' + o.continent_rank : '') + (o.country_rank ? '  NR ' + o.country_rank : ''); }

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
