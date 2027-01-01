// Draws every picture in ../../images from the built prototype (and the screenshots of today's app in images/today).
//   node render.js           needs Playwright and its Chromium
const { chromium } = require('playwright'), path = require('path'), fs = require('fs');
const root = path.resolve(__dirname, '../..'), img = path.join(root, 'images'), proto = 'file://' + path.join(root, 'prototype/index.html');
const H = { 320: 640, 360: 780, 390: 844 };
const SCREENS = { // name: scene, and width, text size, theme when not 390, 100%, light
  '01-shop': ['shop'], '02-shop-finished': ['shop-done'], '03-meals': ['meals'], '04-recipes': ['recipes'], '05-recipe-add-to-list': ['recipe-plan'], '06-recipe-on-list': ['recipe-list'], '07-recipe-ready': ['recipe-ready'], '08-recipe-cooked': ['recipe-cooked'],
  '09-cooking': ['cook'], '10-cooked-how-many': ['cooked'], '11-log-a-portion': ['log-sheet'], '12-two-left-one-frozen': ['meals-mixed'], '13-none-left': ['meals-finished'], '14-new-batch': ['newbatch'], '15-freeze': ['freeze-sheet'], '16-freezer': ['freezer'], '17-log-from-freezer': ['log-freezer'],
  '18-log-picker': ['picker'], '19-log-something-else': ['typed'], '20-meal-log': ['log-yesterday'], '21-logged-meal': ['meal'], '22-nutrition-to-check': ['nutrition'], '23-nutrition-done': ['nutrition-done'], '24-nutrition-line': ['line'], '25-settings': ['settings'], '26-shop-menu': ['menu'], '27-recipe-menu': ['menu-recipe'], '28-meals-empty': ['meals-empty'], '29-first-log': ['log-first'], '29b-portions-left': ['putright'],
  '30-320-shop': ['shop', 320], '31-320-meals': ['meals', 320], '32-320-recipes': ['recipes', 320], '33-320-recipe-ready': ['recipe-ready', 320], '34-320-log-a-portion': ['log-sheet', 320],
  '40-200pc-shop': ['shop', 320, 200], '41-200pc-meals-390': ['meals', 390, 200], '42-200pc-recipes': ['recipes', 320, 200], '43-200pc-log-a-portion': ['log-sheet', 390, 200], '44-200pc-nutrition': ['nutrition', 320, 200], '45-200pc-meals-320': ['meals', 320, 200],
  '50-dark-shop': ['shop', 390, 100, 'dark'], '51-dark-meals': ['meals-mixed', 390, 100, 'dark'], '52-dark-log-a-portion': ['log-sheet', 390, 100, 'dark'], '53-dark-nutrition': ['nutrition', 390, 100, 'dark'],
  ...Object.fromEntries([1, 2, 3, 4, 5, 6, 7, 8].map(i => ['flow/' + i, ['flow-' + i]])),
};
const s = n => `screens/${n}.png`, t = n => `today/${n}.png`;
const SHEETS = { // name: heading, [picture, label, line under it]..., scale
  'overview-three-tabs': ['Three tabs: Shop, Meals, Recipes', [s('01-shop'), 'Shop', 'What to buy. Same list, same one-tap ticks.'], [s('03-meals'), 'Meals', 'What is cooked, frozen, ready to cook or still to buy. Log a portion here.'], [s('04-recipes'), 'Recipes', 'Find one, add it to the list. Each says where it stands.']],
  'overview-flow-1': ['From recipe to cooked', [s('flow/1'), '1  Pick', 'Set how many it serves, then add.'], [s('flow/2'), '2  Shop', 'Tick and finish.'], [s('flow/3'), '3  Ready', 'Everything bought: it moves to Meals.'], [s('flow/4'), '4  Cooked', 'Say how many portions it made.'], .78],
  'overview-flow-2': ['From cooked to eaten', [s('flow/5'), '5  Four to eat', 'One tub for each portion made.'], [s('flow/6'), '6  Log one', 'Never more than is left.'], [s('flow/7'), '7  Two days on', 'The count carries over.'], [s('flow/8'), '8  None left', 'Only New batch starts it again.'], .78],
  'pair-01-shop': ['Shop', [s('01-shop'), 'The list', 'Aisles, ticks and Finish are unchanged. The gear moves into the menu.'], [s('02-shop-finished'), 'After Finish shopping', 'New: what is now ready to cook, and the way to it.']],
  'pair-02-tabs': ['Meals and Recipes', [s('03-meals'), 'Meals', 'New tab. One filled button: log a portion of what is cooked.'], [s('04-recipes'), 'Recipes', 'One status each, in words. Add stays one tap.']],
  'pair-03-recipe': ['A recipe', [s('05-recipe-add-to-list'), 'Not on the list', 'Servings are set before adding.'], [s('08-recipe-cooked'), 'Cooked, 3 left', 'The bar at the bottom changes with where the recipe stands.']],
  'pair-04-cook': ['Cooking', [s('09-cooking'), 'Cooking view', 'Larger type. Mark as cooked is always in reach.'], [s('10-cooked-how-many'), 'How many it made', 'Starts from the servings. Needs #122, and your yes.']],
  'pair-05-log': ['Logging a portion', [s('11-log-a-portion'), 'Log', 'Says what it leaves before you tap.'], [s('12-two-left-one-frozen'), 'Left, frozen, eaten', 'Filled: left. Blue: frozen. Ticked: eaten. Always in words too.']],
  'pair-06-none-left': ['When it runs out', [s('13-none-left'), 'None left', 'No Log meal on this card any more.'], [s('14-new-batch'), 'New batch', 'An explicit step, never a side effect of logging.']],
  'pair-06b-count': ['Getting the count right', [s('29-first-log'), 'First log of a recipe', 'Asks how many it made, as #122 does.'], [s('29b-portions-left'), 'Change portions left', 'For some given away. In the recipe’s menu.']],
  'pair-07-freezer': ['Freezer', [s('15-freeze'), 'Freeze some', 'Two to the freezer, one left to eat.'], [s('17-log-from-freezer'), 'Log from the freezer', 'The tick is on here. Today it starts off: a choice for you.']],
  'pair-08-meal-log': ['Meal log', [s('20-meal-log'), 'A day', 'Energy and protein first. No targets.'], [s('21-logged-meal'), 'A logged meal', 'Change, move or delete it.']],
  'pair-09-nutrition': ['Nutrition', [s('22-nutrition-to-check'), 'Two to check', 'Answer in place: a weight, or which one.'], [s('23-nutrition-done'), 'All counted', 'Only now does it say About.']],
  'pair-10-settings': ['Settings', [s('26-shop-menu'), 'Every tab’s menu ends in Settings', 'Named, not a bare gear.'], [s('25-settings'), 'Settings', 'One page of rows, each saying how it stands.']],
  'pair-11-small-320': ['320 dp wide', [s('31-320-meals'), 'Meals', 'Tubs drop under the count.'], [s('33-320-recipe-ready'), 'Ready to cook', 'Both actions fit side by side.']],
  'pair-12-text-200': ['200% text', [s('41-200pc-meals-390'), 'Meals, 390 dp', 'The floating button joins the page.'], [s('43-200pc-log-a-portion'), 'Log a portion, 390 dp', 'The Log button stays on screen; the rest scrolls.']],
  'pair-13-dark': ['Dark theme', [s('51-dark-meals'), 'Meals', 'The app’s own dark palette.'], [s('52-dark-log-a-portion'), 'Log a portion', '']],
  'before-after-1-find-food': ['Where is the food I cooked?', [t('recipes-after-cooking'), 'Today, just after Mark as cooked', 'Chilli drops down the list and offers Add to list. Nothing says there are portions.'], [s('03-meals'), 'Proposed', 'Meals says what is cooked and how much is left.']],
  'before-after-2-recipe': ['A recipe you are ready to cook', [t('recipe-ready'), 'Today', 'Six actions in three styles under the ingredients.'], [s('07-recipe-ready'), 'Proposed', 'The next step is pinned. The rest is in the menu, in words.']],
  'before-after-3-log': ['Logging a portion', [t('log-dialog'), 'Today', 'Nothing says how many are left. Log is a small word.'], [s('11-log-a-portion'), 'Proposed', 'Only as many as are left. One wide button.']],
  'before-after-4-small': ['320 dp, 200% text', [t('recipes-320-200'), 'Today', 'The title is cut to “Reci…” by four unnamed icons.'], [s('42-200pc-recipes'), 'Proposed', 'The title and recipe names are whole.']],
};
(async () => {
  const b = await chromium.launch(), only = process.argv[2];
  for (const d of ['screens/flow', 'sheets']) fs.mkdirSync(path.join(img, d), { recursive: true });
  const jobs = Object.entries(SCREENS).filter(([n]) => !only || n.includes(only));
  await Promise.all([1, 2, 3, 4].map(async () => { const p = await b.newPage({ deviceScaleFactor: 2 }); p.on('pageerror', e => { throw e; });
    for (let j; (j = jobs.shift());) { const [n, [scene, w = 390, text = 100, theme = 'light']] = j; await p.setViewportSize({ width: w, height: H[w] }); await p.goto('about:blank'); await p.goto(`${proto}#scene=${scene}&w=${w}&text=${text}&theme=${theme}&bare=1`); await p.evaluate(() => document.fonts.ready); await p.screenshot({ path: path.join(img, 'screens', n + '.png') }); } }));
  const face = fs.readFileSync(path.join(root, 'prototype/index.html'), 'utf8').match(/@font-face.*\n/g).join(''), esc = x => x.replace(/&/g, '&amp;').replace(/</g, '&lt;');
  const p = await b.newPage({ viewport: { width: 1000, height: 800 }, deviceScaleFactor: 1.5 }), tmp = path.join(img, '.sheet.html');
  for (const [n, [title, ...xs]] of Object.entries(SHEETS)) { if (only && !n.includes(only)) continue; const k = typeof xs.at(-1) === 'number' ? xs.pop() : 1;
    const size = f => { const d = fs.readFileSync(path.join(img, f)); return [d.readUInt32BE(16) / 2, d.readUInt32BE(20) / 2]; };
    fs.writeFileSync(tmp, `<meta charset="utf-8"><style>${face}body{margin:0;font-family:Jakarta;color:#171C18;background:#E3EAE1;display:inline-block}main{padding:28px 32px 36px}h1{font-size:26px;font-weight:800;letter-spacing:-.02em;margin:0 0 18px}.r{display:flex;gap:32px}figure{margin:0}figcaption{min-height:${k < 1 ? 74 : 72}px}b{font-size:17px}p{margin:2px 0 0;color:#4A5449;font-size:15px;line-height:1.35}img{display:block;border-radius:24px;box-shadow:0 0 0 1px #c6cfc4,0 6px 24px rgba(31,51,36,.14)}</style><main><h1>${esc(title)}</h1><div class="r">${xs.map(([f, l, c]) => { const [w, h] = size(f); return `<figure style="width:${w * k}px"><figcaption><b>${esc(l)}</b><p>${esc(c)}</p></figcaption><img src="${f}" width="${w * k}" height="${h * k}"></figure>`; }).join('')}</div></main>`);
    await p.goto('file://' + tmp); await p.evaluate(() => Promise.all([document.fonts.ready, ...[...document.images].map(i => i.decode())])); await p.locator('body').screenshot({ path: path.join(img, 'sheets', n + '.png') }); }
  fs.unlinkSync(tmp); await b.close(); console.log(Object.keys(SCREENS).length, 'screens,', Object.keys(SHEETS).length, 'sheets');
})();
