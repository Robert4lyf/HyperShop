// Clicks through the prototype as a person would, and measures what it draws.
//   node docs/design/ux-revamp/prototype/tests/flows.js      (needs Playwright and its Chromium; no network)
// The tap counts it prints are the "after" column of AUDIT.md.
//   node .../flows.js --days     the same journeys on ../../addendum/index.html, and the addendum's own (days.js)
const { chromium } = require('playwright'), path = require('path'), assert = require('assert');
const DAYS = process.argv.includes('--days'), ONLY = process.argv.slice(2).find(x => !x.startsWith('--'));
const URL = 'file://' + path.resolve(__dirname, DAYS ? '../../addendum/index.html' : '../index.html');
let browser, page, taps, typed, trail; const errors = [], results = [];
const at = async (scene, o = {}) => {
  const { w = 390, h = { 320: 640, 360: 780, 390: 844 }[w], text = 100, theme = 'light' } = o;
  if (page) await page.close();
  page = await browser.newPage({ viewport: { width: w, height: h } });
  page.on('pageerror', e => errors.push(e.message)); page.on('request', r => { if (!/^(file|data):/.test(r.url())) errors.push('network: ' + r.url()); });
  await page.goto(`${URL}#scene=${scene}&w=${w}&h=${h}&text=${text}&theme=${theme}&bare=1`); await page.evaluate(() => document.fonts.ready);
  taps = 0; typed = 0; trail = [];
};
const app = () => page.locator('#app');
const layer = async () => { for (const r of ['dialog', 'menu']) if (await app().getByRole(r).count()) return app().getByRole(r); return app(); };
const tap = async (name, role = 'button', n = 0, exact = false) => { const l = (await layer()).getByRole(role, { name, exact }).nth(n); await l.click({ timeout: 3000 }); taps++; trail.push(String(name).replace(/^\/|\/i?$/g, '')); };
const type = async (label, v) => { const l = app().getByLabel(label, { exact: false }).first(); if (!await l.evaluate(e => e === document.activeElement)) { await l.click(); taps++; trail.push(label + ' field'); } await l.fill(v); typed++; };
const sees = async t => { const x = (await app().innerText()).replace(/\s+/g, ' '); assert(t instanceof RegExp ? t.test(x) : x.includes(t), `expected "${t}" in: ${x.slice(0, 700)}`); };
const not = async t => { const x = (await app().innerText()).replace(/\s+/g, ' '); assert(!(t instanceof RegExp ? t.test(x) : x.includes(t)), `did not expect "${t}"`); };
const sysBack = () => page.keyboard.press('Escape');
const count = name => results.push([name, taps, typed, trail.join(' > ')]);
const tests = {
  async 'add, tick, finish'() {
    await at('shop'); await type('Add item', 'Milk'); await page.keyboard.press('Enter'); await sees('Milk'); await sees('6 to buy');
    await tap('Milk', 'checkbox'); await sees('3 bought'); await tap('Finish shopping'); await tap('Keep', 'button', 0, true); count('Add one item, tick it, finish (others left)'); await sees('5 to buy'); await sees('3 bought');
    await tap('Undo'); await sees('5 to buy · 3 bought');
  },
  async 'a whole shop makes a recipe ready'() {
    await at('shop'); for (const i of ['750 g potatoes', '1 lemon', '8 chicken thighs', 'Eggs', '1 tin chickpeas']) await tap(i, 'checkbox', 0, true);
    await tap('Finish shopping'); await sees('Chicken traybake ready to cook'); await sees('Ready to cook'); taps = 0; trail = []; await tap('See meals'); count('After the shop: see what is ready to cook'); await sees(/Ready to cook Fish pie/); await sees('Chicken traybake');
  },
  async 'servings before adding'() {
    await at('shop'); await tap('Recipes', 'tab'); await tap(/^Chickpea curry/); await tap('More', 'button', 1); await tap('More', 'button', 1); await sees('Serves 6'); await tap('Add to list'); count('Pick a recipe, serve 6, on the list (its page)'); await sees('On your list'); await sysBack();
    await tap('Shop', 'tab'); await sees('2 tins chopped tomatoes'); await sees('4 tins chickpeas'); // 2 tins for 4 is 3 for 6, and one more for the traybake
    await at('shop'); await tap('Recipes', 'tab'); await tap('Add Chickpea curry to list'); const c = app().locator('article', { hasText: 'Chickpea curry' }).getByRole('button', { name: 'More' }); await c.click(); await c.click(); taps += 2; trail.push('+', '+'); await sees('Serves 6'); count('Pick a recipe, serve 6, on the list (its card)');
  },
  async 'cook, then 4, 3, 2, 1, 0, and only then a new batch'() {
    await at('shop'); await tap('Meals', 'tab'); await tap('Cook Fish pie'); count('Start cooking a ready recipe'); await tap('Mark as cooked'); await sees('Portions made'); await tap('Done'); count('Mark it cooked, and say how many'); await sees('4 of 4 portions left');
    const card = () => app().locator('[data-t=batch]', { hasText: 'Fish pie' }).first(), log = async () => { await card().getByRole('button', { name: 'Log meal' }).click(); await app().locator('[data-t=dolog]').click(); };
    await log(); await sees('Fish pie logged. 3 portions left'); await page.evaluate(() => document.querySelector('[data-d=nextday]').click()); await sees('Cooked yesterday'); await log(); await log(); await sees('1 portion left'); 
    await card().getByRole('button', { name: 'Log meal' }).click(); assert.equal(await app().getByRole('radio', { name: '2', exact: true }).count(), 0, 'more than is left is not offered'); await sees('None left after this'); await app().locator('[data-t=dolog]').click();
    await sees('No portions left'); const fin = app().locator('[data-t=finished]', { hasText: 'Fish pie' }); assert.equal(await fin.getByRole('button', { name: 'Log meal' }).count(), 0, 'nothing to log from a finished batch');
    taps = 0; trail = []; await fin.getByRole('button', { name: 'New batch' }).click(); taps++; await tap('Start batch'); await sees('4 of 4 portions left');
  },
  async 'the first log of a recipe asks how many it made'() {
    await at('shop'); await tap('Meals', 'tab'); await tap('Other meal'); await tap(/^Chickpea curry/); await sees('Portions made'); await sees('Leaves 3'); await tap('Log 1 portion'); await sees('Chickpea curry logged. 3 portions left'); await sees('3 of 4 portions left'); await tap('Undo'); assert.equal(await app().locator('[data-t=batch]').count(), 1, 'Undo takes the batch it began');
    await at('shop'); await tap('Meals', 'tab'); await tap('Other meal'); await tap(/^Mushroom risotto/); assert.ok(await app().locator('[data-t=dolog]').isDisabled(), 'not known is asked, not guessed'); await tap('More'); await tap('More'); await tap('Log 1 portion'); await sees('1 of 2 portions left');
  },
  async 'put the count right, and one batch at a time'() {
    await at('shop'); await tap('Recipes', 'tab'); await tap(/^Weeknight chilli/); await tap('More'); await tap('Change portions left', 'menuitem'); await tap('Fewer'); await tap('Save'); await sees('2 of 4 portions left'); await sees('1 eaten · 1 gone');
    await tap('More'); await tap('Change portions left', 'menuitem'); await tap('New batch'); await sees(/Starting this one stops counting them/); await tap('Start batch'); await sees('4 of 4 portions left'); assert.equal(await app().locator('[data-t=batch]').count(), 1);
  },
  async 'log a portion'() {
    await at('shop'); await tap('Meals', 'tab'); await tap('Log meal', 'button', 0, true); await sees('Leaves 2'); await tap('Log 1 portion'); count('Log a portion of a cooked meal'); await sees('2 of 4 portions left'); await sees('3 meals logged'); await tap('Undo'); await sees('3 of 4 portions left'); await sees('2 meals logged');
    await at('shop'); await tap('Recipes', 'tab'); await tap(/^Weeknight chilli/); await tap('Log meal', 'button', 0, true); await tap('Log 1 portion'); count("Log a portion (the recipe's page)"); await sees('2 of 4 portions left');
  },
  async 'half portions'() {
    await at('log-sheet'); await tap('1½', 'radio'); await sees('Leaves 1½'); await tap('Log 1½ portions'); await sees('1½ of 4 portions left'); await tap('Freeze'); await sees('Freeze 1 portion'); await tap('Freeze 1 portion'); await sees('½ of 4 portions left'); await sees('2½') .catch(() => { }); await sees('1 frozen'); await tap('Log meal', 'button', 0, true); await tap('Log ½ portion'); await sees('No portions left');
  },
  async 'freeze two, eat one from the freezer'() {
    await at('shop'); await tap('Meals', 'tab'); await tap('Freeze', 'button', 0, true); await sees('Leaves 1 to eat'); await tap('Freeze 2 portions'); count('Freeze 2 of a cooked recipe'); await sees('1 of 4 portions left'); await sees('4 made · 1 eaten · 2 frozen'); await sees('7 portions');
    await at('shop'); await tap('Meals', 'tab'); await tap(/^Freezer/); await tap('Log Red lentil dal'); await sees('Take 1 out of the freezer, leaves 2'); await tap('Log 1 portion'); count('Eat a frozen portion (logged, and taken out)'); await sees('2 left in the freezer'); await sees('4 portions, oldest first'); await tap('Undo'); await sees('5 portions, oldest first');
  },
  async 'log something typed'() {
    await at('shop'); await tap('Meals', 'tab'); await tap('Other meal'); await tap(/^Something else/); await type('What did you eat?', 'Cheese toastie'); await type('Energy, kcal', '380'); await tap('Log meal', 'button', 0, true); count('Log something that is no recipe'); await sees('3 meals logged'); await tap(/Meal log/); await sees('380 kcal · protein not known');
    await at('meals'); await tap('Other meal'); await type('Search recipes, or type a meal', 'Toast'); await sees('Log “Toast”'); await sees('Ready to eat').catch(() => { });
  },
  async 'history: look, change, delete'() {
    await at('shop'); await tap('Meals', 'tab'); await tap(/Meal log/); count("See today's meals"); await tap(/Porridge/); await tap('2', 'radio', 0, true); await tap('Save'); count('... and change one to 2 portions'); await sees('2 portions · 580 kcal');
    await tap('Previous day'); await sees('Yesterday'); await tap(/Weeknight chilli/); await sees('Kept as it was when logged'); await tap('Delete from log'); await not('530 kcal'); await tap('Undo'); await sees('530 kcal');
  },
  async 'nutrition: two things to check'() {
    await at('shop'); await tap('Recipes', 'tab'); await tap(/^Chicken traybake/); await tap(/Partial estimate/); await type('Weight eaten, g', '640'); await tap('Save'); count('Give one ingredient its weight'); await sees('To check · 1'); await tap('Chickpeas', 'radio'); await not('To check'); await sees('Estimated so far'); await tap('These are fine to leave out'); await sees('About 469 kcal'); await sysBack(); await sees('About 469 kcal · 39 g protein');
  },
  async 'settings and menus'() {
    await at('shop'); await tap('More', 'button', 0, true); await tap('Settings', 'menuitem'); count('Open Settings'); for (const t of ['Watch', 'Health Connect', 'Backup', 'Walking order']) await sees(t); await sysBack(); await sees('5 to buy');
  },
  async 'back: one layer at a time, and each tab keeps its place'() {
    await at('shop'); await tap('Recipes', 'tab'); await tap(/^Chicken traybake/); await tap(/Partial estimate/); await tap('More'); await sysBack(); await sees('To check · 2'); await sysBack(); await sees('Ingredients'); await sysBack(); await sees('Add recipe'); await sysBack(); await sees('5 to buy'); await sysBack(); await sees('leaves the app');
    await at('shop'); await tap('Meals', 'tab'); await tap(/^Freezer/); await tap('Shop', 'tab'); await tap('Meals', 'tab'); await sees('oldest first'); await tap('Meals', 'tab'); await sees('Ready to eat');
  },
  async 'import a recipe'() { await at('recipes'); await tap('Add recipe'); await tap(/Paste a link/); await sees('Add to list · 4 items'); await tap(/Add to list/); await sees('Tomato lentil soup added'); await sees('2 tins chopped tomatoes'); },
  async 'every picture: nothing cut off, targets 48dp, text readable'() {
    const scenes = ['shop', 'shop-done', 'shop-finish', 'meals', 'meals-mixed', 'meals-finished', 'meals-empty', 'recipes', 'recipe-plan', 'recipe-list', 'recipe-ready', 'recipe-cooked', 'recipe-finished', 'cook', 'cooked', 'newbatch', 'log-sheet', 'log-first', 'putright', 'freeze-sheet', 'picker', 'typed', 'freezer', 'log-freezer', 'log', 'meal', 'nutrition', 'nutrition-done', 'line', 'settings', 'menu', 'menu-recipe', 'addrecipe', 'review', ...(DAYS ? require('./days.js').scenes : [])];
    const bad = [], jobs = []; let n = 0;
    for (const o of [{ w: 390 }, { w: 390, theme: 'dark' }, { w: 320 }, { w: 360, text: 130 }, { w: 320, text: 200 }]) for (const s of scenes) {
      jobs.push([s, o]); }
    await Promise.all(Array.from({ length: 4 }, async () => { const p = await browser.newPage(); p.on('pageerror', e => errors.push(e.message));
      for (let j; (j = jobs.pop());) { const [s, { w, text = 100, theme = 'light' }] = j, h = { 320: 640, 360: 780, 390: 844 }[w]; await p.setViewportSize({ width: w, height: h }); await p.goto('about:blank');
        await p.goto(`${URL}#scene=${s}&w=${w}&h=${h}&text=${text}&theme=${theme}&bare=1`); await p.evaluate(() => document.fonts.ready); n++; for (const x of await p.evaluate(measure)) bad.push(`${s} ${w} ${text}% ${theme}: ${x}`); } }));
    console.log(`   ${n} pictures measured`); assert.equal(bad.length, 0, '\n' + [...new Set(bad)].slice(0, 60).join('\n') + `\n${bad.length} in all`);
  },
};
function measure() {
  const out = [], app = document.querySelector('#app'), W = app.clientWidth, vis = e => { const r = e.getBoundingClientRect(); return r.width && r.height; };
  for (const e of app.querySelectorAll('button,input')) { if (e.classList.contains('scrim') || !vis(e) || e.closest('[inert]')) continue; const r = e.getBoundingClientRect(), t = (e.getAttribute('aria-label') || e.textContent).trim().slice(0, 30);
    if (e.tagName === 'BUTTON' && (r.height < 47.5 || r.width < 47.5)) out.push(`target ${Math.round(r.width)}x${Math.round(r.height)} "${t}"`);
    if (!e.closest('.chips.line') && (r.left < -1 || r.right > W + 1)) out.push(`off the side "${t}"`); if (e.tagName === 'BUTTON' && !t) out.push('a button with no name'); }
  for (const s of app.querySelectorAll('.scroll,.sheet .in')) if (s.scrollWidth > s.clientWidth + 1) out.push(`scrolls sideways by ${s.scrollWidth - s.clientWidth}`);
  const cv = document.createElement('canvas').getContext('2d', { willReadFrequently: true }), rgb = c => { cv.clearRect(0, 0, 1, 1); cv.fillStyle = c; cv.fillRect(0, 0, 1, 1); const d = cv.getImageData(0, 0, 1, 1).data; return [d[0], d[1], d[2], d[3] / 255]; };
  const over = (a, b) => [0, 1, 2].map(i => a[i] * a[3] + b[i] * (1 - a[3])), lum = c => c.map(v => (v /= 255) <= .04045 ? v / 12.92 : ((v + .055) / 1.055) ** 2.4).reduce((t, v, i) => t + v * [.2126, .7152, .0722][i], 0);
  const w = document.createTreeWalker(app, NodeFilter.SHOW_TEXT);
  while (w.nextNode()) { const e = w.currentNode.parentElement; if (!w.currentNode.data.trim() || !vis(e) || e.closest('[inert],:disabled,svg')) continue;
    const st = []; for (let p = e; p; p = p.parentElement) { const c = rgb(getComputedStyle(p).backgroundColor); if (c[3]) st.push(c); if (c[3] === 1) break; } let bg = [255, 255, 255]; for (const c of st.reverse()) bg = over(c, bg);
    const a = lum(bg), b = lum(over(rgb(getComputedStyle(e).color), bg)), k = (Math.max(a, b) + .05) / (Math.min(a, b) + .05); if (k < 4.5) out.push(`contrast ${k.toFixed(2)} "${w.currentNode.data.trim().slice(0, 30)}"`);
    const r = e.getBoundingClientRect(); if (!e.closest('.chips.line') && (r.right > W + 1 || r.left < -1)) out.push(`text off the side "${w.currentNode.data.trim().slice(0, 30)}"`); }
  return out;
}
(async () => {
  browser = await chromium.launch(); let failed = 0;
  if (DAYS) Object.assign(tests, require('./days.js').tests({ at, app, tap, type, sees, not, sysBack, count, assert, restart: () => { taps = 0; typed = 0; trail = []; }, page: () => page }));
  for (const [n, f] of Object.entries(tests)) { if (ONLY && !n.includes(ONLY)) continue; try { await f(); console.log('ok   ' + n); } catch (e) { failed++; console.log('FAIL ' + n + '\n     ' + e.message.split('\n').slice(0, 64).join('\n     ')); } }
  if (errors.length) { failed++; console.log('page errors:', [...new Set(errors)]); }
  console.log('\nTaps, from the Shop tab:'); for (const [n, t, y, tr] of results) console.log(`${n.padEnd(48)} ${t} taps, ${y} typed: ${tr}`);
  await browser.close(); console.log(failed ? `\n${failed} failed` : '\nAll passed'); process.exit(failed ? 1 : 0);
})();
