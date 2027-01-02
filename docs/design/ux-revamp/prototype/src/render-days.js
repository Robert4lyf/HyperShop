// Draws the addendum's pictures: one phone to a picture, with its caption, for reading on a phone.
//   node render-days.js && python3 squash.py
const { chromium } = require('playwright'), fs = require('fs'), path = require('path');
const add = path.resolve(__dirname, '../../addendum'), page = path.join(add, 'index.html'), H = { 320: 640, 360: 780, 390: 844 };
const PICS = {
  '1-recipe': ['d-recipe', 'Eating days is a row, not a step', 'Add to list is still one tap.'],
  '2-choose-days': ['d-days', 'One a day, ready to change', 'Any portion can be left with no day.'],
  '3-today': ['d-today', 'Today’s portion', 'Planned and logged figures are kept apart.'],
  '4-eaten': ['d-eaten', 'After Eaten', 'Logged, one fewer left, and an Undo.'],
  '5-change': ['d-change', 'Change', 'Another amount, another day, or skip it.'],
  '6-not-logged': ['d-missed', 'A day that went by', 'Nothing is logged for you. It asks once.'],
  '7-nutrition': ['d-nutrition', 'The page’s own figures', 'As Good Food publishes them.'],
  '8-nutrition-changed': ['d-edited', 'After changing an ingredient', 'Worked out instead. Good Food’s is one tap away.'],
  '9-large-text': ['d-today', '320 dp, 200% text', 'The same screen as 3.', 320, 200],
  '10-dark': ['d-today', 'Dark theme', 'The same screen as 3.', 390, 100, 'dark'],
};
(async () => {
  const b = await chromium.launch(), face = fs.readFileSync(page, 'utf8').match(/@font-face.*\n/g).join(''), out = path.join(add, 'images'); fs.mkdirSync(out, { recursive: true });
  await Promise.all(Object.entries(PICS).map(async ([n, [scene, title, sub, w = 390, text = 100, theme = 'light']]) => {
    const p = await b.newPage({ viewport: { width: w, height: H[w] }, deviceScaleFactor: 2 }); p.on('pageerror', e => { throw e; });
    await p.goto(`file://${page}#scene=${scene}&w=${w}&text=${text}&theme=${theme}&bare=1`); await p.evaluate(() => document.fonts.ready); await p.waitForTimeout(50);
    const shot = (await p.screenshot()).toString('base64');
    await p.setViewportSize({ width: w + 48, height: 900 }); await p.goto('about:blank');
    await p.setContent(`<style>${face}body{margin:0;background:#E3EAE1;color:#171C18;font-family:Jakarta}main{padding:20px 24px 28px;width:${w}px}h1{font-size:22px;line-height:1.25;font-weight:800;letter-spacing:-.02em;margin:0}p{font-size:16px;line-height:1.4;color:#4A5449;margin:3px 0 16px}img{display:block;width:${w}px;border-radius:24px;box-shadow:0 0 0 1px #c6cfc4,0 6px 24px rgba(31,51,36,.14)}</style><main><h1>${title}</h1><p>${sub}</p><img src="data:image/png;base64,${shot}"></main>`);
    await p.evaluate(() => Promise.all([document.fonts.ready, ...[...document.images].map(i => i.decode())])); await p.locator('main').screenshot({ path: path.join(out, n + '.png') });
  }));
  await b.close(); console.log(Object.keys(PICS).length, 'pictures');
})();
