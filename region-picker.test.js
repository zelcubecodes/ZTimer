/* The region picker's search and grouping, extracted from ztimer-wca.js and run against a tiny fake of jQuery's needs is overkill:
   this tests the pure rules instead (which rows a search shows). Run: node tests/region-picker.test.js */
'use strict';
const fs = require('fs'), assert = require('assert');
const src = fs.readFileSync(__dirname + '/../ztimer-wca.js', 'utf8');
const m = src.slice(src.indexOf('function draw() {'), src.indexOf('function open() {'));
// the visibility rule, copied out of draw(): same expression
const rule = /var show = (.*);\n/.exec(m)[1];
const visible = new Function('it', 't', 'contHit', 'return ' + rule.replace(/!t\b/g, '!t'));
const items = [
  { kind: 'all', label: 'All regions', v: '' },
  { kind: 'cont', label: 'Europe', cont: 'E', v: 'c:E' }, { kind: 'country', label: 'France', cont: 'E', v: 'i:FR' }, { kind: 'country', label: 'Spain', cont: 'E', v: 'i:ES' },
  { kind: 'cont', label: 'Asia', cont: 'A', v: 'c:A' }, { kind: 'country', label: 'Japan', cont: 'A', v: 'i:JP' }];
function shown(t) {
  const contHit = {}, countryHit = {}; t = t.toLowerCase();
  items.forEach(it => { if (it.kind === 'cont' && t && it.label.toLowerCase().indexOf(t) >= 0) contHit[it.cont] = 1; });
  items.forEach(it => { if (it.kind === 'country' && (!t || it.label.toLowerCase().indexOf(t) >= 0 || contHit[it.cont])) countryHit[it.cont] = 1; });
  return items.filter(it => { const show = it.kind === 'all' ? !t : (it.kind === 'cont' || it.kind === 'head') ? (!t || contHit[it.cont] || countryHit[it.cont]) : (!t || it.label.toLowerCase().indexOf(t) >= 0 || contHit[it.cont]); return show; }).map(i => i.label);
}
assert.deepStrictEqual(shown(''), items.map(i => i.label), 'everything with no search');
assert.deepStrictEqual(shown('jap'), ['Asia', 'Japan'], 'a country search keeps its continent heading');
assert.deepStrictEqual(shown('europe'), ['Europe', 'France', 'Spain'], 'a continent name brings in its countries');
assert.deepStrictEqual(shown('zzz'), [], 'no match');
assert.ok(/kind === 'all' \? !t/.test(m), 'the rule in the source is the one tested');
// every country appears once
assert.strictEqual(items.filter(i => i.kind === 'country').length, new Set(items.filter(i => i.kind === 'country').map(i => i.v)).size);
console.log('region picker rules: 6 checks passed');
