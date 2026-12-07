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
  var V1 = 'https://www.worldcubeassociation.org/api/v1', WCA_SITE = 'https://www.worldcubeassociation.org';
  /* small line icons (Lucide style) for the competition menu */
  var SVGI = {
    info: '<circle cx="12" cy="12" r="10"/><path d="M12 16v-4M12 8h.01"/>',
    register: '<rect x="8" y="2" width="8" height="4" rx="1"/><path d="M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2"/><path d="m9 14 2 2 4-4"/>',
    users: '<path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="M22 21v-2a4 4 0 0 0-3-3.87M16 3.13a4 4 0 0 1 0 7.75"/>',
    events: '<path d="M21 8 12 3 3 8v8l9 5 9-5V8Z"/><path d="m3 8 9 5 9-5M12 13v8"/>',
    calendar: '<rect x="3" y="4" width="18" height="18" rx="2"/><path d="M16 2v4M8 2v4M3 10h18"/>',
    live: '<circle cx="12" cy="12" r="2"/><path d="M16.24 7.76a6 6 0 0 1 0 8.49m-8.48-.01a6 6 0 0 1 0-8.49m11.31-2.82a10 10 0 0 1 0 14.14m-14.14 0a10 10 0 0 1 0-14.14"/>',
    trophy: '<path d="M6 9H4.5a2.5 2.5 0 0 1 0-5H6M18 9h1.5a2.5 2.5 0 0 0 0-5H18M4 22h16M10 14.66V17c0 .55-.47.98-.97 1.21C7.85 18.75 7 20.24 7 22M14 14.66V17c0 .55.47.98.97 1.21C16.15 18.75 17 20.24 17 22M18 2H6v7a6 6 0 0 0 12 0V2Z"/>',
    list: '<path d="M8 6h13M8 12h13M8 18h13M3 6h.01M3 12h.01M3 18h.01"/>',
    shuffle: '<path d="M16 3h5v5M4 20 21 3M21 16v5h-5M15 15l6 6M4 4l5 5"/>',
    external: '<path d="M15 3h6v6M10 14 21 3M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6"/>'
  };
  function svgIcon(n) { return $('<span class="zw-mi" aria-hidden="true"></span>').html('<svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">' + (SVGI[n] || '') + '</svg>'); }
  function evIcon(id) { return $('<span class="zpi zpi-ev-' + id + ' zev"></span>'); }
  function escH(s) { return String(s == null ? '' : s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'); }
  /* a small, safe reader for the Markdown organisers write on the WCA: paragraphs, lists, bold, italic, links (only http/https) */
  function miniMd(src) {
    function inline(t) {
      t = escH(t);
      t = t.replace(/\[([^\]]+)\]\((https?:\/\/[^\s)]+)\)/g, function (m, a, u) { return '<a href="' + u + '" target="_blank" rel="noopener noreferrer">' + a + '</a>'; });
      t = t.replace(/(^|[\s(])(https?:\/\/[^\s<)]+)/g, function (m, p, u) { return p + '<a href="' + u + '" target="_blank" rel="noopener noreferrer">' + u + '</a>'; });
      t = t.replace(/\*\*([^*]+)\*\*/g, '<b>$1</b>').replace(/(^|[^*])\*([^*\s][^*]*)\*/g, '$1<i>$2</i>');
      return t;
    }
    var out = [], inList = false, para = [];
    function flushP() { if (para.length) { out.push('<p>' + para.join('<br>') + '</p>'); para = []; } }
    String(src || '').replace(/\r/g, '').split('\n').forEach(function (ln) {
      var m = /^\s*[-*+]\s+(.*)$/.exec(ln), h = /^\s*#{1,6}\s+(.*)$/.exec(ln);
      if (m) { flushP(); if (!inList) { out.push('<ul>'); inList = true; } out.push('<li>' + inline(m[1]) + '</li>'); return; }
      if (inList) { out.push('</ul>'); inList = false; }
      if (h) { flushP(); out.push('<p><b>' + inline(h[1]) + '</b></p>'); return; }
      if (!ln.trim()) { flushP(); return; }
      para.push(inline(ln.trim()));
    });
    flushP(); if (inList) out.push('</ul>');
    return out.join('');
  }
  /* the ZTimer Supabase project: a call to one of its functions (the same project the sync uses) */
  function sbRpc(fn, body) {
    var cf = window.ZT_SYNC_CONFIG || {};
    if (!cf.url || !cf.key) return Promise.reject(new Error('not set up'));
    return fetch(String(cf.url).replace(/\/+$/, '') + '/rest/v1/rpc/' + fn, { method: 'POST', headers: { 'Content-Type': 'application/json', apikey: cf.key, Authorization: 'Bearer ' + cf.key }, body: JSON.stringify(body) })
      .then(function (r) { if (!r.ok) throw new Error('HTTP ' + r.status); return r.json(); });
  }
  function agoTxt(ts) {
    var m = Math.round((Date.now() - Date.parse(ts)) / 6e4); if (!(m >= 0)) return '';
    return m < 2 ? 'just now' : m < 90 ? m + ' minutes ago' : m < 2880 ? Math.round(m / 60) + ' hours ago' : Math.round(m / 1440) + ' days ago';
  }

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
  /* mode (optional): 'graph' or 'table' fixes the view (used by the Graph and Table tabs of Previous results); without it the card has its own Graph / Table switch */
  function drawProgress(box, comps, mode) {
    var have = {}; comps.forEach(function (c) { c.ev.forEach(function (r) { if (r.hs || r.ha) have[r.ev] = 1; }); });
    var evs = EVENTS.filter(function (e) { return have[e[0]] && e[0] !== '333mbf'; });
    if (!evs.length) { if (mode) box.append($('<p class="zw-note"></p>').text('No results to show yet.')); return; }
    var st = { ev: have['333'] ? '333' : evs[0][0], table: mode === 'table', sel: -1, start: 0, span: 1 }, card = $('<div class="zw-card zw-prog"></div>').appendTo(box);
    card.append($('<span class="zw-kick"></span>').text('Past results'));
    var pe = $('<div class="zw-pills zw-evs"></div>').appendTo(card), pm = $('<div class="zw-pills"></div>').appendTo(card), area = $('<div></div>').appendTo(card);
    function pointsOf() { var out = []; comps.forEach(function (c) { c.ev.forEach(function (r) { if (r.ev === st.ev && (r.hs || r.ha)) out.push({ id: c.id, s: r.s, a: r.a, cs: r.cs, ca: r.ca, ns: r.ns, na: r.na }); }); }); return out; }
    function render() {
      pe.empty(); pm.empty(); area.empty();
      evs.forEach(function (e) { $('<button class="zw-ev"></button>').append($('<span class="zpi zpi-ev-' + e[0] + ' zev"></span>')).toggleClass('on', e[0] === st.ev).attr('title', e[1]).on('click', function () { st.ev = e[0]; st.sel = -1; st.start = 0; st.span = 0; render(); }).appendTo(pe); });
      if (!mode) ['Graph', 'Table'].forEach(function (n, i) { $('<button class="zw-pill"></button>').text(n).toggleClass('on', (i === 1) === st.table).on('click', function () { st.table = i === 1; render(); }).appendTo(pm); });
      var pts = pointsOf(), noAvg = st.ev === '333fm';
      if (st.table) return table(pts, noAvg);
      if (pts.length < 2) { area.append($('<p class="zw-note" style="color:var(--zt-ink)"></p>').text('Not enough data to show a graph for this event. It needs results from at least two competitions.')); return; }
      graph(pts, noAvg);
    }
    function nameCell(el, cid) { el.text(cid); compMeta(cid, function (m) { if (m && m.n) el.text(m.n); }); }
    function table(pts, noAvg) {
      if (!pts.length) { area.append($('<p class="zw-note" style="color:var(--zt-ink)"></p>').text('No results in this event yet.')); return; }
      var t = $('<div class="zw-ht"></div>').appendTo($('<div class="zw-hscroll"></div>').appendTo(area));
      function hc(cls, txt) { return $('<span class="zw-hc ' + cls + '"></span>').text(txt); }
      t.append($('<div class="zw-hl zw-hh"></div>').append(hc('zw-hcomp', 'Competition'), hc('zw-hs', 'Single'), noAvg ? '' : hc('zw-hs', 'Average')));
      pts.slice().reverse().forEach(function (p, i) {
        var nm = $('<span class="zw-hc zw-hcomp"></span>'); nameCell(nm, p.id);
        t.append($('<div class="zw-hl' + (i % 2 ? ' zw-ha' : '') + '"></div>').append(nm,
          $('<span class="zw-hc zw-hs"></span>').append(p.cs ? rv(fmt(p.cs, st.ev, false), null, !!p.ns) : '-'),
          noAvg ? '' : $('<span class="zw-hc zw-hs"></span>').append(p.ca ? rv(fmt(p.ca, st.ev, true), null, !!p.na) : '-')));
      });
      area.append($('<p class="zw-sm" style="color:var(--zt-ink)"></p>').text('PB = a new personal best at that competition'));
    }
    function graph(pts, noAvg) {
      var n = pts.length, full = n - 1, W = 640, H = 250, L = 56, Rr = 14, T = 14, B = 28, pw = W - L - Rr, ph = H - T - B;
      if (!st.span || st.span > full) { st.span = full; st.start = 0; }
      var leg = $('<div class="zw-leg"></div>').appendTo(area).append($('<span class="zw-l1"></span>').text('Single'), noAvg ? '' : $('<span class="zw-l2"></span>').text('Average'));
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
        var lo = Infinity, hi = 0; pts.forEach(function (p, i) { if (i < st.start - 1.01 || i > st.start + st.span + 1.01) return; if (p.cs) { lo = Math.min(lo, p.cs); hi = Math.max(hi, p.cs); } if (!noAvg && p.ca) { lo = Math.min(lo, p.ca); hi = Math.max(hi, p.ca); } });
        if (lo === Infinity) { lo = 0; hi = 1; } if (hi === lo) { hi += 1; lo -= 1; } var pd = (hi - lo) * 0.12; lo -= pd; hi += pd;
        function Y(v) { return T + (hi - v) / (hi - lo) * ph; }
        var g = '<svg viewBox="0 0 ' + W + ' ' + H + '" class="zw-svg" role="img" aria-label="Progress"><defs><clipPath id="zwcp"><rect x="' + (L - 6) + '" y="' + (T - 8) + '" width="' + (pw + 14) + '" height="' + (ph + 14) + '"/></clipPath></defs>';
        for (var k = 0; k <= 4; k++) { var v = lo + (hi - lo) * k / 4, y = Y(v); g += '<line x1="' + L + '" x2="' + (W - Rr) + '" y1="' + y.toFixed(1) + '" y2="' + y.toFixed(1) + '" class="zw-gl"/><text x="' + (L - 6) + '" y="' + (y + 4).toFixed(1) + '" text-anchor="end" class="zw-gt">' + fmt(Math.round(v), st.ev, false) + '</text>'; }
        var lastYear = 0, shownX = -99;
        pts.forEach(function (p, i) { var x = X(i); if (x < L - 1 || x > W - Rr + 1) return; var yr = compYear(p.id); if (yr && yr !== lastYear) { lastYear = yr; if (x - shownX > 44) { shownX = x; g += '<text x="' + x.toFixed(1) + '" y="' + (H - 8) + '" text-anchor="middle" class="zw-gt">' + yr + '</text>'; } } });
        g += '<g clip-path="url(#zwcp)">';
        function line(key, cls) { var xs = [], ys = []; pts.forEach(function (p, i) { if (p[key]) { xs.push(X(i)); ys.push(Y(p[key])); } }); if (xs.length < 2) return ''; return '<path d="' + smoothPath(xs, ys) + '" class="' + cls + '"/>'; }
        if (!noAvg) g += line('ca', 'zw-la'); g += line('cs', 'zw-ls');
        pts.forEach(function (p, i) {
          var x = X(i); if (x < L - 12 || x > W - Rr + 12) return;
          if (p.cs) g += p.ns ? pbMark(x, Y(p.cs), 'zw-ps') : '<circle cx="' + x.toFixed(1) + '" cy="' + Y(p.cs).toFixed(1) + '" r="2.6" class="zw-pd"/>';
          if (!noAvg && p.ca) g += p.na ? pbMark(x, Y(p.ca), 'zw-pa') : '<circle cx="' + x.toFixed(1) + '" cy="' + Y(p.ca).toFixed(1) + '" r="2.2" class="zw-pad"/>';
        });
        if (st.sel >= 0) { var sp = pts[st.sel], sx = X(st.sel); g += '<line x1="' + sx.toFixed(1) + '" x2="' + sx.toFixed(1) + '" y1="' + T + '" y2="' + (T + ph) + '" class="zw-cross"/>'; if (sp.cs) g += '<circle cx="' + sx.toFixed(1) + '" cy="' + Y(sp.cs).toFixed(1) + '" r="5" class="zw-sel1"/>'; if (!noAvg && sp.ca) g += '<circle cx="' + sx.toFixed(1) + '" cy="' + Y(sp.ca).toFixed(1) + '" r="5" class="zw-sel2"/>'; }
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
  /* more of what the WCA knows about a person: the v1 profile (profile picture, championship podiums) and the competitions with places */
  var V1C = {}, CMC = {};
  function v1Person(id) { return V1C[id] || (V1C[id] = get(V1 + '/persons/' + id).catch(function () { delete V1C[id]; return null; })); }
  function personComps(id) { return CMC[id] || (CMC[id] = get(WCA + '/persons/' + id + '/competitions').catch(function () { delete CMC[id]; return null; })); }
  /* ---- competitor pictures ----
     The WCA gives a picture as person.avatar { url, thumb_url, is_default } (v0 profile, v1 profile, user and search lists).
     A round chip with the competitor's initials is drawn first; a picture is only put on top once the browser has really loaded it,
     so a picture that is missing, blocked or still loading can never leave an empty box. */
  var AVMAP = ls('ztWcaAv', {}) || {};
  function avSave(id, u) { AVMAP[id] = u; var k = Object.keys(AVMAP); if (k.length > 200) delete AVMAP[k[0]]; lsSet('ztWcaAv', AVMAP); }
  function avFix(u) { u = String(u || '').trim(); if (!u) return ''; if (u.indexOf('//') === 0) return 'https:' + u; if (u.charAt(0) === '/') return WCA_SITE + u; return u.replace(/^http:/, 'https:'); }
  function avUrls(a) { var out = []; if (a && !a.is_default) [a.thumb_url, a.url].forEach(function (u) { u = avFix(u); if (u && out.indexOf(u) < 0) out.push(u); }); return out; }
  function initials(n) { var p = String(n || '?').replace(/\(.*?\)/g, '').trim().split(/\s+/); return ((p[0] || '?').charAt(0) + (p.length > 1 ? p[p.length - 1].charAt(0) : '')).toUpperCase(); }
  function avLoad(url, ok, fail) {
    var im = new Image(); im.referrerPolicy = 'no-referrer'; im.alt = ''; im.className = 'zw-avp';
    im.onload = function () { if (im.naturalWidth > 1) ok(im); else fail(); }; im.onerror = fail; im.src = url;
  }
  function avChip(url, name, size, cls) {
    var el = $('<span class="zw-avc ' + (cls || '') + '"></span>').css({ width: size, height: size, fontSize: Math.round(size * 0.38) }).append($('<span class="zw-avi"></span>').text(initials(name)));
    url = avFix(url); if (url) avLoad(url, function (im) { el.append(im); }, function () {});
    return el;
  }
  function avatarBox(host, person, id, size) {
    var chip = avChip(null, person.name || id, size || 88, 'zw-avbig').appendTo(host), queue = [], tried = {}, busy = false, got = false;
    function add(a) { avUrls(a).forEach(function (u) { if (!tried[u] && queue.indexOf(u) < 0) queue.push(u); }); }
    function load() {
      if (got || busy) return; var u = queue.shift(); if (!u) return; busy = true; tried[u] = 1;
      avLoad(u, function (im) { busy = false; got = true; chip.append(im); avSave(id, u); }, function () { busy = false; load(); });
    }
    if (AVMAP[id]) { queue.push(AVMAP[id]); tried[AVMAP[id]] = 1; }
    add(person.avatar); load();
    /* more addresses: the v1 profile, then the user profile and the search list (the lists show pictures from there) */
    v1Person(id).then(function (v) { add(v && v.avatar); load(); if (got) return; return get(WCA + '/users/' + id).then(function (d) { add(d && (d.user || d).avatar); }).catch(function () {})
      .then(function () { load(); if (got) return; return get(WCA + '/search/users?persons_table=true&q=' + encodeURIComponent(id)).then(function (d) { var r = (d.result || [])[0]; if (r) add(r.avatar); }).catch(function () {}); }).then(load); });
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
  function drawHistory(box, R, onComp, ctx) {
    var evSet = {}, by = {}, order = []; R.forEach(function (x) { evSet[x.event_id] = 1; if (!by[x.competition_id]) { by[x.competition_id] = 1; order.push(x.competition_id); } });
    var evs = EVENTS.filter(function (e) { return evSet[e[0]]; });
    if (!evs.length) return;
    if (order.length > 1 && compYear(order[0]) < compYear(order[order.length - 1])) order.reverse();   /* newest first */
    var pos = {}; order.forEach(function (c, i) { pos[c] = i; });
    var st = { tab: 'results', ev: evSet['333'] ? '333' : evs[0][0], shown: 15, scope: 'world' }, wrap = $('<div></div>').appendTo(box), pods = null, curTb = null;
    function hasPods() { return pods && Object.keys(pods).some(function (k) { return (pods[k] || []).length; }); }
    function tabsInto(tb) { tb.empty(); var T = [['results', 'Results'], ['comps', 'Competitions'], ['records', 'Records']]; if (hasPods()) T.push(['podiums', 'Championship Podiums']); T.push(['graph', 'Graph'], ['table', 'Table']); T.push(['map', 'Map']); T.forEach(function (t) { $('<button class="zw-wtab"></button>').text(t[1]).toggleClass('on', st.tab === t[0]).on('click', function () { st.tab = t[0]; st.shown = 15; draw(); }).appendTo(tb); }); }
    if (ctx && ctx.id) v1Person(ctx.id).then(function (v) { pods = v && v.championship_podium_results; if (hasPods() && curTb && curTb.closest('body').length) tabsInto(curTb); });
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
      var tb = $('<div class="zw-wtabs"></div>').appendTo(wrap); curTb = tb; tabsInto(tb);
      if (st.tab === 'podiums' && hasPods()) { drawChampPodiums(wrap, pods, onComp); return; }
      if (st.tab === 'graph' || st.tab === 'table') { drawProgress(wrap, walkComps(R), st.tab); return; }   /* the same graph and table as Past results, from the same results */
      if (st.tab === 'map' && ctx && ctx.id) { drawMap(wrap, ctx.id, onComp); return; }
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

  /* ---- Championship Podiums: the WCA's tab, from the WCA v1 profile (world, continental, Greater China, national) ---- */
  function drawChampPodiums(host, pods, onComp) {
    var LV = [['world', 'World Championship Podiums'], ['continental', 'Continental Championship Podiums'], ['greater_china', 'Greater China Championship Podiums'], ['national', 'National Championship Podiums']], any = false;
    LV.forEach(function (l) {
      var rs = (pods && pods[l[0]]) || []; if (!rs.length) return; any = true;
      host.append($('<h4 class="zw-h"></h4>').text(l[1]));
      var order = [], by = {}; rs.forEach(function (x) { if (!by[x.competition_id]) { by[x.competition_id] = []; order.push(x.competition_id); } by[x.competition_id].push(x); });
      var card = $('<div class="zw-card zw-htab"></div>').appendTo(host), t = $('<div class="zw-ht"></div>').appendTo($('<div class="zw-hscroll"></div>').appendTo(card));
      function line(cls, cells) { var r = $('<div class="zw-hl ' + cls + '"></div>'); cells.forEach(function (c) { r.append(c); }); return r; }
      function cell(cls, txt) { return $('<span class="zw-hc ' + cls + '"></span>').text(txt == null ? '' : txt); }
      function res(value, tag) { var c = $('<span class="zw-hc zw-hs"></span>'); return value ? c.append(rv(value, tag, false)) : c; }
      t.append(line('zw-hh', [cell('zw-hcomp', 'Event'), cell('zw-hplace', 'Place'), cell('zw-hs', 'Single'), cell('zw-hs', 'Average'), cell('zw-hsolves', 'Solves')]));
      order.forEach(function (cid) {
        var nm = by[cid][0].competition_short_name || plainName(cid);
        t.append($('<div class="zw-hl zw-hcompline"></div>').append($('<a class="zw-clink" role="button" tabindex="0"></a>').text(nm).on('click keydown', function (e) { if (e.type === 'keydown' && e.which !== 13) return; onComp(cid); })));
        by[cid].forEach(function (x, i) {
          var ev = x.event_id, at = x.attempts || [x.value1, x.value2, x.value3, x.value4, x.value5].filter(function (v) { return v != null; });
          t.append(line(i % 2 ? 'zw-ha' : '', [$('<span class="zw-hc zw-hcomp"></span>').append(evIcon(ev), document.createTextNode(' ' + (EVN[ev] || ev))), cell('zw-hplace', x.pos > 0 ? x.pos : ''),
            res(x.best ? fmt(x.best, ev, false) : '', x.regional_single_record), res(x.average ? fmt(x.average, ev, true) : '', x.regional_average_record), cell('zw-hsolves', solvesText(at, ev))]));
        });
      });
    });
    if (!any) host.append($('<p class="zw-note"></p>').text('No championship podiums.'));
  }

  /* ---- Map: every competition the person has been to, pinned on a map like the WCA site (MapLibre + OpenFreeMap) ---- */
  var MAPLIB = null;
  function loadMapLib() {
    if (window.maplibregl) return Promise.resolve(window.maplibregl);
    if (MAPLIB) return MAPLIB;
    return (MAPLIB = new Promise(function (ok, bad) {
      var css = document.createElement('link'); css.rel = 'stylesheet'; css.href = 'https://cdn.jsdelivr.net/npm/maplibre-gl@4.7.1/dist/maplibre-gl.css'; document.head.appendChild(css);
      var s = document.createElement('script'); s.src = 'https://cdn.jsdelivr.net/npm/maplibre-gl@4.7.1/dist/maplibre-gl.js';
      s.onload = function () { window.maplibregl ? ok(window.maplibregl) : bad(new Error('map library')); }; s.onerror = function () { MAPLIB = null; bad(new Error('map library')); };
      document.head.appendChild(s);
    }));
  }
  function pinSvg(color) { return '<svg xmlns="http://www.w3.org/2000/svg" width="30" height="30" viewBox="0 0 24 24"><path fill="' + color + '" stroke="#fff" stroke-width="0.75" fill-rule="evenodd" d="M20 10c0 4.993-5.539 10.193-7.399 11.799a1 1 0 0 1-1.202 0C9.539 20.193 4 14.993 4 10a8 8 0 0 1 16 0Zm-5 0a3 3 0 1 0-6 0 3 3 0 0 0 6 0Z"/></svg>'; }
  function drawMap(host, id, onComp) {
    var box = $('<div class="zw-card zw-mapcard"></div>').appendTo(host), mapEl = $('<div class="zw-map"></div>').appendTo(box).append(sk('list'));
    var note = $('<p class="zw-sm" style="margin:8px 2px 0"></p>').appendTo(box);
    Promise.all([personComps(id), loadMapLib()]).then(function (r) {
      var list = (r[0] || []).filter(function (c) { return isFinite(c.latitude_degrees) && isFinite(c.longitude_degrees) && !/multiple/i.test(c.city || ''); }).slice(0, 500), L = r[1];
      if (!host.closest('body').length) return;
      mapEl.empty();
      if (!list.length) { mapEl.removeClass('zw-map').append($('<p class="zw-note"></p>').text('No competitions to show on the map.')); return; }
      var map = new L.Map({ container: mapEl[0], style: 'https://tiles.openfreemap.org/styles/bright', center: [list[0].longitude_degrees, list[0].latitude_degrees], zoom: 3 }), bounds = new L.LngLatBounds(), td = iso(new Date());
      map.addControl(new L.NavigationControl({ showCompass: false }), 'top-right');
      list.forEach(function (c) {
        var upcoming = (c.end_date || c.start_date) >= td, el = document.createElement('div'); el.className = 'zw-pin'; el.innerHTML = pinSvg(upcoming ? '#dc2626' : '#1d4ed8');
        var pop = $('<div class="zw-pop"></div>').append($('<b></b>').text(c.name), $('<span class="zw-sm"></span>').text(dates(c.start_date, c.end_date)), $('<span class="zw-sm"></span>').text(c.city || ''), $('<button class="zw-btn"></button>').text('Open competition').on('click', function () { onComp(c.id); }));
        new L.Marker({ element: el, anchor: 'bottom' }).setLngLat([c.longitude_degrees, c.latitude_degrees]).setPopup(new L.Popup({ offset: 24, closeButton: true }).setDOMContent(pop[0])).addTo(map);
        bounds.extend([c.longitude_degrees, c.latitude_degrees]);
      });
      if (list.length > 1) map.fitBounds(bounds, { padding: 50, maxZoom: 8, duration: 0 }); else map.setZoom(8);
      note.text(list.length + (list.length === 1 ? ' competition' : ' competitions') + '. Blue pins are past competitions, red pins are upcoming. Map by OpenFreeMap and OpenStreetMap contributors.');
    }).catch(function (e) { mapEl.removeClass('zw-map').empty(); err(mapEl, navigator.onLine ? 'Could not load the map.' : 'No internet connection.', function () { box.remove(); drawMap(host, id, onComp); }); });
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
  /* Upcoming competitions a competitor is registered for. A background job (GitHub Actions) reads the public registration lists of every
     upcoming WCA competition, in every country, into the ZTimer database; here that database is simply asked for this WCA ID. */
  function drawUpcoming(box, wcaId, iso, openFn) {
    if (!wcaId) return;
    var card = $('<div class="zw-card zw-up"></div>').appendTo(box), list = $('<div></div>').appendTo(card), foot = $('<p class="zw-sm" style="margin:8px 0 0"></p>').appendTo(card), gen = 0;
    card.prepend($('<span class="zw-kick"></span>').text('Upcoming competitions'));
    function note(t) { return $('<p class="zw-sm" style="color:var(--zt-ink)"></p>').text(t); }
    function run() {
      var my = ++gen; list.empty().append(note('Loading\u2026')); foot.text('');
      sbRpc('zt_wca_upcoming', { p_wca_id: wcaId }).then(function (d) {
        if (my !== gen) return; list.empty();
        var comps = (d && d.comps) || [];
        if (!comps.length) list.append(note(d && d.known === 0 ? 'The registration lists have not been read from the WCA yet. They are filled in by the sync job (run it once from GitHub: Actions \u2192 WCA upcoming registrations sync).' : 'Not registered for any upcoming competition.'));
        comps.forEach(function (c) {
          var where = [c.city, regionName(c.country_iso2)].filter(Boolean).join(', '), evs = $('<div class="zw-upev"></div>');
          (c.event_ids || []).forEach(function (e) { if (EVN[e]) evs.append($('<span class="zw-upe"></span>').attr('title', EVN[e]).append(evIcon(e))); });
          list.append($('<div class="zw-uprow"></div>').append($('<span class="zw-fl"></span>').append(flagEl(c.country_iso2 || iso)),
            $('<div class="zw-grow"></div>').append($('<b></b>').text(c.name), $('<span class="zw-sm"></span>').text(dates(c.start_date, c.end_date) + (where ? '  \u00B7  ' + where : '')), evs))
            .on('click', function () { openFn({ id: c.id, wcaId: c.id, name: c.name, startDate: c.start_date, endDate: c.end_date, iso: c.country_iso2 || iso }); }));
        });
        if (d && d.synced_at) foot.text('Registrations updated ' + agoTxt(d.synced_at) + '.');
        else if (comps.length) foot.text('Registration lists are read from the WCA a few times a day.');
      }).catch(function (e) {
        if (my !== gen) return;
        err(list, !navigator.onLine ? 'No internet connection.' : (e && e.message === 'not set up' ? 'Upcoming competitions are not set up yet.' : e && /HTTP (404|400)/.test(e.message) ? 'The database does not have the upcoming-competitions function yet (run supabase/ztimer_wca_upcoming.sql in Supabase).' : 'Could not load the upcoming competitions.'), run);
      });
    }
    run();
  }
  function iso8(d) { return d.getFullYear() + '-' + ('0' + (d.getMonth() + 1)).slice(-2) + '-' + ('0' + d.getDate()).slice(-2); }

  window.zWcaApp = function (body, ctx) {
    var zs = ctx.zs, icon = ctx.icon, view = 'results', sub = null;
    var root = $('<div class="zw"></div>').appendTo(body);
    var bar = ctx.host ? ctx.host.empty().addClass('zw-bar zw-bar-top') : $('<div class="zw-bar"></div>').appendTo(root), main = $('<div class="zw-main"></div>').appendTo(root);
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
    var lastQ = '', homeTab = 'recent';
    function saved() { return ls('ztWcaSaved', []); }
    /* starred competitors, kept on this device (the app's "star this competitor") */
    function pstars() { return ls('ztWcaPStars', []); }
    function pstarOn(id) { return pstars().some(function (x) { return x.id === id; }); }
    function togglePStar(p) { var a = pstars(), on = pstarOn(p.id); a = a.filter(function (x) { return x.id !== p.id; }); if (!on) a.unshift({ id: p.id, name: p.name, iso: p.iso }); lsSet('ztWcaPStars', a); if (window.ZT_AUTOSYNC) ZT_AUTOSYNC(); return !on; }
    function results() {
      var box = $('<div></div>').appendTo(main), inp = $('<input class="zw-search" type="search" placeholder="WCA ID or name" autocomplete="off" autocapitalize="off">').val(lastQ).appendTo(box),
        list = $('<div class="zw-list"></div>').appendTo(box), t = null, tok = 0;
      function showSaved() {
        list.empty(); var s = saved(), sp = pstars();
        var tabs = $('<div class="zw-wtabs"></div>').appendTo(list);
        [['recent', 'Recent'], ['starred', 'Starred']].forEach(function (t) {
          $('<button class="zw-wtab"></button>').text(t[1]).toggleClass('on', homeTab === t[0]).on('click', function () { homeTab = t[0]; showSaved(); }).appendTo(tabs);
        });
        var shown = homeTab === 'starred' ? sp : s;
        if (!shown.length) list.append($('<p class="zw-note"></p>').text(homeTab === 'starred' ? 'Nothing starred yet. Tap the star on a competitor to keep them here.' : 'Search for a competitor by name or WCA ID. People you open are saved here.'));
        shown.forEach(function (p) { list.append(personRow(p.id, p.name, p.iso, '')); });
      }
      function personRow(id, name, isoc, extra, av) {
        var sb = $('<button class="zw-star" title="Star this competitor" aria-label="Star this competitor"></button>').toggleClass('on', pstarOn(id)).html(STAR_SVG).on('click', function (e) {
          e.stopPropagation(); sb.toggleClass('on', togglePStar({ id: id, name: name, iso: isoc })); if (lastQ.length < 2) showSaved();
        });
        return $('<div class="zw-card zw-row zw-prow"></div>').append(avChip(av || AVMAP[id], name, 44),
          $('<div class="zw-grow"></div>').append($('<b></b>').text(name), $('<span class="zw-sm zw-sub"></span>').append(flagEl(isoc), document.createTextNode(' ' + id + (extra ? '  \u00B7  ' + extra : '')))), sb, $('<i class="zw-chev"></i>'))
          .on('click', function () { profile(id); });
      }
      function search(q) {
        var my = ++tok; list.empty().append(sk('list'));
        get(WCA + '/search/users?persons_table=true&q=' + encodeURIComponent(q)).then(function (d) {
          if (my !== tok) return; list.empty(); var res = (d.result || []).slice(0, 25);
          if (!res.length) { list.append($('<p class="zw-note"></p>').text('No competitors found.')); return; }
          res.forEach(function (p) { list.append(personRow(p.wca_id, p.name, p.country_iso2, regionName(p.country_iso2) || p.country_iso2, avUrls(p.avatar)[0])); });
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
    var SECS = [['card', 'Competitor card'], ['top', 'Where you stand'], ['upcoming', 'Upcoming competitions'], ['history', 'Previous results'], ['pr', 'Personal records'], ['progress', 'Past results'], ['kinch', 'Kinch score'], ['sor', 'Sum of ranks']];
    var custOpen = false;
    var COLS = [['L', 'Left column'], ['M', 'Middle column'], ['R', 'Wide column']], DEFCOL = { card: 'L', top: 'L', upcoming: 'L', history: 'R', pr: 'R', progress: 'R', kinch: 'R', sor: 'R' };
    function layoutPref() {
      var p = ls('ztWcaLayout', {}) || {}, ids = SECS.map(function (x) { return x[0]; }), order = (p.order || []).filter(function (i) { return ids.indexOf(i) >= 0; });
      ids.forEach(function (i) { if (order.indexOf(i) < 0) order.push(i); });
      var hide = p.hide || {}; if (!p.v) { hide.kinch = 1; hide.sor = 1; }   /* Kinch score and Sum of ranks are off unless you switch them on */
      var col = {}; ids.forEach(function (i) { col[i] = (p.v === 3 && p.col && p.col[i]) || DEFCOL[i]; });
      return { order: order, hide: hide, col: col, v: 3 };
    }
    /* ---- customize: pick a card up and drop it in a grey slot, like arranging a phone's home screen ---- */
    function layMove(lay, sid, col, before) {
      lay.order = lay.order.filter(function (x) { return x !== sid; });
      if (col === 'H') { lay.hide[sid] = 1; lay.order.push(sid); return; }
      delete lay.hide[sid]; lay.col[sid] = col;
      var at = before ? lay.order.indexOf(before) : -1;
      if (at < 0) { var last = -1; lay.order.forEach(function (x, i) { if (lay.col[x] === col && !lay.hide[x]) last = i; }); at = last + 1; }
      lay.order.splice(at, 0, sid);
    }
    function enableEdit(pp, tray, lay, id) {
      var cols = pp.children('.zw-col').add(tray), scroller = pp.closest('.zp-body');
      function secName(sid) { return SECS.filter(function (x) { return x[0] === sid; })[0][1]; }
      function save() { lsSet('ztWcaLayout', lay); if (window.ZT_AUTOSYNC) ZT_AUTOSYNC(); profile(id); }
      pp.find('.zw-slot').each(function () {
        var slot = $(this), sid = slot.attr('data-sid'); slot.addClass('edit');
        var grab = $('<div class="zw-grab" title="Hold and drag to move this card"></div>').appendTo(slot);
        $('<button class="zw-hide" title="Hide this card" aria-label="Hide this card"></button>').append(icon('remove')).on('pointerdown', function (e) { e.stopPropagation(); }).on('click', function (e) { e.stopPropagation(); layMove(lay, sid, 'H'); save(); }).appendTo(grab);
        grab.on('pointerdown', function (e) { if (e.button > 0 || $(e.target).closest('.zw-hide').length) return; beginDrag(slot, sid, e.originalEvent); });
      });
      tray.find('.zw-hid').each(function () {
        var tile = $(this), sid = tile.attr('data-sid');
        tile.find('.zw-show').on('click', function () { layMove(lay, sid, DEFCOL[sid] || 'R'); save(); });
        tile.on('pointerdown', function (e) { if (e.button > 0 || $(e.target).closest('.zw-show').length) return; beginDrag(tile, sid, e.originalEvent); });
      });
      /* a long press while customizing starts a drag: the browser's own menu (copy, save image...) must not open */
      pp.on('contextmenu.zwc', function (e) { e.preventDefault(); });
      tray.on('contextmenu.zwc', function (e) { e.preventDefault(); });
      function beginDrag(el, sid, e0) {
        var sx = e0.clientX, sy = e0.clientY, touch = e0.pointerType === 'touch', started = false, hold = null, id0 = e0.pointerId, ghost = null, curCol = null, timer = null, mx = sx, my = sy, off = null;
        function prevent(ev) { if (started) ev.preventDefault(); }
        function start() {
          if (started) return; started = true;
          var r = el[0].getBoundingClientRect(); off = { x: sx - r.left, y: sy - r.top };
          ghost = $('<div class="zw-slotghost"></div>').css('height', r.height).insertAfter(el);
          el.addClass('dragging').css({ width: r.width, left: r.left, top: r.top }); cols.addClass('target'); $('body').addClass('zw-dragging');
          timer = setInterval(tick, 16);
        }
        function colAt(x, y) { var hit = null; cols.each(function () { var r = this.getBoundingClientRect(); if (x >= r.left - 6 && x <= r.right + 6 && y >= r.top - 6 && y <= r.bottom + 6) hit = $(this); }); return hit; }
        function place() {
          var c = colAt(mx, my); if (!c) return; curCol = c;
          var kids = c.children('.zw-slot,.zw-hid').not('.dragging'), before = null;
          kids.each(function () { var r = this.getBoundingClientRect(); if (!before && my < r.top + r.height / 2) before = $(this); });
          if (before) { if (ghost.next()[0] !== before[0]) ghost.insertBefore(before); } else if (c.children().last()[0] !== ghost[0]) ghost.appendTo(c);
        }
        function tick() {
          if (!started) return; el.css({ left: mx - off.x, top: my - off.y });
          var sr = scroller.length ? scroller[0].getBoundingClientRect() : { top: 0, bottom: window.innerHeight };
          var d = my < sr.top + 70 ? -14 : my > sr.bottom - 70 ? 14 : 0; if (d && scroller.length) scroller[0].scrollTop += d;
          place();
        }
        function move(e) {
          if (e.pointerId !== id0) return; mx = e.clientX; my = e.clientY;
          if (!started && Math.abs(mx - sx) + Math.abs(my - sy) > (touch ? 10 : 5)) { if (touch) { clearTimeout(hold); cleanup(); } else start(); }
        }
        function up(e) {
          if (e.pointerId !== id0) return; clearTimeout(hold); var was = started; cleanup();
          if (!was) return;
          var col = curCol ? curCol.attr('data-col') : null, nx = ghost.nextAll('.zw-slot,.zw-hid').not('.dragging').first(), before = nx.length ? nx.attr('data-sid') : null;
          ghost.remove(); $('body').removeClass('zw-dragging');
          if (col) { layMove(lay, sid, col, before); save(); } else { el.removeClass('dragging').css({ width: '', left: '', top: '' }); cols.removeClass('target'); }
        }
        function cleanup() { clearInterval(timer); $(document).off('pointermove.zwd pointerup.zwd pointercancel.zwd'); document.removeEventListener('touchmove', prevent); if (!started) cols.removeClass('target'); }
        $(document).on('pointermove.zwd', function (e) { move(e.originalEvent); }).on('pointerup.zwd pointercancel.zwd', function (e) { up(e.originalEvent); });
        document.addEventListener('touchmove', prevent, { passive: false });
        if (touch) hold = setTimeout(function () { start(); }, 240);
      }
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
      stopTimer(); main.empty().append(back('Competitors', function () { lastQ = ''; setView('results'); }));
      var box = $('<div></div>').appendTo(main).append(sk('profile'));
      loadPerson(id).then(function (d) {
        var P = d.P, R = d.R, person = P.person || {}, s = saved().filter(function (x) { return x.id !== id; });
        s.unshift({ id: id, name: person.name, iso: person.country_iso2 }); lsSet('ztWcaSaved', s.slice(0, 20));
        box.empty();
        var med = P.medals || {}, rec = P.records || {}, comps = walkComps(R), pr = P.personal_records || {};
        var acts = $('<div class="zw-actions"></div>').appendTo(box);
        if (!custOpen) acts.append($('<button class="zw-btn"></button>').text('Compare with a friend').on('click', function () { compare(id); }));
        acts.append($('<button class="zw-btn"></button>').text(custOpen ? 'Done' : 'Customize').on('click', function () { custOpen = !custOpen; profile(id); }));
        if (custOpen) {
          acts.append($('<button class="zw-btn"></button>').text('Reset layout').on('click', function () { lsSet('ztWcaLayout', {}); profile(id); }));
          box.append($('<div class="zw-card zw-editnote"></div>').append($('<b></b>').text('Arranging this page'), $('<span></span>').text(' Hold a card and drag it into a grey slot. Use \u2715 to hide a card; hidden cards wait at the bottom.')));
        }
        var lay = layoutPref(), build = {
          card: function (h) {
            var solved = 0;
            R.forEach(function (x) { (x.attempts || []).forEach(function (a) { if (a > 0) solved++; }); });
            var gender = { m: 'Male', f: 'Female', o: 'Other' }[String(person.gender || '').toLowerCase()] || '';
            var startYr = parseInt(String(id).slice(0, 4), 10), career = startYr > 1900 ? Math.max(0, new Date().getFullYear() - startYr) : 0;   /* like the WCA: this year minus the year in the WCA ID */
            var card = $('<div class="zw-card zw-prof2"></div>').appendTo(h), top = $('<div class="zw-ptop"></div>').appendTo(card);
            avatarBox($('<div class="zw-pav"></div>').appendTo(top), person, id, 80);
            $('<div class="zw-grow zw-pinfo"></div>').appendTo(top).append($('<h3></h3>').text(person.name || id), $('<span class="zw-pctry"></span>').append(flagEl(person.country_iso2), document.createTextNode(' ' + regionName(person.country_iso2))), $('<span class="zw-sm"></span>').text(id));
            var acts = $('<div class="zw-pacts"></div>').appendTo(top), me = { id: id, name: person.name || id, iso: person.country_iso2 };
            var sb = $('<button class="zw-star" title="Star this competitor" aria-label="Star this competitor"></button>').toggleClass('on', pstarOn(id)).html(STAR_SVG).on('click', function () { sb.toggleClass('on', togglePStar(me)); }).appendTo(acts);
            $('<button class="zw-star zw-rf" title="Refresh" aria-label="Refresh"></button>').html(REFRESH_SVG).on('click', function () { delete PCACHE[id]; delete V1C[id]; delete CMC[id]; profile(id); }).appendTo(acts);
            function box2(v, label) { return $('<div class="zw-pbox"></div>').append($('<b></b>').append(v), $('<small></small>').text(label)); }
            var g = $('<div class="zw-pboxes"></div>').appendTo(card);
            g.append(box2(P.competition_count || 0, 'competitions'), box2(solved.toLocaleString(), 'completed solves'));
            var gd = med.gold || 0, sv = med.silver || 0, bz = med.bronze || 0, w = rec.world || 0, c2 = rec.continental || 0, n = rec.national || 0;
            if (gd + sv + bz) g.append(box2($('<span class="zw-mrow"></span>').html('<i>\uD83E\uDD47</i>' + gd + ' <i>\uD83E\uDD48</i>' + sv + ' <i>\uD83E\uDD49</i>' + bz), 'medals'));
            if (w + c2 + n) g.append(box2($('<span class="zw-mrow"></span>').append(w ? $('<i class="zw-bdg b-wr"></i>').text('WR ' + w) : '', c2 ? $('<i class="zw-bdg b-cr"></i>').text('CR ' + c2) : '', n ? $('<i class="zw-bdg b-nr"></i>').text('NR ' + n) : ''), 'records'));
            g.append(box2(career + (career === 1 ? ' year' : ' years'), 'career'));
            if (gender) g.append(box2(gender, 'gender'));
          },
          top: function (h) { drawTop(h, person, pr); },
          upcoming: function (h) { drawUpcoming(h, id, person.country_iso2, function (c) { sub = c; setView('comps', c); }); },
          history: function (h) { drawHistory(h, R, function (cid) { summary(id, cid); }, { id: id }); },
          pr: function (h) { drawPR(h, pr); },
          progress: function (h) { drawProgress(h, comps); },
          kinch: function (h) { drawKinch(h, person, pr); },
          sor: function (h) { drawSumRanks(h, person, pr); }
        };
        var pp = $('<div class="zw-pp"></div>').appendTo(box).toggleClass('editing', !!custOpen), wide3 = window.innerWidth >= 1280;
        var colL = $('<div class="zw-pleft zw-col" data-col="L"></div>').appendTo(pp), colM = $('<div class="zw-pmid zw-col" data-col="M"></div>').appendTo(pp), colR = $('<div class="zw-pright zw-col" data-col="R"></div>').appendTo(pp);
        var COLBOX = { L: colL, M: (wide3 || custOpen) ? colM : colR, R: colR }, COLNAME = { L: 'Left column', M: 'Middle column', R: 'Wide column' };
        if (custOpen) [colL, colM, colR].forEach(function (c) { c.append($('<div class="zw-colname"></div>').text(COLNAME[c.attr('data-col')])); });
        lay.order.forEach(function (sid) { if (!lay.hide[sid] && build[sid]) build[sid]($('<div class="zw-slot"></div>').attr('data-sid', sid).appendTo(COLBOX[lay.col[sid]] || colR)); });
        pp.toggleClass('nomid', !colM.children().length);
        if (custOpen) {
          var tray = $('<div class="zw-tray zw-col" data-col="H"></div>').appendTo(box).append($('<div class="zw-colname"></div>').text('Hidden cards'));
          lay.order.forEach(function (sid) { if (lay.hide[sid]) tray.append($('<div class="zw-hid"></div>').attr('data-sid', sid).append($('<span class="zw-grip"></span>').text('\u22EE\u22EE'), $('<b></b>').text(SECS.filter(function (x) { return x[0] === sid; })[0][1]), $('<button class="zw-show"></button>').text('Show'))); });
          if (!tray.find('.zw-hid').length) tray.append($('<span class="zw-zempty"></span>').text('Drop a card here to hide it'));
          enableEdit(pp, tray, lay, id);
        }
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
      lsSet('ztWcaStars', a); if (window.ZT_AUTOSYNC) ZT_AUTOSYNC(); return k < 0;
    }
    function recentComps() { return ls('ztWcaRecent', []); }
    function pushRecent(c) { var a = recentComps().filter(function (x) { return x.id !== c.id; }); a.unshift(plain(c)); lsSet('ztWcaRecent', a.slice(0, 15)); }
    function status(c) { var today = iso(new Date()); return c.endDate < today ? 'Finished' : c.startDate > today ? 'Upcoming' : 'Live'; }
    var REFRESH_SVG = '<svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true"><path fill="currentColor" d="M17.65 6.35A7.96 7.96 0 0 0 12 4a8 8 0 1 0 7.73 10h-2.08A6 6 0 1 1 12 6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z"/></svg>';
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
    var compsQ = '', compsTab = 0, countryList = null;
    /* the same filters as the WCA competitions page: region, time, and events (a competition must hold every chosen event) */
    var compsF = { region: '', time: 'upcoming', events: [], page: 1 };
    var CONT_IDS = { africa: '_Africa', asia: '_Asia', europe: '_Europe', 'north-america': '_North America', oceania: '_Oceania', 'south-america': '_South America' };
    function ymd(d) { return d.getFullYear() + '-' + ('0' + (d.getMonth() + 1)).slice(-2) + '-' + ('0' + d.getDate()).slice(-2); }
    function filtersOn() { return !!(compsF.region || compsF.events.length || compsF.time !== 'upcoming'); }
    function indexUrl(q, page) {
      var now = new Date(), u = WCA + '/competition_index?page=' + page, t = compsF.time;
      u += '&sort=' + (t === 'upcoming' ? 'start_date' : '-start_date');
      if (q) u += '&q=' + encodeURIComponent(q);
      if (compsF.region.indexOf('c:') === 0) u += '&continent=' + encodeURIComponent(compsF.region.slice(2));
      else if (compsF.region.indexOf('i:') === 0) u += '&country_iso2=' + encodeURIComponent(compsF.region.slice(2));
      compsF.events.forEach(function (e) { u += '&event_ids%5B%5D=' + encodeURIComponent(e); });
      if (t === 'upcoming') u += '&ongoing_and_future=' + ymd(now);
      else if (t === 'recent') { var p = new Date(now.getTime() - 30 * 864e5); u += '&start=' + ymd(p) + '&end=' + ymd(now); }
      else if (/^\d{4}$/.test(t)) u += '&start=' + t + '-01-01&end=' + t + '-12-31';
      return u;
    }
    function loadCountries(done) {
      if (countryList) return done();
      get(WCA + '/countries').then(function (d) { countryList = (Array.isArray(d) ? d : []).filter(function (c) { return c.iso2; }).sort(function (a, b) { return a.name < b.name ? -1 : 1; }); }).catch(function () { countryList = []; }).then(done);
    }
    /* the region filter: like a select, but every country shows its flag (a native select cannot show pictures) */
    function regionPicker(host, onPick) {
      var cur = '', items = [], wrap = $('<div class="zw-rsel"></div>').appendTo(host),
        btn = $('<button type="button" class="zw-fsel zw-rbtn" aria-haspopup="listbox" aria-label="Region"></button>').appendTo(wrap),
        pop = $('<div class="zw-rpop" role="listbox"></div>').appendTo(wrap).hide(), q = null, list = null;
      function find(v) { for (var i = 0; i < items.length; i++) if (items[i].v === v && items[i].kind !== 'head') return items[i]; return null; }
      function paint() {
        var it = find(cur) || items[0] || { label: 'All regions' };
        btn.empty().append(it.iso ? flagEl(it.iso) : '', $('<span class="zw-rl"></span>').text(it.label), $('<i class="zw-rc"></i>'));
      }
      function close() { pop.slideUp(120); btn.removeClass('open'); $(document).off('mousedown.zwr touchstart.zwr keydown.zwr'); }
      /* the search matches country names, and a continent's name brings in all its countries */
      function draw() {
        var t = (q.val() || '').trim().toLowerCase(), contHit = {}, countryHit = {}, n = 0;
        items.forEach(function (it) { if ((it.kind === 'cont' || it.kind === 'head') && t && it.label.toLowerCase().indexOf(t) >= 0) contHit[it.cont] = 1; });
        items.forEach(function (it) { if (it.kind === 'country' && (!t || it.label.toLowerCase().indexOf(t) >= 0 || contHit[it.cont])) countryHit[it.cont] = 1; });
        list.empty();
        items.forEach(function (it) {
          var show = it.kind === 'all' ? !t : (it.kind === 'cont' || it.kind === 'head') ? (!t || contHit[it.cont] || countryHit[it.cont]) : (!t || it.label.toLowerCase().indexOf(t) >= 0 || contHit[it.cont]);
          if (!show) return; n++;
          if (it.kind === 'head') { $('<div class="zw-rg"></div>').text(it.label).appendTo(list); return; }
          $('<div class="zw-ro" role="option"></div>').addClass('k-' + it.kind).toggleClass('on', it.v === cur).append(it.iso ? flagEl(it.iso) : '', $('<span></span>').text(it.label)).on('click', function () {
            var ch = it.v !== cur; cur = it.v; paint(); close(); if (ch) onPick(cur);
          }).appendTo(list);
        });
        if (!n) $('<div class="zw-rg"></div>').text('No country found').appendTo(list);
      }
      function open() {
        pop.empty();
        q = $('<input type="search" class="zw-rq" placeholder="Search countries" autocomplete="off" spellcheck="false" aria-label="Search countries">').appendTo(pop).on('input', draw);
        list = $('<div class="zw-rlist"></div>').appendTo(pop); draw();
        btn.addClass('open'); pop.slideDown(120, function () { if (window.matchMedia && !matchMedia('(pointer:coarse)').matches) q[0].focus(); });
        var on = list.find('.on')[0]; if (on) list[0].scrollTop = Math.max(0, on.offsetTop - 80);
        $(document).on('mousedown.zwr touchstart.zwr', function (e) { if (!$(e.target).closest(wrap).length) close(); }).on('keydown.zwr', function (e) { if (e.which === 27) close(); });
      }
      btn.on('click', function () { if (pop.is(':visible')) close(); else open(); });
      return { val: function (v) { if (v === undefined) return cur; cur = v; paint(); }, set: function (l) { items = l; paint(); } };
    }
    function compsView() {
      if (sub) return openComp(sub, 'comps');
      var head = $('<div></div>').appendTo(main), inp = $('<input class="zw-search" type="search" placeholder="Search competitions" autocomplete="off">').val(compsQ).appendTo(head),
        fbox = $('<div class="zw-filters"></div>').appendTo(head),
        pills = $('<div class="zw-wtabs"></div>').appendTo(head), list = $('<div class="zw-list"></div>').appendTo(main), t = null, tok = 0;
      /* filters: region and time side by side, then the events */
      var rowSel = $('<div class="zw-fgrid"></div>').appendTo(fbox), reg = regionPicker(rowSel, function (v) { compsF.region = v; go(); }), tim = $('<select class="zw-fsel" aria-label="Time"></select>').appendTo(rowSel);
      function fillRegion() {
        /* every country is listed once, under its continent; choosing the continent itself filters by the whole continent */
        var items = [{ v: '', label: 'All regions', kind: 'all' }], byCont = {}, known = {};
        (countryList || []).forEach(function (c) { (byCont[c.continentId] = byCont[c.continentId] || []).push(c); });
        CONTINENTS.forEach(function (c) {
          var id = CONT_IDS[c[0]]; if (!id) return; known[id] = 1;
          items.push({ v: 'c:' + id, label: c[1], kind: 'cont', cont: id });
          (byCont[id] || []).forEach(function (k) { items.push({ v: 'i:' + k.iso2, label: k.name, iso: k.iso2, kind: 'country', cont: id }); });
        });
        var rest = []; Object.keys(byCont).forEach(function (id) { if (!known[id]) rest = rest.concat(byCont[id]); });
        if (rest.length) { items.push({ v: '', label: 'Other', kind: 'head', cont: '_' }); rest.forEach(function (k) { items.push({ v: 'i:' + k.iso2, label: k.name, iso: k.iso2, kind: 'country', cont: '_' }); }); }
        reg.set(items); reg.val(compsF.region);
      }
      fillRegion(); loadCountries(fillRegion);
      [['upcoming', 'Upcoming and ongoing'], ['recent', 'Past 30 days'], ['all', 'All time']].forEach(function (o) { $('<option></option>').val(o[0]).text(o[1]).appendTo(tim); });
      for (var y = new Date().getFullYear() + 1; y >= 2003; y--) $('<option></option>').val(String(y)).text(String(y)).appendTo(tim);
      tim.val(compsF.time);
      var evs = $('<div class="zw-evs zw-cfev"></div>').appendTo(fbox);
      EVENTS.forEach(function (e) {
        $('<button class="zw-ev"></button>').attr({ title: e[1], 'aria-label': e[1] }).toggleClass('on', compsF.events.indexOf(e[0]) >= 0).append(evIcon(e[0])).on('click', function () {
          var i = compsF.events.indexOf(e[0]); if (i >= 0) compsF.events.splice(i, 1); else compsF.events.push(e[0]); $(this).toggleClass('on', i < 0); go();
        }).appendTo(evs);
      });
      var clr = $('<button class="zw-btn zw-fclr"></button>').text('Clear filters').on('click', function () { compsF = { region: '', time: 'upcoming', events: [], page: 1 }; reg.val(''); tim.val('upcoming'); evs.children().removeClass('on'); go(); }).appendTo(fbox);
      tim.on('change', function () { compsF.time = tim.val(); go(); });
      [['Recent', 1], ['Starred', 0]].forEach(function (n) { $('<button class="zw-wtab"></button>').text(n[0]).toggleClass('on', n[1] === compsTab).on('click', function () { compsTab = n[1]; pills.children().removeClass('on'); $(this).addClass('on'); home(); }).appendTo(pills); });
      function home() {
        tok++; list.empty(); clr.toggle(filtersOn()); pills.show();
        var src;
        if (compsTab === 0) {
          var ids = stars(), info = starInfo(); src = ids.map(function (id) { return info[id] || plain({ id: id, name: id }); });
          var miss = src.filter(function (c) { return !c.startDate; }).slice(0, 8);
          if (miss.length) Promise.all(miss.map(function (c) { return get(WCA + '/competitions/' + encodeURIComponent(c.id)).then(function (w) { var m = starInfo(); m[c.id] = plain({ id: c.id, name: w.name, startDate: w.start_date, endDate: w.end_date, iso: w.country_iso2 }); lsSet('ztWcaStarInfo', m); }).catch(function () {}); })).then(function () { if (view === 'comps' && !sub && !compsQ && !filtersOn()) home(); });
        } else src = recentComps();
        if (!src.length) { list.append($('<p class="zw-note"></p>').text(compsTab === 0 ? 'No starred competitions yet. Tap the star on a competition to keep it here.' : 'Competitions you open are listed here. Search above, or pick a region or events to find one.')); return; }
        src.forEach(function (c) { list.append(compCard(c, home, 'comps')); });
      }
      function parse(d) { var a = Array.isArray(d) ? d : (d.result || []); return a.map(function (x) { return plain({ id: x.id, name: x.name, startDate: x.start_date, endDate: x.end_date, iso: x.country_iso2 }); }).filter(function (c) { return c.id && c.name; }); }
      function search(q, page) {
        var my = ++tok; page = page || 1; clr.toggle(filtersOn()); pills.hide();
        if (page === 1) list.empty().append(sk('comps'));
        var req = get(indexUrl(q, page)).then(parse);
        if (!filtersOn()) req = req.catch(function () { return get(WCA + '/search/competitions?q=' + encodeURIComponent(q)).then(parse); });
        req.then(function (out) {
          if (my !== tok) return; if (page === 1) list.empty(); list.find('.zw-more').remove();
          if (!out.length && page === 1) { list.append($('<p class="zw-note"></p>').text('No competitions found.')); return; }
          out.forEach(function (c) { list.append(compCard(c, function () { search(q, 1); }, 'comps')); });
          if (out.length >= 25) $('<button class="zw-btn zw-more"></button>').text('Show more').on('click', function () { $(this).text('Loading…'); search(q, page + 1); }).appendTo(list);
        }).catch(function (e) { if (my === tok) err(list, offline(e), function () { search(q, page); }); });
      }
      function go() { clearTimeout(t); if (compsQ.length >= 2 || filtersOn()) search(compsQ.length >= 2 ? compsQ : '', 1); else home(); }
      inp.on('input', function () { compsQ = inp.val().trim(); clearTimeout(t); t = setTimeout(go, compsQ.length < 2 ? 0 : 350); });
      go();
    }
    /* ---------------- A competition: the left menu of the new WCA site, and a page for each item ---------------- */
    var FORMATS = { a: 'Average of 5', m: 'Mean of 3', '3': 'Best of 3', '2': 'Best of 2', '1': 'Best of 1' };
    function money(low, cur) {
      if (low == null) return '';
      if (!low) return 'Free';
      try { var f = new Intl.NumberFormat('en', { style: 'currency', currency: cur }); return f.format(low / Math.pow(10, f.resolvedOptions().maximumFractionDigits)); } catch (e) { return (low / 100).toFixed(2) + ' ' + cur; }
    }
    function dtTxt(s) { try { return s ? new Date(s).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' }) : ''; } catch (e) { return s || ''; } }
    function openComp(c, from) {
      from = from || 'live'; pushRecent(c);
      main.empty().append(back(from === 'comps' ? 'Competitions' : 'Live', function () { sub = null; setView(from); }));
      var cid = c.wcaId || c.id, info = null, cur = null, my = 0, wcifP = null, offP = null;
      var starBtn = $('<button class="zw-star" aria-label="Star"></button>').toggleClass('on', stars().indexOf(c.id) >= 0).html(STAR_SVG).on('click', function () { starBtn.toggleClass('on', toggleStar(c)); });
      var hf = $('<span class="zw-fl"></span>'), hs = $('<span class="zw-sm"></span>');
      function hsub() { hs.text((c.startDate ? dates(c.startDate, c.endDate) : '') + (c.iso && countryName(c.iso) ? (c.startDate ? '  \u00B7  ' : '') + countryName(c.iso) : '')); }
      hsub(); fillFlag(hf, c); if (!c.iso) compIso(c.id, function (i2) { if (i2) { c.iso = i2; hsub(); } });
      main.append($('<div class="zw-card zw-row zw-comphd"></div>').append(hf, $('<div class="zw-grow"></div>').append($('<b></b>').text(c.name), hs), starBtn));
      var layout = $('<div class="zw-cp"></div>').appendTo(main), menu = $('<nav class="zw-cmenu"></nav>').appendTo(layout), page = $('<div class="zw-cpage"></div>').appendTo(layout);

      /* where the competition is in time decides which menu items there are, exactly like the WCA site */
      function phase() {
        var td = iso(new Date()), s = (info && info.start_date) || c.startDate, e = (info && info.end_date) || c.endDate || s;
        if (!s) return 'before';
        if (e < td) return !info || info.status === 'results_posted' ? 'after' : 'pending';
        return s <= td ? 'ongoing' : 'before';
      }
      function menuItems() {
        var ph = phase(), it = [['info', 'Info', 'info']];
        if (ph === 'after') it.push(['podiums', 'Podiums', 'trophy'], ['results', 'Results', 'list'], ['scrambles', 'Scrambles', 'shuffle', WCA_SITE + '/competitions/' + cid + '/scrambles'], ['byperson', 'By person', 'users']);
        else if (ph === 'pending') it.push(['live', 'Live', 'live']);
        else it.push(['register', 'Register', 'register', (info && info.registration_info && info.registration_info.external_registration_page) || WCA_SITE + '/competitions/' + cid + '/register'], ['competitors', 'Competitors', 'users']);
        it.push(['events', 'Events', 'events'], ['schedule', 'Schedule', 'calendar']);
        if (ph === 'ongoing') it.push(['live', 'Live', 'live']);
        return it;
      }
      function drawMenu() {
        menu.empty();
        menuItems().forEach(function (it) {
          var b = $('<button class="zw-cmi"></button>').toggleClass('on', it[0] === cur).append(svgIcon(it[2]), $('<span></span>').text(it[1]));
          if (it[3]) b.addClass('ext').append(svgIcon('external')).on('click', function () { window.open(it[3], '_blank', 'noopener'); });
          else b.on('click', function () { go(it[0]); });
          menu.append(b);
        });
        var on = menu.find('.on')[0]; if (on && on.scrollIntoView && menu.css('flex-direction') === 'row') { try { menu[0].scrollLeft = on.offsetLeft - 12; } catch (e) {} }
      }
      function go(tab) {
        stopTimer(); cur = tab; my++; drawMenu(); page.empty();
        ({ info: pgInfo, competitors: pgCompetitors, events: pgEvents, schedule: pgSchedule, live: pgLive, results: pgResults, podiums: pgPodiums, byperson: pgByPerson })[tab](page, my);
      }

      function loadInfo() {
        return get(V1 + '/competitions/' + encodeURIComponent(cid)).then(function (d) {
          info = d; if (d.start_date) { c.startDate = d.start_date; c.endDate = d.end_date; }
          if (d.location && d.location.country_iso2) { c.iso = d.location.country_iso2; fillFlag(hf, c); }
          hsub(); return d;
        });
      }
      function loadWcif() { return wcifP || (wcifP = get(WCA + '/competitions/' + encodeURIComponent(cid) + '/wcif/public').catch(function (e) { wcifP = null; throw e; })); }
      var RO = ['0', '1', 'd', '2', 'e', '3', 'g', 'c', 'f'];
      /* a finished competition: the WCA's official results, put in the same shape as WCA Live's */
      function official() {
        return offP || (offP = get(WCA + '/competitions/' + encodeURIComponent(c.id) + '/results').then(function (arr) {
          arr = Array.isArray(arr) ? arr : []; var evs = {}, ppl = {};
          arr.forEach(function (x) {
            var key = x.wca_id || x.name; ppl[key] = { id: key, name: x.name, wcaId: x.wca_id || '', countryIso2: x.country_iso2 || '' };
            var e = evs[x.event_id] || (evs[x.event_id] = { eventId: x.event_id, rd: {} });
            (e.rd[x.round_type_id] = e.rd[x.round_type_id] || []).push({ personId: key, ranking: x.pos, best: x.best, average: x.average, attempts: x.attempts, singleRecordTag: x.regional_single_record, averageRecordTag: x.regional_average_record });
          });
          var events = EVENTS.filter(function (e) { return evs[e[0]]; }).map(function (e) {
            var o = evs[e[0]], ks = Object.keys(o.rd).sort(function (a, b) { var i = RO.indexOf(a), j = RO.indexOf(b); return (i < 0 ? 5 : i) - (j < 0 ? 5 : j); });
            return { eventId: e[0], rounds: ks.map(function (k, i) { return { number: i + 1, rt: k, results: o.rd[k] }; }) };
          });
          return { events: events, persons: [], ppl: ppl, raw: arr };
        }).catch(function (e) { offP = null; throw e; }));
      }
      function waiting(box) { box.empty().append(sk('list')); }
      function card(box, title) { var k = $('<div class="zw-card"></div>').appendTo(box); if (title) k.append($('<span class="zw-kick"></span>').text(title)); return k; }
      function stat(k, label, v, icon) { var node = typeof v === 'object' ? v : $('<span></span>').text(v == null ? '' : v); return $('<div class="zw-stat2"></div>').append($('<small></small>').append(icon ? svgIcon(icon) : '', document.createTextNode(label)), $('<b></b>').append(node)).appendTo(k); }

      /* ---- Info: the WCA's cards ---- */
      function pgInfo(box, tok) {
        waiting(box);
        (info ? Promise.resolve(info) : loadInfo()).then(function (d) {
          if (tok !== my) return; box.empty(); drawMenu();
          var g = $('<div class="zw-cgrid"></div>').appendTo(box), col1 = $('<div></div>').appendTo(g), col2 = $('<div></div>').appendTo(g), loc = d.location || {}, reg = d.registration_info || {}, fees = reg.fees || {};
          var k = card(col1, 'Info');
          stat(k, 'Date', dates(d.start_date, d.end_date), 'calendar');
          var place = [loc.city, regionName(loc.country_iso2)].filter(Boolean).join(', ');
          var lw = $('<span></span>').text(place); if (isFinite(loc.latitude_degrees) && isFinite(loc.longitude_degrees)) lw = $('<a target="_blank" rel="noopener noreferrer"></a>').attr('href', 'https://www.google.com/maps/search/?api=1&query=' + loc.latitude_degrees + ',' + loc.longitude_degrees).text(place);
          stat(k, 'Location', lw, 'events');
          stat(k, 'Competitor limit', reg.competitor_limit ? reg.competitor_limit : 'No competitor limit', 'users');
          if (d.number_of_bookmarks != null) stat(k, 'Bookmarks', d.number_of_bookmarks);
          if (d.status === 'cancelled') k.prepend($('<p class="zw-sm" style="color:#c92a2a;font-weight:800;margin:0 0 6px"></p>').text('This competition was cancelled.'));
          var rk = card(col1, 'Registration');
          stat(rk, 'Base entry fee', money(fees.base_entry_lowest_denomination, fees.currency_code));
          if (reg.competitor_limit) { var n = reg.spots_left != null ? reg.competitor_limit - Math.max(reg.spots_left, 0) : null; stat(rk, phase() === 'before' ? 'Spots' : 'Registered', n == null ? String(reg.competitor_limit) : n + ' / ' + reg.competitor_limit); }
          if (fees.guests_entry_lowest_denomination != null && fees.guests_entry_lowest_denomination > 0) stat(rk, 'Guest entry fee', money(fees.guests_entry_lowest_denomination, fees.currency_code));
          if (reg.opens_at) stat(rk, 'Registration opens', dtTxt(reg.opens_at), 'calendar');
          if (reg.closes_at) stat(rk, 'Registration closes', dtTxt(reg.closes_at), 'calendar');
          if (reg.on_the_spot_registration != null) stat(rk, 'On-the-spot registration', reg.on_the_spot_registration ? 'Yes' : 'No');
          if (reg.waiting_list_count) stat(rk, 'Waiting list', reg.waiting_list_count);
          if (reg.event_change_deadline) stat(rk, 'Event change deadline', dtTxt(reg.event_change_deadline));
          var ek = card(col1, 'Events'), eg = $('<div class="zw-evgrid"></div>').appendTo(ek), main_ev = d.events && d.events.main_event_id;
          ((d.events && d.events.event_ids) || []).forEach(function (e) { eg.append($('<div class="zw-evc"></div>').toggleClass('main', e === main_ev).append(evIcon(e), $('<span></span>').text(EVN[e] || e))); });
          if (main_ev && EVN[main_ev]) ek.append($('<p class="zw-sm" style="margin:8px 0 0"></p>').text('Main event: ' + EVN[main_ev]));
          var ok = card(col2, 'Organization team'), team = d.organization_team || [];
          team.forEach(function (m) {
            var av = m.avatar && (m.avatar.thumb_url || m.avatar.url), row = $('<div class="zw-uprow zw-team"></div>');
            row.append(av ? $('<img class="zw-tav" alt="" referrerpolicy="no-referrer">').attr('src', av).on('error', function () { $(this).remove(); }) : '', $('<div class="zw-grow"></div>').append(m.url ? $('<a target="_blank" rel="noopener noreferrer"></a>').attr('href', m.url).text(m.name) : $('<b></b>').text(m.name), $('<span class="zw-sm"></span>').text((m.roles || []).map(function (r) { return typeof r === 'string' ? r : (r && (r.name || r.role)) || ''; }).filter(Boolean).join(', '))));
            ok.append(row);
          });
          if (!team.length) ok.append($('<p class="zw-sm"></p>').text('Not announced yet.'));
          var vk = card(col2, 'Venue');
          if (loc.name) stat(vk, 'Venue', $('<span class="zw-md"></span>').html(miniMd(loc.name).replace(/^<p>|<\/p>$/g, '')));
          if (loc.address) stat(vk, 'Address', loc.address);
          if (loc.details) stat(vk, 'Details', $('<span class="zw-md"></span>').html(miniMd(loc.details)));
          var rp = reg.refund_policy || {};
          if (rp.percent != null && rp.percent > 0) card(col2, 'Refund policy').append($('<p class="zw-sm" style="color:var(--zt-ink)"></p>').text('Competitors who cancel' + (rp.limit_date ? ' before ' + dtTxt(rp.limit_date) : '') + ' get ' + rp.percent + '% of the base entry fee back.'));
          if (d.information) card(box, 'Additional information').append($('<div class="zw-md"></div>').html(miniMd(d.information)));
          var lk = $('<div class="zw-actions"></div>').appendTo(box);
          if (d.website) lk.append($('<a class="zw-btn" target="_blank" rel="noopener noreferrer"></a>').attr('href', /^https?:\/\//i.test(d.website) ? d.website : '#').text('Website'));
          lk.append($('<a class="zw-btn" target="_blank" rel="noopener noreferrer"></a>').attr('href', WCA_SITE + '/competitions/' + cid).text('Open on the WCA'));
        }).catch(function (e) { if (tok === my) { err(box, offline(e), function () { pgInfo(box, tok); }); drawMenu(); } });
      }

      /* ---- Competitors: everyone with an accepted registration ---- */
      function pgCompetitors(box, tok) {
        waiting(box);
        loadWcif().then(function (w) {
          if (tok !== my) return; box.empty();
          var ppl = (w.persons || []).filter(function (p) { return p.registration && p.registration.status === 'accepted' && p.registration.isCompeting !== false; }).sort(function (a, b) { return String(a.name).localeCompare(String(b.name)); });
          var inp = $('<input class="zw-search" type="search" placeholder="Search competitors" autocomplete="off">').appendTo(box), cnt = $('<p class="zw-note"></p>').appendTo(box), list = $('<div></div>').appendTo(box);
          function draw() {
            var q = inp.val().trim().toLowerCase(), out = ppl.filter(function (p) { return !q || String(p.name).toLowerCase().indexOf(q) >= 0 || String(p.wcaId || '').toLowerCase() === q; });
            cnt.text(out.length + (out.length === 1 ? ' competitor' : ' competitors') + (q ? ' found' : ' registered')); list.empty();
            out.slice(0, 150).forEach(function (p) {
              var evs = $('<div class="zw-upev"></div>'); (p.registration.eventIds || []).forEach(function (e) { if (EVN[e]) evs.append($('<span class="zw-upe"></span>').attr('title', EVN[e]).append(evIcon(e))); });
              var row = $('<div class="zw-card zw-row"></div>').append($('<span class="zw-fl"></span>').append(flagEl(p.countryIso2)), $('<div class="zw-grow"></div>').append($('<b></b>').text(p.name), $('<span class="zw-sm"></span>').text(p.wcaId || 'Newcomer'), evs));
              if (p.wcaId) row.append($('<i class="zw-chev"></i>')).on('click', function () { profile(p.wcaId); });
              list.append(row);
            });
            if (out.length > 150) list.append($('<p class="zw-note"></p>').text('Showing the first 150. Search to narrow it down.'));
          }
          inp.on('input', draw); draw();
        }).catch(function (e) { if (tok === my) err(box, offline(e), function () { pgCompetitors(box, tok); }); });
      }

      /* ---- Events: rounds, formats, time limits and who advances ---- */
      function pgEvents(box, tok) {
        waiting(box);
        loadWcif().then(function (w) {
          if (tok !== my) return; box.empty();
          var evs = (w.events || []).filter(function (e) { return EVN[e.id]; });
          if (!evs.length) { box.append($('<p class="zw-note"></p>').text('The events are not announced yet.')); return; }
          evs.sort(function (a, b) { return EVENTS.map(function (x) { return x[0]; }).indexOf(a.id) - EVENTS.map(function (x) { return x[0]; }).indexOf(b.id); });
          evs.forEach(function (e) {
            var k = card(box), rs = e.rounds || [];
            k.append($('<div class="zw-pe"></div>').append(evIcon(e.id), $('<b></b>').text(' ' + EVN[e.id])));
            rs.forEach(function (r, i) {
              var nm = rs.length === 1 ? 'Round 1' : i === rs.length - 1 ? 'Final' : rs.length > 2 && i === rs.length - 2 ? 'Semi final' : ROUNDS[i + 1] || 'Round ' + (i + 1), tl = r.timeLimit, cut = r.cutoff, ad = r.advancementCondition, bits = [];
              bits.push(FORMATS[r.format] || r.format);
              if (tl && tl.centiseconds && e.id !== '333mbf') bits.push('Time limit ' + fmt(tl.centiseconds, e.id, false) + (tl.cumulativeRoundIds && tl.cumulativeRoundIds.length ? ' (cumulative)' : ''));
              if (cut && cut.attemptResult) bits.push('Cutoff ' + fmt(cut.attemptResult, e.id, false) + ' in ' + cut.numberOfAttempts);
              if (ad) bits.push(ad.type === 'ranking' ? 'Top ' + ad.level + ' advance' : ad.type === 'percent' ? 'Top ' + ad.level + '% advance' : 'Result under ' + fmt(ad.level, e.id, false) + ' advances');
              k.append($('<div class="zw-hr zw-rdrow"></div>').append($('<b></b>').text(nm), $('<span class="zw-grow zw-sm"></span>').text(bits.join('  \u00B7  '))));
            });
          });
        }).catch(function (e) { if (tok === my) err(box, offline(e), function () { pgEvents(box, tok); }); });
      }

      /* ---- Schedule ---- */
      function pgSchedule(box, tok) {
        waiting(box);
        loadWcif().then(function (w) {
          if (tok !== my) return; box.empty(); var days = {}, order = [];
          ((w.schedule && w.schedule.venues) || []).forEach(function (v) { (v.rooms || []).forEach(function (rm) { (rm.activities || []).forEach(function (a) {
            var t = new Date(a.startTime), key = t.toLocaleDateString(undefined, { timeZone: v.timezone || 'UTC', weekday: 'long', day: 'numeric', month: 'long' });
            if (!days[key]) { days[key] = []; order.push(key); }
            days[key].push({ t: t, e: new Date(a.endTime), n: a.name, room: rm.name, tz: v.timezone || 'UTC' });
          }); }); });
          if (!order.length) { box.append($('<p class="zw-note"></p>').text('This competition has no schedule yet.')); return; }
          order.forEach(function (k) {
            var cd = $('<div class="zw-card"></div>').append($('<b class="zw-cn"></b>').text(k));
            days[k].sort(function (a, b) { return a.t - b.t; }).forEach(function (a) {
              var f = function (d) { return d.toLocaleTimeString(undefined, { timeZone: a.tz, hour: '2-digit', minute: '2-digit' }); };
              cd.append($('<div class="zw-hr"></div>').append($('<span class="zw-sm" style="min-width:88px"></span>').text(f(a.t) + ' \u2013 ' + f(a.e)), $('<span class="zw-grow"></span>').text(a.n), $('<span class="zw-sm"></span>').text(a.room)));
            });
            box.append(cd);
          });
        }).catch(function (e) { if (tok === my) err(box, offline(e), function () { pgSchedule(box, tok); }); });
      }

      /* ---- Live (WCA Live) and Results (the WCA's official results): the same event and round picker ---- */
      function resultsView(box, tok, mode) {
        var evId = null, rd = 0, data = null, body = $('<div></div>').appendTo(box).append(sk('round'));
        function load(quiet) {
          (mode === 'official' ? official() : get(LIVE + '/competitions/' + encodeURIComponent(cid) + '/results')).then(function (d) {
            if (tok !== my) return; data = d; if (mode !== 'official') { var ppl = {}; (d.persons || []).forEach(function (p) { ppl[p.id] = p; }); data.ppl = ppl; }
            if (!evId || !(d.events || []).some(function (e) { return e.eventId === evId; })) { evId = d.events && d.events[0] && d.events[0].eventId; rd = 0; }
            draw();
          }).catch(function (e) { if (!quiet && tok === my) err(body, offline(e), function () { body.empty().append(sk('round')); load(); }); });
        }
        function draw() {
          body.empty(); var evs = data.events || [];
          if (!evs.length) { body.append($('<p class="zw-note"></p>').text(mode === 'official' ? 'This competition has no results yet.' : 'This competition has no results on WCA Live yet.')); return; }
          var pills = $('<div class="zw-pills zw-evs"></div>').appendTo(body);
          evs.forEach(function (e) { $('<button class="zw-ev"></button>').append(evIcon(e.eventId)).toggleClass('on', e.eventId === evId).attr('title', EVN[e.eventId] || e.eventId).on('click', function () { evId = e.eventId; rd = 0; draw(); }).appendTo(pills); });
          var ev = evs.filter(function (e) { return e.eventId === evId; })[0], rounds = (ev.rounds || []).slice().sort(function (a, b) { return a.number - b.number; });
          if (!rounds.length) { body.append($('<p class="zw-note"></p>').text('No rounds yet.')); return; }
          if (rd >= rounds.length || !rd && rounds.length) rd = rd || rounds.length - 1;
          var rp = $('<div class="zw-pills"></div>').appendTo(body);
          rounds.forEach(function (r, i) { $('<button class="zw-pill"></button>').text(rounds.length > 1 && i === rounds.length - 1 ? 'Final' : 'Round ' + r.number).toggleClass('on', i === rd).on('click', function () { rd = i; draw(); }).appendTo(rp); });
          var r = rounds[rd], rows = (r.results || []).slice().sort(function (a, b) { return (a.ranking || 9999) - (b.ranking || 9999); }), tbl = $('<div class="zw-card zw-tbl"></div>').appendTo(body);
          tbl.append($('<div class="zw-tr zw-th"></div>').append('<span class="zw-c1">#</span>', '<span class="zw-grow">Name</span>', '<span class="zw-c3">Best</span>', '<span class="zw-c3">Avg</span>'));
          if (!rows.length) tbl.append($('<p class="zw-note"></p>').text('No results in this round yet.'));
          var att = zs('wcaAttempts');
          rows.forEach(function (x) {
            var p = data.ppl[x.personId] || {}, co = p.country || {}, tr = $('<div class="zw-tr"></div>').toggleClass('adv', !!x.advancing), tag = function (t) { return t ? $('<sup class="zw-rec"></sup>').text(t) : ''; };
            tr.append($('<span class="zw-c1"></span>').text(x.ranking || '-'), $('<span class="zw-grow"></span>').append($('<span class="zw-pn"></span>').append(flagEl(co.iso2 || p.countryIso2), document.createTextNode(' ' + (p.name || ''))), p.wcaId ? $('<em class="zw-sm"></em>').text(p.wcaId) : ''),
              $('<span class="zw-c3"></span>').append($('<b></b>').text(fmt(x.best, evId, false)), tag(x.singleRecordTag)), $('<span class="zw-c3"></span>').append($('<b></b>').text(x.average ? fmt(x.average, evId, true) : '-'), tag(x.averageRecordTag)));
            tbl.append(tr);
            if (att && x.attempts && x.attempts.length) tbl.append($('<div class="zw-att"></div>').text(x.attempts.map(function (a) { return fmt(a, evId, false); }).join('   ')));
          });
          body.append($('<p class="zw-note"></p>').text(mode === 'official' ? 'Official results from the WCA.' : 'Results from WCA Live' + (zs('wcaAuto') ? ', refreshed every 30 seconds.' : '.')));
        }
        load();
        if (mode !== 'official') timer = setInterval(function () { if (tok === my && zs('wcaAuto') && data) load(true); }, 30000);
      }
      function pgLive(box, tok) { resultsView(box, tok, 'live'); }
      function pgResults(box, tok) { resultsView(box, tok, 'official'); }

      /* ---- Podiums: the top three of every final, from the WCA ---- */
      function podiumCard(box, ev, rows) {
        var k = card(box); k.append($('<div class="zw-pe"></div>').append(evIcon(ev), $('<b></b>').text(' ' + (EVN[ev] || ev))));
        rows.forEach(function (x) {
          var tag = function (t) { t = recTag(t); return t ? $('<sup class="zw-rec"></sup>').text(t) : ''; };
          var row = $('<div class="zw-hr zw-podrow"></div>').append($('<span class="zw-c1"></span>').text(['\uD83E\uDD47', '\uD83E\uDD48', '\uD83E\uDD49'][x.pos - 1] || x.pos),
            $('<span class="zw-grow"></span>').append($('<span class="zw-pn"></span>').append(flagEl(x.iso), document.createTextNode(' ' + (x.name || ''))), x.wcaId ? $('<em class="zw-sm"></em>').text(x.wcaId) : ''),
            $('<b></b>').append(document.createTextNode(fmt(x.best, ev, false)), tag(x.rs)), $('<b></b>').append(document.createTextNode(x.avg ? fmt(x.avg, ev, true) : ''), tag(x.ra)));
          if (x.wcaId) row.addClass('zw-click').on('click', function () { profile(x.wcaId); });
          k.append(row);
        });
      }
      function pgPodiums(box, tok) {
        waiting(box);
        get(V1 + '/competitions/' + encodeURIComponent(cid) + '/podiums').then(function (arr) {
          return (Array.isArray(arr) ? arr : []).map(function (e) { return { ev: e.event_id, rows: (e.results || []).filter(function (x) { return x.pos > 0 && x.pos <= 3 && x.best; }).map(function (x) { return { pos: x.pos, name: x.name, wcaId: x.wca_id, iso: x.country_iso2, best: x.best, avg: x.average, rs: x.regional_single_record, ra: x.regional_average_record }; }) }; });
        }).catch(function () {
          /* the WCA's podium list is not there: work the top three of each final out of the official results */
          return official().then(function (d) { return (d.events || []).map(function (e) { var r = e.rounds[e.rounds.length - 1]; return { ev: e.eventId, rows: ((r && r.results) || []).filter(function (x) { return x.ranking > 0 && x.ranking <= 3 && x.best; }).sort(function (a, b) { return a.ranking - b.ranking; }).map(function (x) { var p = d.ppl[x.personId] || {}; return { pos: x.ranking, name: p.name, wcaId: p.wcaId, iso: p.countryIso2, best: x.best, avg: x.average, rs: x.singleRecordTag, ra: x.averageRecordTag }; }) }; }); });
        }).then(function (evs) {
          if (tok !== my) return; box.empty(); var any = false;
          evs.sort(function (a, b) { return EVENTS.map(function (x) { return x[0]; }).indexOf(a.ev) - EVENTS.map(function (x) { return x[0]; }).indexOf(b.ev); });
          evs.forEach(function (e) { if (e.rows.length && EVN[e.ev]) { any = true; podiumCard(box, e.ev, e.rows); } });
          if (!any) box.append($('<p class="zw-note"></p>').text('Podiums appear once finals have results.'));
        }).catch(function (e) { if (tok === my) err(box, offline(e), function () { pgPodiums(box, tok); }); });
      }

      /* ---- By person: every competitor's results at this competition ---- */
      function pgByPerson(box, tok) {
        waiting(box);
        official().then(function (d) {
          if (tok !== my) return; box.empty(); var by = {}, order = [];
          d.raw.forEach(function (x) { var k = x.wca_id || x.name; if (!by[k]) { by[k] = { name: x.name, id: x.wca_id || '', iso: x.country_iso2, rows: [] }; order.push(k); } by[k].rows.push(x); });
          order.sort(function (a, b) { return String(by[a].name).localeCompare(String(by[b].name)); });
          var inp = $('<input class="zw-search" type="search" placeholder="Search competitors" autocomplete="off">').appendTo(box), cnt = $('<p class="zw-note"></p>').appendTo(box), list = $('<div></div>').appendTo(box), open = {};
          function draw() {
            var q = inp.val().trim().toLowerCase(), out = order.filter(function (k) { return !q || String(by[k].name).toLowerCase().indexOf(q) >= 0 || String(by[k].id).toLowerCase() === q; });
            cnt.text(out.length + (out.length === 1 ? ' competitor' : ' competitors')); list.empty();
            out.slice(0, 100).forEach(function (k) {
              var p = by[k], cd = $('<div class="zw-card"></div>').appendTo(list), hd = $('<div class="zw-row zw-click"></div>').append($('<span class="zw-fl"></span>').append(flagEl(p.iso)), $('<div class="zw-grow"></div>').append($('<b></b>').text(p.name), $('<span class="zw-sm"></span>').text(p.id || 'Newcomer')), $('<i class="zw-chev"></i>').toggleClass('zw-down', !!open[k])).appendTo(cd);
              hd.on('click', function () { open[k] = !open[k]; draw(); });
              if (!open[k]) return;
              p.rows.slice().sort(function (a, b) { var i = EVENTS.map(function (x) { return x[0]; }); return (i.indexOf(a.event_id) - i.indexOf(b.event_id)) || (roundRank(a.round_type_id) - roundRank(b.round_type_id)); }).forEach(function (x) {
                cd.append($('<div class="zw-hr"></div>').append($('<span class="zw-c1"></span>').text(x.pos > 0 ? x.pos : ''), $('<span class="zw-grow"></span>').append($('<span></span>').append(evIcon(x.event_id), document.createTextNode(' ' + (EVN[x.event_id] || x.event_id) + ' \u00B7 ' + roundName(x.round_type_id))), $('<em class="zw-sm"></em>').text(solvesText(x.attempts, x.event_id))),
                  rv(x.best ? fmt(x.best, x.event_id, false) : '', x.regional_single_record, false), rv(x.average ? fmt(x.average, x.event_id, true) : '', x.regional_average_record, false)));
              });
              if (p.id) cd.append($('<button class="zw-btn" style="margin-top:8px"></button>').text('Open profile').on('click', function () { profile(p.id); }));
            });
            if (out.length > 100) list.append($('<p class="zw-note"></p>').text('Showing the first 100. Search to narrow it down.'));
          }
          inp.on('input', draw); draw();
        }).catch(function (e) { if (tok === my) err(box, offline(e), function () { pgByPerson(box, tok); }); });
      }

      /* open: the menu appears at once (the competition's dates decide what is in it), the Info page loads, and a live competition opens on its results */
      drawMenu();
      loadInfo().catch(function () { return null; }).then(function () {
        if (!layout.closest('body').length) return;
        var ph = phase(); go(from === 'live' && (ph === 'ongoing' || ph === 'pending') ? 'live' : 'info');
      });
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

  /* ---- wide tables: the sideways scroll bar follows you down the table ----
     A long table's own scroll bar is at its very bottom. Each wide table gets a thin bar that sticks to the bottom of the
     screen for as long as any of the table is visible, and the table can also be dragged sideways with the mouse.
     Touch and trackpads already scroll sideways anywhere on the table; page scrolling is untouched (no nested vertical scroll). */
  function enhanceHScroll(sc) {
    if (sc.data('zhs')) return; sc.data('zhs', 1);
    var inner = $('<div></div>'), bar = $('<div class="zw-hbar" aria-hidden="true"></div>').append(inner).insertAfter(sc), lock = false;
    function size() {
      var over = sc[0].scrollWidth > sc[0].clientWidth + 2;
      bar.toggleClass('on', over); inner.css('width', sc[0].scrollWidth + 'px'); bar[0].scrollLeft = sc[0].scrollLeft;
    }
    sc.on('scroll.zhs', function () { if (lock) { lock = false; return; } if (bar[0].scrollLeft !== sc[0].scrollLeft) { lock = true; bar[0].scrollLeft = sc[0].scrollLeft; } });
    bar.on('scroll.zhs', function () { if (lock) { lock = false; return; } if (sc[0].scrollLeft !== bar[0].scrollLeft) { lock = true; sc[0].scrollLeft = bar[0].scrollLeft; } });
    if (window.ResizeObserver) { var ro = new ResizeObserver(size); ro.observe(sc[0]); if (sc.children()[0]) ro.observe(sc.children()[0]); } else { $(window).on('resize', size); }
    setTimeout(size, 0);
    /* mouse: drag the table sideways (not when the press starts on a link or button) */
    var drag = null;
    sc.on('pointerdown.zhs', function (e) {
      var o = e.originalEvent || e; if (o.pointerType !== 'mouse' || o.button !== 0 || $(o.target).closest('a,button,input,select,textarea,.zw-ev').length) return;
      drag = { x: o.clientX, left: sc[0].scrollLeft, moved: false };
    });
    $(document).on('pointermove.zhs', function (e) {
      if (!drag) return; var o = e.originalEvent || e, dx = o.clientX - drag.x;
      if (!drag.moved && Math.abs(dx) > 5) { drag.moved = true; sc.addClass('zw-panning'); }
      if (drag.moved) { sc[0].scrollLeft = drag.left - dx; e.preventDefault(); }
    }).on('pointerup.zhs pointercancel.zhs', function () { if (drag && drag.moved) { var s = sc; setTimeout(function () { s.removeClass('zw-panning'); }, 0); } drag = null; });
    sc.on('click.zhs', function (e) { if (sc.hasClass('zw-panning')) { e.preventDefault(); e.stopPropagation(); } });
  }
  function watchHScroll() {
    var queued = false;
    function scan() { queued = false; $('.zw-hscroll').each(function () { enhanceHScroll($(this)); }); }
    new MutationObserver(function () { if (!queued) { queued = true; (window.requestAnimationFrame || setTimeout)(scan); } }).observe(document.body, { childList: true, subtree: true });
    scan();
  }
  $(function () { try { watchHScroll(); } catch (e) {} });
  if (window.ZT_TEST) window.ZT_WCA_TEST = { drawHistory: drawHistory, drawProgress: drawProgress, walkComps: walkComps };
})();
