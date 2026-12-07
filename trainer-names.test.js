/* The website's trainer names and icon labels must equal the app's (TrainerSets.java). Run: node tests/trainer-names.test.js */
'use strict';
const fs = require('fs'), assert = require('assert');
const ui = fs.readFileSync(__dirname + '/../ztimer-ui.js', 'utf8');
const java = fs.readFileSync(__dirname + '/../app/src/main/java/com/hatopigeon/cubictimer/puzzle/TrainerSets.java', 'utf8');
const T_FAM = new Function(ui.slice(ui.indexOf('var T_FAM = ['), ui.indexOf('function findSet(id)')) + '; return T_FAM;')();
const T_NAMES = new Function(ui.slice(ui.indexOf('var T_NAMES = '), ui.indexOf('function findSet(id)')) + '; return T_NAMES;')();
function table(fn) { const a = java.indexOf(fn), b = java.indexOf('\n    }\n', a), m = {}; java.slice(a, b).replace(/case (\w+):\s*return "([^"]*)";/g, (_, k, v) => { m[k] = v; }); return m; }
const disp = table('public static String displayName(TrainerSubset subset)'), lab = table('public static String shortLabel(TrainerSubset subset)');
const fam = java.slice(java.indexOf('FAMILY_SETS = {'), java.indexOf('/** The sets of a family'));
const famSets = fam.split(/\/\/[^\n]*\n/).slice(1).map(b => [...b.matchAll(/TrainerSubset\.(\w+)/g)].map(m => m[1]));
assert.strictEqual(famSets.length, T_FAM.length, 'same number of families');
let n = 0;
famSets.forEach((sets, i) => {
  assert.strictEqual(sets.length, T_FAM[i][1].length, 'family ' + T_FAM[i][0] + ' has the same sets');
  sets.forEach((e, j) => {
    const id = T_FAM[i][1][j][1], want = [disp[e] || e, lab[e] || e]; if (want[0].length > 12) want[0] = want[1];
    assert.deepStrictEqual(T_NAMES[id], want, id + ' (' + e + ')'); n++;
  });
});
assert.deepStrictEqual(T_NAMES.ll, ['Last Layer', 'LL']);
assert.deepStrictEqual(T_NAMES.f2l, ['Solved Cross', 'F2L']);
assert.deepStrictEqual(T_NAMES.easyc, ['Easy Cross', 'Easy']);
assert.deepStrictEqual(T_NAMES['2gen'], ['2-gen R,U', 'R,U']);
console.log('trainer names: ' + n + ' sets match the app');
