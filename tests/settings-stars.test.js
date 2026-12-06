/* Star sync logic extracted from ztimer-ui.js settingsSync: run with node tests/settings-stars.test.js */
'use strict';
const assert = require('assert'), fs = require('fs');
const src = fs.readFileSync(__dirname + '/../ztimer-ui.js', 'utf8');
function grab(startMarker, endMarker) { const a = src.indexOf(startMarker), b = src.indexOf(endMarker, a); return src.slice(a, b); }
const canonSrc = grab('function canon(', 'function settingsSync');
const body = canonSrc + grab("var SET_KEYS", "function settingsRead()") + grab("function settingsSync(rpcFn, code) {", "window.ZT_AUTOSYNC");
function device(server) {
  const ls = {};
  const lsGet = k => (k in ls ? ls[k] : null), lsPut = (k, v) => { ls[k] = v; };
  let written = null;
  const f = new Function('lsGet', 'lsPut', 'settingsRead', 'settingsWrite', 'return (function(){' + body + '; return {settingsSync: settingsSync, starsRead: starsRead};})()');
  let dev;
  const settingsRead = () => { const o = {}; dev.starsRead(o); o.theme = 'X'; return o; };
  const settingsWrite = (m) => {
    Object.keys(m).forEach(k => {
      if (!/^s[cp]:/.test(k)) return;
      const id = k.slice(3), on = !!(m[k] && m[k].s);
      if (k[1] === 'c') { let a = JSON.parse(ls.ztWcaStars || '[]'); a = a.filter(x => x !== id); if (on) a.push(id); ls.ztWcaStars = JSON.stringify(a); }
      else { let p = JSON.parse(ls.ztWcaPStars || '[]'); p = p.filter(x => x.id !== id); if (on) p.unshift({ id, name: m[k].n }); ls.ztWcaPStars = JSON.stringify(p); }
    });
    written = m;
  };
  dev = f(lsGet, lsPut, settingsRead, settingsWrite);
  return { ls, dev, sync: () => dev.settingsSync((fn, b) => Promise.resolve(server(b)), 'CODE'), get written() { return written; } };
}
function server() {
  const cur = {};
  return function (b) { Object.keys(b.p_settings).forEach(k => { const v = b.p_settings[k]; if (!cur[k] || v.t > cur[k].t) cur[k] = { v: v.v, t: v.t }; }); return { ok: true, settings: JSON.parse(JSON.stringify(cur)), at: 1 }; };
}
(async () => {
  const srv = server(), A = device(srv), B = device(srv);
  A.ls.ztWcaStars = JSON.stringify(['Comp1']); A.ls.ztWcaPStars = JSON.stringify([{ id: '2012ABCD01', name: 'A Person' }]);
  await A.sync();
  await B.sync();
  assert.deepStrictEqual(Object.keys(B.written || {}).filter(k => /^s[cp]:/.test(k)).sort(), ['sc:Comp1', 'sp:2012ABCD01']);
  // B stars another competition meanwhile; both keep both
  B.ls.ztWcaStars = JSON.stringify(['Comp1', 'Comp2']);
  await B.sync(); await A.sync();
  assert.ok('sc:Comp2' in A.written, 'A learned about Comp2');
  // A removes Comp1: B gets "not starred"
  A.ls.ztWcaStars = JSON.stringify(['Comp2']);
  await A.sync(); await B.sync();
  assert.strictEqual(B.written['sc:Comp1'].s, 0);
  // and starring it again later wins over the old removal
  A.ls.ztWcaStars = JSON.stringify(['Comp2', 'Comp1']);
  await new Promise(r => setTimeout(r, 5)); await A.sync(); await B.sync();
  assert.strictEqual(B.written['sc:Comp1'].s, 1);
  assert.deepStrictEqual(JSON.parse(B.ls.ztWcaStars).sort(), ['Comp1', 'Comp2']);
  console.log('stars sync: 5 checks passed');
})().catch(e => { console.error('FAIL', e); process.exit(1); });
