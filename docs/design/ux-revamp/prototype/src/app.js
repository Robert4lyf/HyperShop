'use strict';
// HyperShop UX prototype: a clickable picture of the proposed interface with made-up data.
// Nothing here is app code: no network, no storage, nothing kept after a reload.

/* ---------- state ---------- */
let S = demo();                       // what the app would keep
let N;                                // where you are
let V = {};                           // what is typed or open on a page
const freshNav = () => ({ tab: 'shop', root: 'shop', st: { shop: [], meals: [], recipes: [] }, sheets: [], menu: null, snack: null });
N = freshNav();
const $ = (q, r = document) => r.querySelector(q);
const scrolls = {};

/* ---------- small helpers ---------- */
const esc = s => String(s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
const ic = (n, c = '') => { if (!ICONS[n]) throw Error('No icon ' + n); return `<svg class="i ${c}" viewBox="0 0 24 24" aria-hidden="true">${ICONS[n]}</svg>`; };
const num = n => { const w = Math.floor(n), h = n - w >= .5; return h ? (w ? w + '½' : '½') : String(w); };
const por = n => `${num(n)} ${n > 1 ? 'portions' : 'portion'}`;
const cap = s => s[0].toUpperCase() + s.slice(1);
const rec = id => S.recipes.find(r => r.id === id);
const left = b => b.made - b.eaten - b.frozen - (b.gone || 0);
const active = rid => { const b = lastBatch(rid); return b && left(b) > 0 ? [b] : []; }; // one batch of a recipe at a time: the newest
const lastBatch = rid => S.batches.filter(b => b.rid === rid).at(-1);
const finished = rid => { const b = lastBatch(rid); return b && left(b) === 0 ? b : null; };
const frozenOf = rid => S.freezer.filter(f => f.rid === rid).reduce((a, f) => a + f.n, 0);
const dayName = d => d === S.day ? 'Today' : d === S.day - 1 ? 'Yesterday' : d >= 0 ? DAYS[d] : PAST[-d - 1];
const dateOf = d => d >= 0 ? DAYS[d] : PAST[-d - 1];
const cooked = b => b.day === S.day ? 'Cooked today' : b.day === S.day - 1 ? 'Cooked yesterday' : 'Cooked ' + dateOf(b.day);
const art = (r, s) => `<svg class="art" width="${s}" height="${s}" viewBox="0 0 ${s} ${s}" aria-hidden="true">${LowPoly(typeof r === 'string' ? r : r.title, s, s, 44)}</svg>`;
const a = (act, ...args) => `data-a="${[act, ...args].map(esc).join('|')}"`;
const btn = (cls, act, label, icon, extra = '') => `<button class="b ${cls}" ${act} ${extra}>${icon ? ic(icon, 'i20') : ''}${label}</button>`;
const ib = (icon, label, act, extra = '') => `<button class="ib" aria-label="${esc(label)}" ${act} ${extra}>${ic(icon)}</button>`;
const stepper = (label, minus, plus, canLess = true, canMore = true, say = label) =>
  `<div class="step" role="group" aria-label="${esc(say)}">${ib('remove', 'Fewer', minus, canLess ? '' : 'disabled')}<span aria-live="polite">${label}</span>${ib('add', 'More', plus, canMore ? '' : 'disabled')}</div>`;

/* ---------- nutrition ---------- */
const NAMES = ['Energy', 'Protein', 'Carbohydrate', 'Fat', 'Fibre'];
function nutrition(r) {
  if (!r.serves) return { none: true, text: 'Set servings to see a portion' };
  if (!r.nut) return { fig: r.fig, state: 'done', check: 0, out: 0 };
  const fig = [0, 0, 0, 0, 0]; let check = 0, out = 0;
  for (const l of r.nut) { if (l.st === 'check') check++; else if (l.st === 'out') out += r.agreed ? 0 : 1; else if (l.st === 'ok') l.per.forEach((v, i) => fig[i] += v); }
  return { fig, check, out, state: check ? 'partial' : out ? 'sofar' : 'done' };
}
const LEAD = { done: 'About ', partial: 'Partial estimate: ', sofar: 'Estimated so far: ' };
const figText = (f, n = 1, lead = '') => !f ? 'Nutrition not known' : `${lead}${f[0] == null ? 'energy not known' : Math.round(f[0] * n) + ' kcal'} · ${f[1] == null ? 'protein not known' : Math.round(f[1] * n) + ' g protein'}`;
function dayFigures(d) {
  const ms = S.log.filter(m => m.day === d);
  return NAMES.map((_, i) => { const k = ms.filter(m => m.fig && m.fig[i] != null && !(m.partial)); const any = ms.filter(m => m.fig && m.fig[i] != null);
    return { v: any.length ? Math.round(any.reduce((t, m) => t + m.fig[i] * m.n, 0)) : null, partial: k.length < ms.length }; });
}

/* ---------- portion tubs: one per portion made ---------- */
function tub(kind, fill = 1, small = false) {
  const body = 'M4.5 11h29l-2.2 18.2a3.5 3.5 0 0 1-3.5 3H10.2a3.5 3.5 0 0 1-3.5-3z', lid = '<rect x="1.5" y="2" width="35" height="6.5" rx="3"';
  const st = { left: ['var(--primary)', 'none'], frozen: ['var(--ice-c)', 'var(--ice)'], eaten: ['none', 'var(--outline)'], gone: ['none', 'var(--outline)'], take: ['var(--primary-c)', 'var(--primary)'] }[kind];
  const mark = kind === 'frozen' ? `<g transform="translate(11.5 13.8) scale(.625)" fill="var(--ice)">${ICONS.ac_unit}</g>` : kind === 'eaten' ? `<g transform="translate(11.5 13.8) scale(.625)" fill="var(--on-v)">${ICONS.check}</g>` : '';
  if (fill < 1) return `<svg class="tub ${small ? 's' : ''}" viewBox="0 0 38 34"><g fill="none" stroke="${kind === 'take' ? 'var(--primary)' : 'var(--primary)'}" stroke-width="1.6">${lid}/><path d="${body}"/></g><path d="M5.7 21h26.6l-1 8.2a3.5 3.5 0 0 1-3.5 3H10.2a3.5 3.5 0 0 1-3.5-3z" fill="var(--primary)"/></svg>`;
  return `<svg class="tub ${small ? 's' : ''}" viewBox="0 0 38 34"><g fill="${st[0]}" stroke="${st[1]}" stroke-width="1.6">${lid}/><path d="${body}"/></g>${mark}</svg>`;
}
function tubs(b, take = 0, small = false, freeze = 0) {
  if (b.made > 12) return '';
  let out = ''; const keep = left(b) - take - freeze;
  for (let i = 0; i < Math.floor(keep); i++) out += tub('left', 1, small);
  if (keep % 1) out += tub('left', .5, small);
  for (let i = 0; i < Math.floor(take); i++) out += tub('take', 1, small);
  for (let i = 0; i < b.frozen + freeze; i++) out += tub('frozen', 1, small);
  for (let i = 0; i < Math.floor(b.eaten); i++) out += tub('eaten', 1, small);
  for (let i = 0; i < Math.floor(b.gone || 0); i++) out += tub('gone', 1, small);
  return `<div class="tubs" aria-hidden="true">${out}</div>`;
}
const ledger = b => [`${num(b.made)} made`, b.eaten && `${num(b.eaten)} eaten`, b.frozen && `${num(b.frozen)} frozen`, b.gone && `${num(b.gone)} gone`].filter(Boolean).join(' · ');

/* ---------- the list ---------- */
const open = () => S.items.filter(i => !i.done), bought = () => S.items.filter(i => i.done);
const amount = i => { // whole things are bought whole: 1.5 tins is 2 tins
  const n = i.parts.reduce((t, p) => t + p[1], 0), metric = /^(g|ml|kg)$/.test(i.unit), w = metric || /sp$/.test(i.unit) ? +n.toFixed(2) : Math.ceil(n - .01);
  return [w ? (i.unit === 'g' && w >= 1000 ? w / 1000 + ' kg' : metric ? `${w} ${i.unit}` : w) : '', metric || !i.unit ? '' : w > 1 && !/sp$/.test(i.unit) ? i.unit + 's' : i.unit, i.name].filter(Boolean).join(' ');
};
const label = i => i.parts.length === 1 && i.parts[0][0] === null && i.parts[0][1] === 1 && !i.unit ? cap(i.name) : cap(amount(i));
const toBuyFor = rid => open().filter(i => i.parts.some(p => p[0] === rid)).length;
function putOnList(r, n) {
  r.onList = n || 1; const k = r.serves && n ? n / r.serves : 1;
  for (const [, aisle, amt, unit, name] of r.ing) if (amt) {
    const f = S.items.find(i => i.name === name && i.unit === unit && !i.done);
    if (f) f.parts.push([r.id, amt * k]); else S.items.push({ id: ++S.uid, aisle, name, unit, parts: [[r.id, amt * k]] });
  }
}
function takeOffList(r) { r.onList = null; for (const i of S.items) if (!i.done) i.parts = i.parts.filter(p => p[0] !== r.id); S.items = S.items.filter(i => i.parts.length); }

/* ---------- pieces used on more than one page ---------- */
const head = (title, sub, acts = '', back = false) => `<header class="top ${back ? 'back' : ''}">${back ? ib('arrow_back', 'Back', a('back')) : ''}<div class="t"><h1 class="${back ? 'tl' : 'hl'}">${title}</h1>${sub ? `<p class="bm q">${sub}</p>` : ''}</div>${acts}</header>`;
const more = m => ib('more_vert', 'More', a('menu', m), 'aria-haspopup="menu"');
const sec = (t, right = '') => `<div class="sec"><h2>${t}</h2>${right}</div>`;
function recipeState(r) {
  const b = active(r.id), fz = frozenOf(r.id), out = [];
  if (b.length) out.push(`<span class="meta g">${ic('restaurant', 'i18')}${por(b.reduce((t, x) => t + left(x), 0))} left</span>`);
  if (r.ready) out.push(`<span class="meta g">${ic('soup_kitchen', 'i18')}Ready to cook</span>`);
  if (fz) out.push(`<span class="meta ice">${ic('ac_unit', 'i18')}${fz} frozen</span>`);
  return out;
}
function batchCard(b, onRecipe = false) {
  const r = rec(b.rid), l = left(b);
  return `<section class="card" data-t="batch" aria-label="${esc(r.title)}, ${por(l)} left of ${num(b.made)}">
    ${onRecipe ? '' : `<button style="display:flex;gap:12px;align-items:center;width:100%;min-height:48px" ${a('recipe', r.id)}>${art(r, 52)}<span style="flex:1;min-width:0"><span class="tm" style="display:block">${r.title}</span><span class="bm q">${cooked(b)}</span></span></button>`}
    <div style="display:flex;align-items:flex-end;justify-content:space-between;gap:10px 8px;flex-wrap:wrap;margin:${onRecipe ? 0 : 12}px 0 ${onRecipe ? 2 : 14}px">
      <p style="display:flex;align-items:baseline;gap:6px"><span class="big g">${num(l)}</span><span class="tm">of ${num(b.made)} portions left</span></p>${tubs(b)}</div>
    ${onRecipe || b.frozen ? `<p class="bm q" style="margin:${onRecipe ? 8 : -6}px 0 ${onRecipe ? 0 : 10}px">${onRecipe ? cooked(b) + ' · ' : ''}${ledger(b)}</p>` : ''}
    ${onRecipe ? '' : `<div class="acts">${btn('f grow', a('log', 'batch', b.id), 'Log meal', 'restaurant', 'style="flex:1 1 130px"')}${btn('t', a('freeze', b.id), 'Freeze', 'ac_unit', 'style="flex:1 1 110px"')}</div>`}
  </section>`;
}
const doneCard = (b, onRecipe) => `<section class="card" data-t="finished"><div style="display:flex;align-items:center;gap:8px 12px;flex-wrap:wrap">
    ${onRecipe ? `<div style="flex:1 1 150px"><p class="tm">No portions left</p><p class="bm q">${ledger(b)}</p></div>` : `<button style="flex:1 1 180px;display:flex;gap:12px;align-items:center;min-height:48px" ${a('recipe', b.rid)}>${art(rec(b.rid), 40)}<span><span class="tm" style="display:block">${rec(b.rid).title}</span><span class="bm q">No portions left</span></span></button>`}${tubs(b, 0, true)}</div>
    <div class="acts" style="margin:${onRecipe ? 10 : 12}px 0 0">${btn('t wide', a('newbatch', b.rid), 'New batch', 'add')}</div></section>`;

/* ---------- pages ---------- */
const PAGES = {
  shop() {
    const o = open(), b = bought(), tot = S.items.length, ready = S.recipes.filter(r => r.ready);
    const by = Object.keys(AISLES).map(k => [k, o.filter(i => i.aisle === k)]).filter(x => x[1].length);
    return { tabs: 1, html: `<header class="top"><div class="t"><h1 class="hl">${tot ? `${o.length} to buy${b.length ? ` · ${b.length} bought` : ''}` : 'Shopping list'}</h1>${tot ? `<div class="prog" aria-hidden="true"><i style="width:${100 * b.length / tot}%"></i></div>` : ''}</div>${more('shop')}</header>
      <form class="field" data-f="add">${ic('add', 'g')}<input data-i="add" aria-label="Add item" placeholder="Add item" value="${esc(V.add || '')}" autocomplete="off" enterkeyhint="done">${V.add ? `<button class="b x" type="submit">Add</button>` : ''}</form>
      ${V.addFocus && !V.add ? `<div class="chips line" aria-label="Your usual">${USUAL.filter(u => !S.items.some(i => i.name === u.toLowerCase() && !i.done)).map(u => `<button class="chip" ${a('usual', u)}>${ic('add', 'i18')}${u}</button>`).join('')}</div>` : ''}
      <div class="scroll" data-s="shop">
      ${tot ? by.map(([k, is]) => { const [n, h, s, i] = AISLES[k]; return `<section class="grp" style="--c:var(--a${k});--cc:var(--b${k})"><div class="row hd"><span class="badge" style="background:var(--c);color:var(--cc)">${ic(i)}</span><h2 class="ts m">${n}</h2><span class="ts q" style="padding-right:8px">${is.length} to buy</span></div>${is.map(itemRow).join('')}</section>`; }).join('')
        + (b.length ? `<section class="grp" style="--c:var(--primary);--cc:var(--on-primary)"><button class="row hd" ${a('bought')} aria-expanded="${!!V.bought}"><span class="badge" style="background:var(--primary);color:var(--on-primary);border-radius:12px">${ic('check')}</span><span class="ts m">Bought</span><span class="ts q">${b.length} ${b.length > 1 ? 'items' : 'item'}</span>${ic(V.bought ? 'expand_less' : 'expand_more')}</button>${V.bought ? b.map(itemRow).join('') : ''}</section>` : '')
        : `${ready.length ? '' : `<div class="empty"><p class="tl">Nothing on the list</p><p class="bl q">Add an item above, or pick a recipe.</p>${btn('o', a('tab', 'recipes'), 'Choose recipes', 'menu_book')}</div>`}
          ${ready.length ? `${sec('Ready to cook')}<div class="grp">${ready.map(r => `<button class="row" ${a('recipe', r.id)}>${art(r, 40)}<span class="tm m">${r.title}</span>${ic('chevron_right', 'q')}</button>`).join('')}</div><div class="pad" style="margin-top:6px">${btn('t', a('tab', 'meals'), 'See meals', 'restaurant')}</div>` : ''}`}
      <div style="height:16px"></div></div>
      ${tot ? `<div class="bar">${btn('f lg wide', a('finish'), 'Finish shopping', 'done_all', b.length ? '' : 'disabled')}</div>` : ''}` };
  },
  meals() {
    const now = S.batches.filter(b => lastBatch(b.rid) === b), act = now.filter(b => left(b) > 0), done = now.filter(b => left(b) === 0 && b.endDay === S.day);
    const ready = S.recipes.filter(r => r.ready), list = S.recipes.filter(r => r.onList), fz = S.freezer.reduce((t, f) => t + f.n, 0);
    const ms = S.log.filter(m => m.day === S.day), f = dayFigures(S.day), none = !act.length && !done.length && !ready.length && !list.length;
    const lbl = act.length ? 'Other meal' : 'Log meal', big = document.documentElement.dataset.text === '200'; // at 200% a floating button would sit on the portions
    return { tabs: 1, fab: big ? '' : btnFab(lbl, a('picker'), act.length), html: `${head('Meals', '', more('meals'))}<div class="scroll" data-s="meals">
      <button class="strip" ${a('go', 'log')}><span class="m"><span class="ts" style="display:block">Today · ${ms.length ? `${ms.length} ${ms.length > 1 ? 'meals' : 'meal'} logged` : 'nothing logged'}</span>${ms.length ? `<span class="bm q">${f[0].v == null ? 'Energy not known' : f[0].v + ' kcal'}${f[0].partial ? ', partial' : ''} · ${f[1].v == null ? 'protein not known' : f[1].v + ' g protein'}${f[1].partial ? ', partial' : ''}</span>` : ''}</span><span class="ts g meta">Meal log${ic('chevron_right')}</span></button>
      ${act.length || done.length || fz ? sec('Ready to eat') : '<div style="height:8px"></div>'}${act.map(b => batchCard(b)).join('')}${done.map(b => doneCard(b)).join('')}
      <div class="grp"><button class="row" ${a('go', 'freezer')}><span class="ice">${ic('ac_unit')}</span><span class="tm m">Freezer</span><span class="bm q">${fz ? por(fz) : 'empty'}</span>${ic('chevron_right', 'q')}</button></div>
      ${big ? `<div style="padding:0 16px 6px">${btn('t wide', a('picker'), lbl, 'add')}</div>` : ''}
      ${ready.length ? `${sec('Ready to cook')}<div class="grp">${ready.map(r => `<div class="row" style="padding:0 12px 0 0;min-height:68px;flex-wrap:wrap"><button class="m" style="display:flex;gap:12px;align-items:center;padding:8px 0 8px 12px;min-width:150px;flex:1 1 150px" ${a('recipe', r.id)}>${art(r, 52)}<span><span class="tm" style="display:block">${r.title}</span><span class="bm q">${r.serves ? 'Serves ' + (r.cookFor || r.serves) : 'Servings not set'}</span></span></button>${btn('t', a('cook', r.id), 'Cook', '', `aria-label="Cook ${esc(r.title)}"`)}</div>`).join('')}</div>` : ''}
      ${list.length ? `${sec('On your list')}<div class="grp">${list.map(r => `<button class="row" style="padding-left:12px" ${a('recipe', r.id)}>${art(r, 40)}<span class="m"><span class="tm" style="display:block">${r.title}</span><span class="bm q">${toBuyFor(r.id)} to buy${r.serves ? ` · serves ${r.onList}` : ''}</span></span>${ic('chevron_right', 'q')}</button>`).join('')}</div>` : ''}
      ${none ? `<div class="empty"><p class="tl">Nothing cooked yet</p><p class="bl q">A recipe shows here once everything for it is bought.</p>${btn('t', a('tab', 'recipes'), 'Choose a recipe', 'menu_book')}</div>` : ''}
      <div style="height:88px"></div></div>` };
  },
  recipes() {
    const q = (V.find || '').toLowerCase(), rs = S.recipes.filter(r => (!q || r.title.toLowerCase().includes(q) || r.ing.some(i => i[0].toLowerCase().includes(q))) && (!V.rated || r.stars >= 4));
    return { tabs: 1, fab: btnFab('Add recipe', a('addrecipe')), html: `${head('Recipes', '', more('recipes'))}
      <label class="field">${ic('search', 'q')}<input data-i="find" type="search" aria-label="Search recipes or ingredients" placeholder="Search recipes" value="${esc(V.find || '')}"></label>
      <div class="chips line"><button class="chip" ${a('toggle', 'sort')}>${V.sort ? 'Most used' : 'Last added'}${ic('expand_more', 'i18')}</button><button class="chip" aria-pressed="${!!V.rated}" ${a('toggle', 'rated')}>4★ and up</button><button class="chip" ${a('same', 'Collections')}>Collections${ic('expand_more', 'i18')}</button></div>
      <div class="scroll" data-s="recipes">${rs.length ? `<div class="grp">${rs.map(r => {
        const st = recipeState(r), onl = r.onList;
        return `<article class="row" style="flex-wrap:wrap;gap:0 8px;padding:0 12px 0 0;min-height:72px"><button style="display:flex;gap:12px;align-items:center;flex:1 1 180px;min-width:0;padding:10px 0 10px 12px" ${a('recipe', r.id)}>${art(r, 52)}<span style="min-width:0;flex:1"><span class="tm" style="display:block">${r.title}</span><span class="bm q dots">${st.length ? st.join('') : onl ? `<span>${toBuyFor(r.id)} to buy</span>` : `<span>${r.serves ? 'Serves ' + r.serves : 'Servings not set'}</span>`}</span></span></button>
          ${onl ? `<div style="flex:1 0 100%;display:flex;flex-wrap:wrap;align-items:center;justify-content:space-between;padding:0 0 6px 16px;margin-right:-8px;gap:0 6px"><span class="meta g ts">${ic('check', 'i20')}On your list</span>${r.serves ? stepper('Serves ' + onl, a('resize', r.id, -1), a('resize', r.id, 1), onl > 1) : btn('x', a('setserves', r.id), 'Set servings')}</div>` : r.ready || active(r.id).length ? '' : btn('t', a('add', r.id), 'Add', 'shopping_cart', `aria-label="Add ${esc(r.title)} to list" style="padding:6px 14px"`)}</article>`; }).join('')}</div>` : `<div class="empty"><p class="tl">No matches</p></div>`}<div style="height:88px"></div></div>` };
  },
  recipe({ id }) {
    const r = rec(id), act = active(id), fin = finished(id), n = nutrition(r), fz = frozenOf(id), goes = S.recipes.filter(x => x.id !== id && x.ing.some(i => r.ing.some(j => j[4] && j[4] === i[4]))).slice(0, 2);
    const srv = V.srv?.[id] ?? r.serves; let bar;
    if (act.length) bar = btn('f lg grow', a('log', 'batch', act[0].id), 'Log meal', 'restaurant') + btn('t lg', a('freeze', act[0].id), 'Freeze', 'ac_unit');
    else if (r.ready) bar = btn('f lg grow', a('cook', id), 'Cook', 'soup_kitchen') + btn('x', a('cooked', id), 'Mark as cooked');
    else if (r.onList) bar = `<span class="meta g ts grow">${ic('check')}On your list</span>${r.serves ? stepper('Serves ' + r.onList, a('resize', id, -1), a('resize', id, 1), r.onList > 1) : btn('x', a('setserves', id), 'Set servings')}`;
    else bar = (r.serves ? stepper('Serves ' + srv, a('srv', id, -1), a('srv', id, 1), srv > 1) : btn('x', a('setserves', id), 'Set servings')) + btn('f lg grow', a('add', id, srv || ''), 'Add to list', 'shopping_cart');
    return { bar, html: `${head('', '', more('recipe:' + id), true)}<div class="scroll" data-s="recipe-${id}">
      <div class="pad" style="display:flex;gap:14px;align-items:center;margin-bottom:14px">${art(r, 72)}<div style="min-width:0"><h1 class="hl">${r.title}</h1><p class="bm q">${[r.serves ? 'Serves ' + r.serves : 'Servings not set', r.site].filter(Boolean).join(' · ')}</p></div></div>
      ${act.map(b => batchCard(b, true)).join('')}${fin ? doneCard(fin, true) : ''}
      ${r.ready ? `<p class="pad meta g ts" style="margin-bottom:10px">${ic('soup_kitchen', 'i20')}Ready to cook</p>` : ''}
      ${fz ? `<p class="pad meta ice ts" style="margin-bottom:10px;display:flex">${ic('ac_unit', 'i20')}${por(fz)} in the freezer</p>` : ''}
      <div class="grp"><button class="row" ${n.none ? a('setserves', id) : a('nutrition', id)}><span class="m"><span class="tm" style="display:block">${n.none ? 'Nutrition not worked out' : figText(n.fig, 1, LEAD[n.state])}</span><span class="bm ${n.check ? 'w' : 'q'}">${n.none ? n.text : n.check ? `${n.check} ${n.check > 1 ? 'ingredients' : 'ingredient'} to check` : n.out ? `${n.out} left out` : 'Nutrition per portion'}</span></span>${ic('chevron_right', 'q')}</button></div>
      ${sec('Ingredients', r.ready ? '' : btn('x', a('cook', id), 'Cooking view', 'soup_kitchen', 'style="margin:-6px -8px -6px 0"'))}<ul class="ing pad bl">${r.ing.map(i => `<li><span>${i[0]}</span></li>`).join('')}</ul>
      ${sec('Method')}<ol class="meth pad bl">${r.meth.map(m => `<li><span>${m}</span></li>`).join('')}</ol>
      ${goes.length ? `${sec('Goes well with')}<div class="grp">${goes.map(g => `<button class="row" style="padding-left:12px" ${a('recipe', g.id)}>${art(g, 40)}<span class="m"><span class="tm" style="display:block">${g.title}</span><span class="bm q">Shares ${g.ing.filter(i => r.ing.some(j => j[4] && j[4] === i[4])).map(i => i[4]).join(', ')}</span></span>${ic('chevron_right', 'q')}</button>`).join('')}</div>` : ''}
      ${sec('Your notes')}<div class="pad"><div role="group" aria-label="Rating" style="display:flex;margin:-4px 0 4px -12px">${[1, 2, 3, 4, 5].map(s => `<button class="ib ${s <= r.stars ? 'g' : 'q'}" aria-label="${s} ${s > 1 ? 'stars' : 'star'}" aria-pressed="${s === r.stars}" ${a('star', id, s)}>${ic(s <= r.stars ? 'star' : 'star_outline')}</button>`).join('')}</div>
        <p class="bl ${r.note ? '' : 'q'}">${r.note || 'No cooking notes yet.'}</p><div class="acts" style="margin:8px 0 20px">${btn('o', a('same', 'Notes'), r.note ? 'Edit notes' : 'Add notes', 'edit_note')}${btn('o', a('same', 'Choose a photo'), 'Photo', 'photo_camera')}${btn('o', a('same', 'Collections'), 'Collections', 'bookmark_border')}</div></div></div>` };
  },
  cook({ id }) {
    const r = rec(id), n = V.cookN ?? r.cookFor ?? r.serves, k = r.serves ? n / r.serves : 1;
    const line = s => k === 1 ? s : s.replace(/^(\d+)/, (m, d) => +(d * k).toFixed(1));
    return { bar: btn('f lg wide', a('cooked', id, n || ''), 'Mark as cooked', 'check'), html: `${head(r.title, '', '', true)}<div class="scroll" data-s="cook-${id}">
      ${r.serves ? `<div style="padding:0 8px 4px">${stepper('Cooking for ' + n, a('cookn', -1), a('cookn', 1), n > 1)}</div>` : ''}
      ${sec('Ingredients')}<ul class="ing pad" style="font-size:var(--t20);line-height:1.4;font-weight:500">${r.ing.map(i => `<li><span>${line(i[0])}</span></li>`).join('')}</ul>
      ${sec('Method')}<ol class="meth pad" style="font-size:var(--t20);line-height:1.45;font-weight:500">${r.meth.map(m => `<li><span>${m}</span></li>`).join('')}</ol>
      ${r.note ? `${sec('Your notes')}<p class="pad bl">${r.note}</p>` : ''}<div style="height:24px"></div></div>` };
  },
  freezer() {
    const t = S.freezer.reduce((x, f) => x + f.n, 0);
    return { tabs: 1, fab: btnFab('Add to freezer', a('picker', 'freeze')), html: `${head('Freezer', t ? `${por(t)}, oldest first` : '', '', true)}<div class="scroll" data-s="freezer">${t ? S.freezer.map(f => `<section class="card" data-t="frozen"><div style="display:flex;gap:12px;align-items:center">${art(f.name, 52)}<div style="flex:1;min-width:0"><h2 class="tm">${f.name}</h2><p class="bm q">Frozen ${f.on}${f.ago ? ' · ' + f.ago : ''}</p></div></div>
      <div style="display:flex;align-items:center;justify-content:space-between;gap:4px 8px;flex-wrap:wrap;margin:8px 0 0 -12px">${stepper(por(f.n), a('fz', f.id, -1), a('fz', f.id, 1))}${btn('t', a('log', 'freezer', f.id), 'Log meal', 'restaurant', `aria-label="Log ${esc(f.name)}"`)}</div></section>`).join('') : `<div class="empty"><p class="tl">Nothing in the freezer</p><p class="bl q">Freeze portions of a cooked meal, or add something here.</p></div>`}<div style="height:88px"></div></div>` };
  },
  log() {
    const d = V.logDay ?? S.day, ms = S.log.filter(m => m.day === d).sort((x, y) => x.time < y.time ? -1 : 1), f = dayFigures(d);
    const big = (x, u, n) => `<div><p class="num">${x.v == null ? 'Not known' : x.v + u}</p><p class="bm q">${n}${x.partial && x.v != null ? ', partial' : ''}</p></div>`;
    return { tabs: 1, fab: btnFab('Log meal', a('picker')), html: `${head('Meal log', '', '', true)}<div class="scroll" data-s="log">
      <div style="display:flex;align-items:center;padding:0 4px 6px">${ib('chevron_left', 'Previous day', a('logday', -1), d <= -2 ? 'disabled' : '')}<button class="tm" style="flex:1;text-align:center;min-height:48px" ${a('same', 'The date picker')}>${d >= S.day - 1 ? dayName(d) + ' · ' : ''}${dateOf(d)}</button>${ib('chevron_right', 'Next day', a('logday', 1), d >= S.day ? 'disabled' : '')}</div>
      ${ms.length ? `<section class="card" aria-label="Logged"><p class="ts q" style="margin-bottom:8px">Logged · ${ms.length} ${ms.length > 1 ? 'meals' : 'meal'}</p><div class="figs">${big(f[0], ' kcal', 'Energy')}${big(f[1], ' g', 'Protein')}</div><hr class="hr" style="margin:12px 0 8px">${[2, 3, 4].map(i => `<div class="kv bm"><span class="q">${NAMES[i]}</span><span class="ts">${f[i].v == null ? 'Not known' : f[i].v + ' g'}${f[i].partial && f[i].v != null ? ', partial' : ''}</span></div>`).join('')}</section>
      <div class="grp">${ms.map(m => `<button class="row" style="align-items:flex-start;padding:12px 8px 12px 16px;flex-wrap:wrap;gap:2px 14px" ${a('meal', m.id)}><span class="ts q" style="min-width:42px;padding-top:2px">${m.time}</span><span style="flex:1 1 180px;min-width:0"><span class="tm" style="display:block">${m.name}</span><span class="bm q">${por(m.n)} · ${figText(m.fig, m.n, m.partial ? 'partial, ' : '')}${m.from === 'freezer' ? ' · from the freezer' : ''}</span></span></button>`).join('')}</div>` : `<div class="empty"><p class="tl">Nothing logged</p></div>`}<div style="height:88px"></div></div>` };
  },
  nutrition({ id }) {
    const r = rec(id), n = nutrition(r), f = n.fig;
    const lines = r.nut ? r.nut.map((l, i) => ({ ...l, i, text: r.ing[i][0] })) : r.ing.map((g, i) => ({ st: /to serve|handful/i.test(g[0]) ? 'quiet' : 'ok', i, text: g[0], food: 'Matched in the food table' }));
    const grp = s => lines.filter(l => l.st === s);
    return { html: `${head('Nutrition', r.title, '', true)}<div class="scroll" data-s="nut-${id}">
      <section class="card"><p class="ts ${n.check ? 'w' : 'q'}">${{ done: 'Nutrition', partial: 'Partial estimate', sofar: 'Estimated so far' }[n.state]} per portion</p><div class="figs" style="margin:6px 0 4px"><div><p class="num">${n.state === 'done' ? 'About ' : ''}${f[0]} kcal</p><p class="bm q">Energy</p></div><div><p class="num">${f[1]} g</p><p class="bm q">Protein</p></div></div>
        <p class="bm q">${f[2]} g carbohydrate · ${f[3]} g fat · ${f[4]} g fibre</p></section>
      ${grp('check').length ? `${sec(`To check · ${grp('check').length}`)}<div class="grp">${grp('check').map(l => `<div class="row" style="flex-direction:column;align-items:stretch;gap:8px;padding:12px 16px"><div><p class="tm">${l.text}</p><p class="bm w meta">${ic('error_outline', 'i18')}${l.why}</p></div>${l.ask === 'which' ? `<div class="chips" role="radiogroup" aria-label="Which one?">${l.opts.map(o => `<button class="chip" role="radio" aria-checked="false" ${a('which', id, l.i, o)}>${o}</button>`).join('')}</div>` : `<form data-f="weight|${id}|${l.i}" style="display:flex;gap:10px;align-items:stretch;flex-wrap:wrap"><label class="tf" style="flex:1 1 150px"><span>Weight eaten, g</span><input data-i="grams" inputmode="numeric" value="${esc(V.grams || '')}"></label><button class="b t" type="submit">Save</button></form><p class="bs q" style="margin-top:-2px">All of it, without bone or skin.</p>`}<button class="ll g" style="min-height:48px;margin-bottom:-8px;align-self:flex-start" ${a('line', id, l.i)}>More choices</button></div>`).join('')}</div>` : ''}
      ${grp('out').length ? `${sec('Left out')}<div class="grp">${grp('out').map(l => `<button class="row" ${a('line', id, l.i)}><span class="m"><span class="tm" style="display:block">${l.text}</span><span class="bm q">${l.why}</span></span>${ic('chevron_right', 'q')}</button>`).join('')}<div class="row">${r.agreed ? `<span class="bm q m">You agreed to leave this out</span>${btn('x', a('agree', id), 'Undo')}` : btn('x', a('agree', id), 'These are fine to leave out', 'check', 'style="margin-left:-12px"')}</div></div>` : ''}
      ${grp('ok').length ? `${sec('Counted')}<div class="grp">${grp('ok').map(l => `<button class="row" ${a('line', id, l.i)}><span class="m"><span class="tm" style="display:block">${l.text}</span><span class="bm q">${l.food}${l.g ? ` · ${l.g} g · ${l.per[0] * r.serves} kcal` : ''}${l.src ? ' · ' + l.src : ''}</span></span>${ic('chevron_right', 'q')}</button>`).join('')}</div>` : ''}
      <div class="grp"><button class="row" ${a('same', 'Portions made')}><span class="m"><span class="tm" style="display:block">Worked out for ${r.serves} portions</span><span class="bm q">The recipe serves ${r.serves}</span></span><span class="ts g">Change</span></button></div>
      <p class="pad bs q" style="padding-bottom:24px">Food values: CoFID 2021, Public Health England (Open Government Licence). Typical weights: USDA FoodData Central. An estimate, not a measurement.</p></div>` };
  },
  settings() {
    const row = (t, s, i) => `<button class="row" ${a('same', t)}><span class="q">${ic(i)}</span><span class="m"><span class="tm" style="display:block">${t}</span>${s ? `<span class="bm q">${s}</span>` : ''}</span>${ic('chevron_right', 'q')}</button>`;
    const g = (t, rows) => `${sec(t)}<div class="grp">${rows.map(r => row(...r)).join('')}</div>`;
    return { html: `${head('Settings', '', '', true)}<div class="scroll" data-s="settings">
      ${g('Shopping', [['Walking order', 'The aisles, in the order you walk them', 'route'], ['Units', 'Metric', 'straighten'], ['Always at home', 'Olive oil, pepper, salt, water', 'home'], ['Ingredient library', '', 'grass']])}
      ${g('Meals', [['Health Connect', 'Off', 'favorite_border'], ['Your usual foods', 'Foods and weights remembered for nutrition', 'restaurant']])}
      ${g('Recipes', [['Claude', 'Key saved. Used only while you review an import', 'key']])}
      ${g('Phone and watch', [['Watch', 'Forerunner 245, synced 18:32', 'watch'], ['Backup', 'Last saved file: 3 January', 'save'], ['Appearance', 'Same as the phone', 'palette'], ['Advanced', '', 'tune']])}<div style="height:24px"></div></div>` };
  },
  review() {
    const on = REVIEW.filter((_, i) => !(V.off || { 4: 1 })[i]).length, n = V.revN ?? 4;
    return { bar: btn('f lg wide', a('import'), `Add to list · ${on} items`, 'add'), html: `${head('Tomato lentil soup', 'example.com', '', true)}<div class="scroll" data-s="review"><div style="padding:0 8px 8px">${stepper('Serves ' + n, a('revn', -1), a('revn', 1), n > 1)}</div>
      <div class="grp">${REVIEW.map((x, i) => `<button class="row check" role="checkbox" aria-checked="${!(V.off || { 4: 1 })[i]}" ${a('off', i)}><i>${ic('check', 'i18')}</i><span class="m"><span class="tm" style="display:block">${cap(x[3])}</span><span class="bm q">${x[4] || `${Math.ceil(x[1] * n / 4)} ${x[2]}${x[2] === 'tin' ? 's' : ''}`}</span></span></button>`).join('')}</div></div>` };
  },
};
const REVIEW = [['TINS_JARS', 2, 'tin', 'chopped tomatoes'], ['PASTA_RICE_GRAINS', 150, 'g', 'red lentils'], ['PRODUCE', 2, '', 'onions'], ['PRODUCE', 3, '', 'carrots'], ['SPICES', 1, 'tsp', 'salt', 'At home']];
const itemRow = i => `<div class="row ${i.done ? 'done' : ''}" data-item="${esc(i.name)}"><button class="tick" role="checkbox" aria-checked="${!!i.done}" aria-label="${esc(label(i))}" ${a('tick', i.id)}><i>${i.done ? ic('check', 'i20') : ''}</i></button><button class="m" style="min-height:48px;display:flex;align-items:center;gap:8px" ${a('item', i.id)}><span class="m"><span class="tm" style="display:block">${label(i)}</span>${i.pack && !i.done ? `<span class="bm q">${i.pack}</span>` : ''}</span>${i.done ? '' : ic('chevron_right', 'q')}</button></div>`;
const btnFab = (t, act, quiet) => `<button class="fab ${quiet ? 'c' : ''}" ${act}>${ic('add')}<span>${t}</span></button>`;

/* ---------- sheets ---------- */
const sheet = (title, sub, body, foot) => `<div class="grab" aria-hidden="true"></div><div class="in"><div><h2 class="tl">${title}</h2>${sub ? `<p class="bm q">${sub}</p>` : ''}</div>${body}</div>${foot ? `<div class="ft">${foot}</div>` : ''}`;
const OTHER = `<button class="chip" ${a('same', 'Typing another number')}>Other</button>`;
const radios = (name, opts, cur, act, last = '') => `<div class="chips" role="radiogroup" aria-label="${name}">${opts.map(([v, t, dis]) => `<button class="chip" role="radio" aria-checked="${v === cur}" ${dis ? 'disabled' : ''} ${a(act, v)}>${t}</button>`).join('')}${last}</div>`;
const when = s => `<div><p class="ts" style="margin-bottom:6px">When</p>${s.pick ? radios('Day', [S.day, S.day - 1, S.day - 2].map(d => [d, d >= S.day - 1 ? dayName(d) : dateOf(d)]), s.day, 'setday') : `<div class="chips"><button class="chip" ${a('pickday')}>${ic('calendar_today', 'i18')}${dayName(s.day)}</button><button class="chip" ${a('same', 'The time picker')}>${ic('schedule', 'i18')}${s.time}</button></div>`}</div>`;
const madeRow = (n, act) => `<div style="display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:4px 12px"><p class="tm">Portions made</p>${stepper(`<b class="num" style="display:inline-block;min-width:1.4em;text-align:center">${n ?? '?'}</b>`, a(act, -1), a(act, 1), n > 1, !(n >= 99), n ? `${n} portions made` : 'Portions made, not said yet')}</div>`;
const SHEETS = {
  log(s) {
    const b = s.src === 'batch' && S.batches.find(x => x.id === s.id), f = s.src === 'freezer' && S.freezer.find(x => x.id === s.id);
    const first = s.src === 'recipe', max = b ? left(b) : f ? f.n : first ? s.made ?? 0 : Infinity, rest = max - (f && !Number.isInteger(s.n) ? 0 : s.n);
    const opts = [.5, 1, 1.5, 2, 3].filter(n => n <= max || n <= 2 && max === Infinity).map(n => [n, num(n)]);
    const n = s.rid && !f ? nutrition(rec(s.rid)) : null, fig = f ? f.fig : n && !n.none ? n.fig : null;
    return sheet(s.name, b ? `${cooked(b)} · ${por(max)} left` : f ? `From the freezer · frozen ${f.on}` : '', `
      ${first ? madeRow(s.made, 'mk') : ''}<div><p class="ts" style="margin-bottom:6px">Portions ${first ? 'eaten' : ''}</p>${radios('Portions', first && !max ? [[1, '1']] : opts, s.n, 'setn', OTHER)}</div>
      ${first && max ? `<div style="display:flex;align-items:center;gap:8px 14px;flex-wrap:wrap">${tubs({ made: max, eaten: 0, frozen: 0 }, s.n, true)}<p class="ts" data-t="leaves">${rest ? `Leaves ${num(rest)}` : 'None left after this'}</p></div>` : ''}
      ${b ? `<div style="display:flex;align-items:center;gap:8px 14px;flex-wrap:wrap">${tubs(b, s.n, true)}<p class="ts" data-t="leaves">${rest ? `Leaves ${num(rest)}` : 'None left after this'}</p></div>` : ''}
      ${f ? `<button class="check" role="checkbox" aria-checked="${s.take && Number.isInteger(s.n)}" ${Number.isInteger(s.n) ? '' : 'disabled style="opacity:.5"'} ${a('take')}><i>${s.take && Number.isInteger(s.n) ? ic('check', 'i18') : ''}</i><span class="bl">${Number.isInteger(s.n) ? `Take ${s.n} out of the freezer${s.take ? `, leaves ${rest}` : ''}` : 'Only whole portions come out of the freezer'}</span></button>` : ''}
      ${when(s)}<div><p class="tm">${figText(fig, s.n, n && !n.none ? LEAD[n.state] : 'About ')}</p>${fig ? `<p class="bm q">${Math.round(fig[2] * s.n)} g carbohydrate · ${Math.round(fig[3] * s.n)} g fat · ${Math.round(fig[4] * s.n)} g fibre</p>` : '<p class="bm q">It is logged without figures.</p>'}</div>`,
      btn('f lg', a('dolog'), `Log ${por(s.n)}`, '', `data-t="dolog" ${first && !max ? 'disabled' : ''}`));
  },
  typed: s => sheet('Something else', '', `<label class="tf"><span>What did you eat?</span><input data-i="tname" value="${esc(V.tname || '')}"></label>
      <div style="display:flex;gap:10px;flex-wrap:wrap"><label class="tf" style="flex:1 1 120px"><span>Energy, kcal</span><input data-i="tk" inputmode="numeric" value="${esc(V.tk || '')}"></label><label class="tf" style="flex:1 1 120px"><span>Protein, g</span><input data-i="tp" inputmode="numeric" value="${esc(V.tp || '')}"></label></div><p class="bm q">Leave a figure empty if you don't know it.</p>${when(s)}`, btn('f lg', a('dotyped'), 'Log meal')),
  picker(s) {
    const q = (V.pick || '').toLowerCase(), hit = t => !q || t.toLowerCase().includes(q), frz = s.mode === 'freeze';
    const row = (act, art_, t, sub) => `<button class="row" style="padding-left:12px" ${act}>${art_}<span class="m"><span class="tm" style="display:block">${t}</span>${sub ? `<span class="bm q">${sub}</span>` : ''}</span></button>`;
    const bs = S.batches.filter(b => active(b.rid)[0] === b && hit(rec(b.rid).title)), fs = frz ? [] : S.freezer.filter(f => hit(f.name)), rs = S.recipes.filter(r => hit(r.title) && !active(r.id).length);
    const g = (t, x) => x.length ? `<div><p class="ts" style="padding:0 4px 6px">${t}</p><div class="grp" style="margin-bottom:0">${x.join('')}</div></div>` : '';
    return sheet(frz ? 'Add to freezer' : 'What did you eat?', '', `<label class="field" style="margin:0">${ic('search', 'q')}<input data-i="pick" aria-label="Search recipes, or type a meal" placeholder="Search, or type a meal" value="${esc(V.pick || '')}"></label>
      ${frz && !q ? '' : `<div class="grp" style="margin-bottom:0">${row(frz ? a('same', 'Freezing something typed') : a('typed'), `<span class="q" style="width:40px;display:grid;place-items:center">${ic('edit')}</span>`, q ? `${frz ? 'Add' : 'Log'} “${esc(V.pick)}”` : 'Something else', q ? '' : 'A snack, a takeaway, a meal out')}</div>`}
      ${g('Ready to eat', bs.map(b => row(frz ? a('freeze', b.id) : a('log', 'batch', b.id), art(rec(b.rid), 40), rec(b.rid).title, `${por(left(b))} left`)))}
      ${g('In the freezer', fs.map(f => row(a('log', 'freezer', f.id), art(f.name, 40), f.name, `${por(f.n)} · frozen ${f.on}`)))}
      ${g('Saved recipes', rs.map(r => row(frz ? a('same', 'Freezing from a saved recipe') : finished(r.id) ? a('newbatch', r.id) : a('log', 'recipe', r.id), art(r, 40), r.title, finished(r.id) ? 'No portions left. Start a new batch' : '')))}`);
  },
  cooked(s) {
    const r = rec(s.rid), was = active(s.rid)[0];
    return sheet(s.again ? 'New batch' : 'Cooked', r.title, `${madeRow(s.n, 'made')}${tubs({ made: s.n, eaten: 0, frozen: 0 })}
      ${was ? `<p class="bm q">${por(left(was))} left from ${dateOf(was.day)}. Starting this one stops counting ${left(was) > 1 ? 'them' : 'it'}.</p>` : ''}`, btn('f lg', a('docooked'), s.again ? 'Start batch' : 'Done', '', 'data-t="docooked"') + btn('t lg', a('docooked', 'log'), 'Log meal', 'restaurant'));
  },
  putright(s) {
    const b = S.batches.find(x => x.id === s.id), most = b.made - b.eaten;
    return sheet('Portions left', `${rec(b.rid).title} · ${ledger(b)}`, `<div style="display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:4px 12px"><p class="tm">Left now</p>${stepper(`<b class="num" style="display:inline-block;min-width:1.4em;text-align:center">${num(s.n)}</b>`, a('lf', -1), a('lf', 1), s.n > 0, s.n < most, `${num(s.n)} left`)}</div><p class="bm q">For portions given away or thrown out. Nothing is logged.</p>`, btn('x', a('newbatch', b.rid), 'New batch') + btn('f lg', a('doputright'), 'Save', '', 'data-t="doputright"'));
  },
  freeze(s) {
    const b = S.batches.find(x => x.id === s.id), l = left(b), w = Math.floor(l);
    return sheet('Freeze portions', rec(b.rid).title, `<div style="display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap">${stepper(por(s.n), a('frn', -1), a('frn', 1), s.n > 1, s.n < w)}</div><div style="display:flex;align-items:center;gap:8px 14px;flex-wrap:wrap">${tubs(b, 0, true, s.n)}<p class="ts">${l - s.n ? `Leaves ${num(l - s.n)} to eat` : 'None left to eat'}</p></div><div class="chips"><button class="chip" ${a('same', 'The date picker')}>${ic('calendar_today', 'i18')}Frozen today</button></div>`, btn('f lg', a('dofreeze'), `Freeze ${por(s.n)}`, 'ac_unit', 'data-t="dofreeze"'));
  },
  meal(s) {
    const m = S.log.find(x => x.id === s.id);
    return sheet(m.name, { batch: 'From a cooked batch', freezer: 'From the freezer', typed: 'Typed in', recipe: 'Saved recipe' }[m.from], `<div><p class="ts" style="margin-bottom:6px">Portions</p>${radios('Portions', [.5, 1, 1.5, 2].map(n => [n, num(n)]), s.n, 'setn', OTHER)}</div>${when(s)}
      <div><p class="tm">${figText(m.fig, s.n)}</p>${m.fig && m.fig[2] != null ? `<p class="bm q">${Math.round(m.fig[2] * s.n)} g carbohydrate · ${Math.round(m.fig[3] * s.n)} g fat · ${Math.round(m.fig[4] * s.n)} g fibre</p>` : ''}${m.rid ? '<p class="bm q" style="margin-top:6px">Kept as it was when logged. Correcting the recipe changes later meals only.</p>' : ''}</div>`,
      btn('x del', a('delmeal', m.id), 'Delete from log', 'delete_outline') + btn('f lg', a('savemeal'), 'Save'));
  },
  line(s) {
    const r = rec(s.rid), l = r.nut ? r.nut[s.i] : { food: 'Matched in the food table', st: 'ok' };
    return sheet(r.ing[s.i][0], l.why || (l.g ? `Counted as ${l.g} g` : 'Counted'), `<label class="tf"><span>Weight eaten, g</span><input data-i="lg" inputmode="numeric" value="${l.g ?? ''}"></label><p class="bm q" style="margin-top:-6px">All of it, without bone, skin or peel.</p>
      <div><p class="ts">Food</p><button class="row" style="border-radius:14px;margin-top:6px" ${a('same', 'Find another food')}><span class="bl m">${l.food || 'Not chosen'}</span><span class="ts g">Change</span></button></div>
      <div>${[['Use the figures on its pack', 'pk'], ['Not eaten: leave it out', 'ne'], ['Remember for other recipes', 'rm']].map(([t, k]) => `<button class="check" role="checkbox" aria-checked="${!!s[k]}" ${a('lt', k)}><i>${s[k] ? ic('check', 'i18') : ''}</i><span class="bl">${t}</span></button>`).join('')}</div>`, btn('f lg', a('saveline'), 'Save'));
  },
  finish() {
    const o = open().length;
    return sheet('Finish shopping', `${o} not ticked`, `<p class="bl">Keep ${o > 1 ? 'them' : 'it'} for next time, or take ${o > 1 ? 'them' : 'it'} off?</p>`, btn('f lg', a('dofinish', 'keep'), 'Keep') + btn('t lg', a('dofinish', 'drop'), 'Remove'));
  },
  addrecipe: () => sheet('Add recipe', '', `<div class="grp" style="margin-bottom:0">${[['link', 'Paste a link', 'From any recipe page'], ['edit', 'Type or paste it', ''], ['photo_camera', 'Photograph a cookbook page', '']].map(([i, t, s], k) => `<button class="row" ${k ? a('same', t) : a('review')}><span class="g">${ic(i)}</span><span class="m"><span class="tm" style="display:block">${t}</span>${s ? `<span class="bm q">${s}</span>` : ''}</span></button>`).join('')}</div><p class="bm q">You can also share a recipe page to HyperShop from your browser.</p>`),
  serves(s) { return sheet('Serves', rec(s.rid).title, `<div>${stepper(`<b class="num" style="display:inline-block;min-width:1.4em;text-align:center">${s.n}</b>`, a('made', -1), a('made', 1), s.n > 1, true, 'Serves ' + s.n)}</div><p class="bm q">How many the recipe feeds as written. No amount changes.</p>`, btn('f lg', a('doserves'), 'Set')); },
  item(s) {
    const i = S.items.find(x => x.id === s.id);
    return sheet(label(i), AISLES[i.aisle][0], `<div>${i.parts.map(p => `<div class="kv bl"><span>${p[0] ? rec(p[0])?.title ?? 'Tomato lentil soup' : 'Added by you'}</span><span class="ts">${+p[1].toFixed(2)} ${i.unit}</span></div>`).join('')}</div>`, btn('x del', a('delitem', i.id), 'Remove', 'delete_outline') + btn('t', a('same', 'Edit item'), 'Edit'));
  },
  delrecipe(s) { const r = rec(s.rid); return sheet('Delete recipe?', r.title, `<p class="bl">What is on your list, in the freezer and in the meal log stays.</p>`, btn('x', a('back'), 'Cancel') + btn('f', a('dodelrecipe', s.rid), 'Delete', '', 'style="background:var(--error);color:var(--bg)"')); },
};

/* ---------- menus: text rows, never bare icons ---------- */
function menu(m) {
  const row = (act, t, i, cls = '') => `<button role="menuitem" class="${cls}" ${act}>${ic(i, 'i22')}<span>${t}</span></button>`, set = `<hr>${row(a('go', 'settings'), 'Settings', 'settings')}`;
  if (m === 'shop') return row(a('same', 'Share list'), 'Share list', 'share') + row(a('same', 'Group by recipe'), 'Group by recipe', 'layers') + row(a('same', 'Change store'), 'Change store', 'store') + row(a('same', 'Walking order'), 'Walking order', 'route') + row(a('same', 'Arrange items'), 'Arrange items', 'swap_vert') + row(a('clearall'), 'Clear list', 'delete_outline', 'err') + set;
  if (m === 'meals') return row(a('go', 'log'), 'Meal log', 'restaurant') + row(a('go', 'freezer'), 'Freezer', 'ac_unit') + row(a('same', 'Health Connect'), 'Health Connect', 'favorite_border') + set;
  if (m === 'recipes') return row(a('pickforme'), 'Pick a recipe for me', 'casino') + row(a('same', 'New collection'), 'New collection', 'bookmark_border') + set;
  const r = rec(m.split(':')[1]);
  return [!r.onList && row(a('add', r.id), 'Add to list', 'shopping_cart'), r.onList && row(a('offlist', r.id), 'Remove from list', 'remove_shopping_cart'), row(a('ready', r.id), r.ready ? 'Not ready to cook' : 'Mark ready to cook', 'soup_kitchen'), active(r.id).length && row(a('putright', active(r.id)[0].id), 'Change portions left', 'edit_note'), !active(r.id).length && row(finished(r.id) ? a('newbatch', r.id) : a('log', 'recipe', r.id), 'Log meal', 'restaurant'), !active(r.id).length && row(a('same', 'Put in the freezer'), 'Put in the freezer', 'ac_unit'), '<hr>',
    r.site && row(a('same', 'Open original page'), 'Open original page', 'open_in_new'), row(a('same', 'Edit recipe'), 'Edit recipe', 'edit'), row(a('same', 'Rename'), 'Rename', 'title'), row(a('delrecipe', r.id), 'Delete recipe', 'delete_outline', 'err')].filter(Boolean).join('');
}

/* ---------- what taps do ---------- */
const top = () => N.st[N.tab].at(-1), sh = () => N.sheets.at(-1);
const push = (p, x = {}) => { N.st[N.tab].push({ p, ...x }); N.sheets = []; };
const show = s => N.sheets.push(s);
const say = (text, undo) => { N.snack = { text, undo }; };
const keep = () => JSON.stringify(S);
const last = a => a.length > 1 ? a.slice(0, -1).join(', ') + ' and ' + a.at(-1) : a[0];
function back() {
  if (N.menu) N.menu = null; else if (N.sheets.length) N.sheets.pop(); else if (N.st[N.tab].length) N.st[N.tab].pop();
  else if (N.tab !== N.root) N.tab = N.root; else say('Back from here leaves the app');
}
const ACT = {
  back, tab(t) { if (t === N.tab) N.st[t] = []; else N.tab = t; N.sheets = []; V.addFocus = false; },
  go: p => push(p), menu: m => { N.menu = N.menu === m ? null : m; }, recipe: id => push('recipe', { id }), nutrition: id => push('nutrition', { id }),
  same: t => say(`${t}: as in the app today, not built here`),
  tick(id) { const i = S.items.find(x => x.id == id); i.done = !i.done; },
  bought() { V.bought = !V.bought; }, item: id => show({ k: 'item', id: +id }),
  usual(u) { addItem(u); }, toggle(k) { V[k] = !V[k]; },
  delitem(id) { const u = keep(), i = S.items.find(x => x.id == id); S.items = S.items.filter(x => x !== i); N.sheets = []; say(`${label(i)} removed`, u); },
  clearall() { const u = keep(); S.items = []; S.recipes.forEach(r => r.onList = null); say('List cleared', u); },
  finish() { open().length ? show({ k: 'finish' }) : ACT.dofinish('keep'); },
  dofinish(how) {
    const u = keep(), n = bought().length; if (how === 'drop') S.items = S.items.filter(i => i.done);
    const rd = S.recipes.filter(r => r.onList && !toBuyFor(r.id)); rd.forEach(r => { r.ready = true; r.cookFor = r.serves ? r.onList : null; r.onList = null; });
    S.items = S.items.filter(i => !i.done); N.sheets = []; V.bought = false;
    say(`${n} bought${rd.length ? `. ${last(rd.map(r => r.title))} ready to cook` : ''}`, u);
  },
  add(id, n) { const r = rec(id), u = keep(); putOnList(r, n ? +n : r.serves); say(`${r.title} added to your list`, u); },
  offlist(id) { const u = keep(), r = rec(id); takeOffList(r); say(`${r.title} taken off your list`, u); },
  resize(id, d) { const r = rec(id), n = r.onList + +d; if (n < 1) return; S.items.forEach(i => { if (!i.done) i.parts.forEach(p => { if (p[0] === id) p[1] = p[1] / r.onList * n; }); }); r.onList = n; },
  srv(id, d) { V.srv ??= {}; V.srv[id] = Math.max(1, (V.srv[id] ?? rec(id).serves) + +d); },
  setserves: id => show({ k: 'serves', rid: id, n: 4 }), doserves() { const s = sh(), r = rec(s.rid); r.serves = s.n; if (r.onList) r.onList = s.n; N.sheets.pop(); },
  ready(id) { const r = rec(id), u = keep(); r.ready = !r.ready; say(r.ready ? `${r.title} is ready to cook` : `${r.title} is no longer ready to cook`, u); },
  star(id, n) { const r = rec(id); r.stars = r.stars == n ? 0 : +n; },
  cook(id) { V.cookN = null; push('cook', { id }); }, cookn(d) { const r = rec(top().id); V.cookN = Math.max(1, (V.cookN ?? r.cookFor ?? r.serves) + +d); },
  cooked: (id, n) => show({ k: 'cooked', rid: id, n: +n || rec(id).cookFor || rec(id).serves || 4 }),
  newbatch: id => { N.sheets = []; show({ k: 'cooked', rid: id, n: rec(id).serves || 4, again: true }); },
  mk(d) { const s = sh(); s.made = Math.max(1, Math.min(99, (s.made ?? 0) + +d)); s.n = Math.min(s.n, s.made); },
  putright(id) { const b = S.batches.find(x => x.id == id); show({ k: 'putright', id: +id, n: left(b) }); },
  lf(d) { const s = sh(), b = S.batches.find(x => x.id === s.id); s.n = Math.max(0, Math.min(b.made - b.eaten, s.n + +d)); },
  doputright() { const s = sh(), u = keep(), b = S.batches.find(x => x.id === s.id), d = left(b) - s.n; b.gone = (b.gone || 0) + d; if (b.gone < 0) { b.frozen += b.gone; b.gone = 0; } b.endDay = left(b) ? null : S.day; N.sheets = []; say(left(b) ? `${por(left(b))} left` : 'No portions left', u); },
  made(d) { sh().n = Math.max(1, Math.min(99, sh().n + +d)); },
  docooked(then) {
    const s = sh(), u = keep(), r = rec(s.rid), b = { id: ++S.uid, rid: s.rid, made: s.n, eaten: 0, frozen: 0, day: S.day };
    S.batches.push(b); r.ready = false; r.cookFor = null; N.sheets = [];
    if (top()?.p === 'cook') N.st[N.tab].pop();
    N.tab = 'meals'; N.st.meals = []; scrolls.meals = 0;
    say(`${r.title}: ${por(s.n)} to eat`, u); if (then === 'log') { N.snack = null; ACT.log('batch', b.id); }
  },
  log(src, id) { const o = src === 'batch' ? S.batches.find(b => b.id == id) : src === 'freezer' ? S.freezer.find(f => f.id == id) : rec(id);
    show({ k: 'log', src, id: src === 'recipe' ? id : +id, rid: o.rid ?? (src === 'recipe' ? id : null), name: src === 'freezer' ? o.name : rec(o.rid ?? id).title, n: src === 'batch' && left(o) < 1 ? left(o) : 1, made: src === 'recipe' ? o.cookFor || o.serves : null, day: S.day, time: S.time, take: src === 'freezer' }); },
  setn(n) { sh().n = +n; }, take() { sh().take = !sh().take; }, pickday() { sh().pick = true; }, setday(d) { sh().day = +d; sh().pick = false; },
  dolog() {
    const s = sh(), u = keep(), n = s.rid && s.src !== 'freezer' ? nutrition(rec(s.rid)) : null; let fig, txt = `${s.name} logged`;
    if (s.src === 'recipe') { if (!s.made) return; const b = { id: ++S.uid, rid: s.rid, made: s.made, eaten: 0, frozen: 0, day: S.day }; S.batches.push(b); s.src = 'batch'; s.id = b.id; }
    if (s.src === 'batch') { const b = S.batches.find(x => x.id === s.id); if (s.n > left(b)) return; b.eaten += s.n; if (!left(b)) b.endDay = S.day; txt += `. ${left(b) ? `${por(left(b))} left` : 'No portions left'}`; }
    if (s.src === 'freezer') { const f = S.freezer.find(x => x.id === s.id); fig = f.fig; if (s.take && Number.isInteger(s.n)) { f.n -= s.n; txt += `. ${f.n ? `${f.n} left in the freezer` : 'None left in the freezer'}`; S.freezer = S.freezer.filter(x => x.n > 0); } } else fig = n.none ? null : n.fig;
    S.log.push({ id: ++S.uid, day: s.day, time: s.time, name: s.name, rid: s.rid, n: s.n, fig, partial: n && !n.none && n.state !== 'done', from: s.src, batch: s.src === 'batch' ? s.id : null });
    N.sheets = []; say(txt, u);
  },
  picker(mode) { V.pick = ''; show({ k: 'picker', mode }); },
  typed() { V.tname = V.pick || ''; V.tk = V.tp = ''; N.sheets = []; show({ k: 'typed', day: S.day, time: S.time }); },
  dotyped() { const s = sh(); if (!(V.tname || '').trim()) return say('Type what you ate'); const u = keep(), f = x => x && !isNaN(x) ? +x : null; S.log.push({ id: ++S.uid, day: s.day, time: s.time, name: V.tname.trim(), n: 1, fig: [f(V.tk), f(V.tp), null, null, null], from: 'typed' }); N.sheets = []; say(`${V.tname.trim()} logged`, u); },
  freeze(id) { N.sheets = []; const b = S.batches.find(x => x.id == id); if (left(b) < 1) return say('Only whole portions can be frozen'); show({ k: 'freeze', id: +id, n: Math.min(2, Math.floor(left(b))) }); },
  frn(d) { sh().n += +d; },
  dofreeze() { const s = sh(), u = keep(), b = S.batches.find(x => x.id === s.id), r = rec(b.rid), n = nutrition(r); b.frozen += s.n; if (!left(b)) b.endDay = S.day; S.freezer.push({ id: ++S.uid, name: r.title, rid: r.id, n: s.n, on: dateOf(S.day).slice(4), ago: 'today', fig: n.none ? null : n.fig }); N.sheets = []; say(`${por(s.n)} in the freezer${left(b) ? `. ${num(left(b))} left to eat` : ''}`, u); },
  fz(id, d) { const u = keep(), f = S.freezer.find(x => x.id == id); f.n += +d; if (!f.n) { S.freezer = S.freezer.filter(x => x !== f); say(`${f.name} taken out`, u); } },
  logday(d) { V.logDay = (V.logDay ?? S.day) + +d; scrolls.log = 0; },
  meal(id) { const m = S.log.find(x => x.id == id); show({ k: 'meal', id: m.id, n: m.n, day: m.day, time: m.time }); },
  savemeal() { const s = sh(), m = S.log.find(x => x.id === s.id), b = S.batches.find(x => x.id === m.batch), u = keep(); if (b) { if (s.n - m.n > left(b)) return say(`Only ${por(left(b))} left of that batch`); b.eaten += s.n - m.n; b.endDay = left(b) ? null : S.day; } m.n = s.n; m.day = s.day; N.sheets = []; say('Changes saved', u); },
  delmeal(id) { const u = keep(), m = S.log.find(x => x.id == id), b = S.batches.find(x => x.id === m.batch); if (b) { b.eaten -= m.n; b.endDay = null; } S.log = S.log.filter(x => x !== m); N.sheets = []; say(`${m.name} deleted from the log`, u); },
  which(id, i, o) { const l = rec(id).nut[i]; l.st = 'ok'; l.food = o === 'Chickpeas' ? 'Chickpeas, canned, drained' : 'Beans, butter, canned, drained'; l.src = 'drained'; },
  agree(id) { rec(id).agreed = !rec(id).agreed; }, line: (id, i) => show({ k: 'line', rid: id, i: +i }), lt(k) { sh()[k] = !sh()[k]; },
  saveline() { const s = sh(), l = rec(s.rid).nut?.[s.i]; N.sheets = []; if (l && s.ne) { l.st = 'out'; l.why = 'Not eaten'; } else if (l && V.lg) setWeight(l, +V.lg); V.lg = ''; },
  addrecipe: () => show({ k: 'addrecipe' }), review() { V.off = { 4: 1 }; V.revN = 4; push('review'); }, revn(d) { V.revN += +d; }, off(i) { V.off ??= { 4: 1 }; V.off[i] = !V.off[i]; },
  import() { const u = keep(), k = V.revN / 4; S.recipes.unshift({ id: 'soup2', title: 'Tomato lentil soup', serves: 4, site: 'example.com', stars: 0, onList: V.revN, fig: [240, 12, 38, 3, 8], ing: REVIEW.map(x => [`${x[1]} ${x[2]} ${x[3]}`.replace('  ', ' '), x[0], x[1], x[2], x[3]]), meth: ['Soften the onions and carrots.', 'Add the lentils and tomatoes. Simmer for 25 minutes, then blend.'] });
    REVIEW.forEach((x, i) => { if (!V.off[i]) { const f = S.items.find(j => j.name === x[3] && j.unit === x[2] && !j.done); f ? f.parts.push(['soup2', x[1] * k]) : S.items.push({ id: ++S.uid, aisle: x[0], name: x[3], unit: x[2], parts: [['soup2', x[1] * k]] }); } });
    N.st.recipes = []; N.st[N.tab] = []; N.tab = 'shop'; say('Tomato lentil soup added to your list', u); },
  pickforme() { const c = S.recipes.filter(r => !r.onList && !r.ready && !active(r.id).length); push('recipe', { id: c[S.uid++ % c.length].id }); },
  delrecipe: id => show({ k: 'delrecipe', rid: id }), dodelrecipe(id) { const u = keep(), t = rec(id).title; S.recipes = S.recipes.filter(r => r.id !== id); S.batches = S.batches.filter(b => b.rid !== id); S.items.forEach(i => i.parts.forEach(p => { if (p[0] === id) p[0] = null; })); N.sheets = []; N.st = { shop: [], meals: [], recipes: [] }; say(`${t} deleted`, u); },
  undo() { S = JSON.parse(N.snack.undo); N.snack = null; },
  nextday() { S.day = Math.min(S.day + 1, DAYS.length - 1); S.time = '12:45'; V.logDay = null; },
  reset() { S = demo(); N = freshNav(); V = {}; for (const k in scrolls) delete scrolls[k]; },
};
function addItem(t) { t = t.trim(); if (!t) return; const name = t.toLowerCase(), f = S.items.find(i => i.name === name && !i.done); if (f) f.parts.push([null, 1]); else S.items.push({ id: ++S.uid, aisle: KNOWN[name] || 'OTHER', name, unit: '', parts: [[null, 1]] }); V.add = ''; }
function setWeight(l, g) { const k = g / (l.g || l.guess || g); if (l.st === 'check' && l.guess) l.per = l.per.map(v => Math.round(v * g / l.guess)); else l.per = l.per.map(v => Math.round(v * k)); l.g = g; l.st = 'ok'; l.why = null; l.src = 'your weight'; }
const FORMS = { add() { addItem(V.add || ''); V.addFocus = true; }, weight(id, i) { const g = +V.grams; if (!(g > 0 && g < 10000)) return say('Type a weight in grams'); setWeight(rec(id).nut[i], g); V.grams = ''; } };

/* ---------- drawing ---------- */
const TABS = [['shop', 'Shop', 'shopping_cart'], ['meals', 'Meals', 'restaurant'], ['recipes', 'Recipes', 'menu_book']];
function draw() {
  const app = $('#app'), el = document.activeElement, foc = app.contains(el) ? (el.dataset.i ? `[data-i="${el.dataset.i}"]` : el.dataset.a ? `[data-a="${CSS.escape(el.dataset.a)}"]` : null) : null, caret = el?.selectionStart;
  app.querySelectorAll('[data-s]').forEach(s => scrolls[s.dataset.s] = s.scrollTop); const was = $('.sheet .in', app)?.scrollTop, hadSheet = app.dataset.sheet;
  const t = top(), pg = (PAGES[t?.p || N.tab])(t || {}), s = sh(), key = s ? s.k + (s.id ?? s.rid ?? '') : '';
  const bottom = pg.tabs || pg.bar;
  app.innerHTML = `<div class="status" aria-hidden="true"><span>${S.time}</span><span>${ic('signal_cellular_alt', 'i18')}${ic('battery_full', 'i18')}</span></div>
    <div class="mid" ${s || N.menu ? 'inert' : ''}>${pg.html}${pg.fab && !N.snack ? pg.fab : ''}${N.snack && !s ? `<div class="snack" role="status"><p>${esc(N.snack.text)}</p>${N.snack.undo ? `<button ${a('undo')}>Undo</button>` : ''}</div>` : ''}</div>
    ${pg.bar ? `<div class="bar" ${s || N.menu ? 'inert' : ''}>${pg.bar}</div>` : ''}
    ${pg.tabs ? `<nav class="tabs" role="tablist" ${s || N.menu ? 'inert' : ''}>${TABS.map(([k, l, i]) => `<button role="tab" aria-selected="${k === N.tab}" ${a('tab', k)}><b>${ic(i)}</b>${l}</button>`).join('')}</nav>` : ''}
    <div class="gesture" aria-hidden="true" style="--gest:${s ? 'var(--s1)' : bottom ? 'var(--s2)' : 'transparent'};position:relative;z-index:12"><i></i></div>
    ${N.menu ? `<div class="scrim" style="background:transparent;animation:none" ${a('back')}></div><div class="menu" role="menu">${menu(N.menu)}</div>` : ''}
    ${s ? `<div class="scrim" ${a('back')} ${hadSheet ? 'style="animation:none"' : ''}></div><div class="sheet" role="dialog" aria-modal="true" aria-label="${s.k}" style="padding-bottom:20px;${hadSheet === key ? 'animation:none' : ''}">${SHEETS[s.k](s)}${N.snack ? `<p class="ts w" role="status" style="padding:0 20px 8px">${esc(N.snack.text)}</p>` : ''}</div>` : ''}`;
  app.dataset.sheet = key;
  app.querySelectorAll('[data-s]').forEach(x => x.scrollTop = scrolls[x.dataset.s] || 0); if (hadSheet === key && was) $('.sheet .in', app).scrollTop = was;
  const f = foc && $(foc, app); if (f && !f.closest('[inert]')) { f.focus({ preventScroll: true }); if (caret != null && f.setSelectionRange && f.type !== 'search') try { f.setSelectionRange(caret, caret); } catch { } }
}
function run(act) { const [k, ...x] = act.split('|'); const had = N.snack; if (k !== 'undo') N.snack = null; if (N.menu && k !== 'menu' && k !== 'back') N.menu = null; if (k === 'undo') N.snack = had; ACT[k](...x); clearTimeout(run.t); if (N.snack) run.t = setTimeout(() => { N.snack = null; draw(); }, 7000); draw(); }
document.addEventListener('click', e => { const b = e.target.closest('[data-a]'); if (b && !b.disabled) { e.preventDefault(); run(b.dataset.a); } });
document.addEventListener('input', e => { const k = e.target.dataset?.i; if (!k) return; const was = V[k]; V[k] = e.target.value; if (k === 'find' || k === 'pick' || k === 'add' && !was !== !V.add) draw(); });
document.addEventListener('focusin', e => { if (e.target.dataset?.i === 'add' && !V.addFocus) { V.addFocus = true; draw(); } });
document.addEventListener('submit', e => { e.preventDefault(); const [k, ...x] = e.target.dataset.f.split('|'); N.snack = null; FORMS[k](...x); draw(); });
document.addEventListener('keydown', e => { if (e.key === 'Escape') run('back'); });

/* ---------- scenes: one state per picture, by address, e.g. #scene=meals&w=320&text=200&theme=dark&bare=1 ---------- */
const cookedBatch = (made, eaten, frozen) => { Object.assign(S.batches[0], { made, eaten, frozen }); if (made === eaten + frozen) S.batches[0].endDay = S.day; };
const SCENES = {
  shop() { }, 'shop-done'() { S.items.forEach(i => i.done = true); ACT.dofinish('keep'); }, 'shop-finish'() { N.sheets = [{ k: 'finish' }]; },
  meals() { N.tab = 'meals'; }, 'meals-mixed'() { N.tab = 'meals'; cookedBatch(4, 1, 1); S.freezer.push({ id: 13, name: 'Weeknight chilli', rid: 'chilli', n: 1, on: '12 Jan', ago: 'today', fig: rec('chilli').fig }); }, 'meals-finished'() { N.tab = 'meals'; cookedBatch(4, 4, 0); }, 'meals-empty'() { N.tab = 'meals'; S.batches = []; S.freezer = []; S.log = []; S.items = []; S.recipes.forEach(r => { r.ready = false; r.onList = null; }); },
  recipes() { N.tab = 'recipes'; }, 'recipe-plan'() { N.tab = 'recipes'; V.srv = { curry: 6 }; push('recipe', { id: 'curry' }); }, 'recipe-list'() { N.tab = 'recipes'; push('recipe', { id: 'traybake' }); }, 'recipe-ready'() { N.tab = 'meals'; push('recipe', { id: 'pie' }); }, 'recipe-cooked'() { N.tab = 'meals'; push('recipe', { id: 'chilli' }); }, 'recipe-finished'() { N.tab = 'recipes'; cookedBatch(4, 3, 1); push('recipe', { id: 'chilli' }); },
  cook() { N.tab = 'meals'; push('cook', { id: 'pie' }); }, cooked() { SCENES.cook(); ACT.cooked('pie', 4); }, newbatch() { SCENES['meals-finished'](); ACT.newbatch('chilli'); },
  'log-sheet'() { N.tab = 'meals'; ACT.log('batch', 1); }, 'log-first'() { N.tab = 'recipes'; push('recipe', { id: 'curry' }); ACT.log('recipe', 'curry'); }, putright() { SCENES['recipe-cooked'](); ACT.putright(1); }, 'freeze-sheet'() { N.tab = 'meals'; ACT.freeze(1); }, picker() { N.tab = 'meals'; ACT.picker(); }, typed() { N.tab = 'meals'; ACT.picker(); ACT.typed(); Object.assign(V, { tname: 'Cheese toastie', tk: '380' }); },
  freezer() { N.tab = 'meals'; push('freezer'); }, 'log-freezer'() { SCENES.freezer(); ACT.log('freezer', 12); },
  log() { N.tab = 'meals'; push('log'); }, 'log-yesterday'() { SCENES.log(); V.logDay = -1; }, meal() { SCENES['log-yesterday'](); ACT.meal(22); },
  nutrition() { N.tab = 'recipes'; push('recipe', { id: 'traybake' }); push('nutrition', { id: 'traybake' }); }, 'nutrition-done'() { SCENES.nutrition(); ACT.which('traybake', 2, 'Chickpeas'); setWeight(rec('traybake').nut[0], 640); rec('traybake').agreed = true; }, line() { SCENES.nutrition(); ACT.line('traybake', 1); },
  settings() { N.tab = 'shop'; push('settings'); }, menu() { N.menu = 'shop'; }, 'menu-recipe'() { SCENES['recipe-list'](); N.menu = 'recipe:traybake'; }, addrecipe() { N.tab = 'recipes'; ACT.addrecipe(); }, review() { N.tab = 'recipes'; ACT.review(); },
};
// One dish all the way round, for the two flow sheets.
const flow = n => {
  const p = rec('pie'); Object.assign(S, { batches: [], items: [S.items.find(i => i.name === 'bread')] }); rec('traybake').onList = null; p.ready = false; N.tab = 'recipes';
  if (n === 1) return push('recipe', { id: 'pie' });
  putOnList(p, 4); N.tab = 'shop'; if (n === 2) return ['white fish', 'potatoes'].forEach(x => S.items.find(i => i.name === x).done = true);
  S.items.forEach(i => i.done = true); ACT.dofinish('keep'); N.tab = 'meals'; if (n === 3) return;
  push('cook', { id: 'pie' }); ACT.cooked('pie', 4); if (n === 4) return;
  ACT.docooked(); const b = S.batches[0]; if (n === 5) return;
  if (n === 6) return ACT.log('batch', b.id);
  S.log = S.log.filter(m => m.day < 0); S.day = 2; S.time = '12:45'; b.eaten = n === 7 ? 3 : 4; b.endDay = 2;
  [[0, 1], [1, 2], ...(n === 8 ? [[2, 1]] : [])].forEach(([day, k]) => S.log.push({ id: ++S.uid, day, time: '12:45', name: 'Fish pie', rid: 'pie', n: k, fig: p.fig, from: 'batch', batch: b.id }));
};
for (let i = 1; i <= 8; i++) SCENES['flow-' + i] = () => flow(i);
const STEPS = [['shop', 'Shop', 'Tick, add, finish'], ['recipe-plan', 'Pick a recipe', 'Set servings, add to list'], ['shop-done', 'After the shop', 'What is ready to cook'], ['cook', 'Cook', 'Mark as cooked, say how many'], ['meals', 'Portions left', 'Log one of three'], ['meals-finished', 'None left', 'Start a new batch'], ['freezer', 'Freezer', 'Log a frozen portion'], ['log', 'Meal log', 'A day, edit, delete'], ['nutrition', 'Nutrition', 'Two ingredients to check'], ['settings', 'Settings', 'Watch, Health Connect, backup']];
const jump = k => { ACT.reset(); SCENES[k](); if (k !== 'shop-done') N.snack = null; document.body.classList.remove('opts'); draw(); };
function setting(k, v) { const d = document.documentElement; if (k === 'theme') d.dataset.theme = v; if (k === 'text') d.dataset.text = v; if (k === 'w') { $('.phone').style.setProperty('--w', v + 'px'); $('.phone').style.setProperty('--h', ({ 320: 640, 360: 780, 390: 844 }[v] || 844) + 'px'); } document.querySelectorAll(`[data-set="${k}"]`).forEach(b => b.setAttribute('aria-pressed', b.value === String(v))); }
function start() {
  const css = Object.entries(AISLES).map(([k, [, h, s]]) => [`--a${k}:hsl(${h} ${s * 100}% 30%);--b${k}:hsl(${h} ${s * 100}% 93%)`, `--a${k}:hsl(${h} ${s * 100}% 80%);--b${k}:hsl(${h} ${s * 45}% 24%)`]);
  document.head.insertAdjacentHTML('beforeend', `<style>:root{${css.map(c => c[0]).join(';')}}[data-theme=dark]{${css.map(c => c[1]).join(';')}}</style>`);
  const q = new URLSearchParams(location.hash.slice(1)), seg = (k, xs) => `<div class="seg" role="group">${xs.map(([v, t]) => `<button data-set="${k}" value="${v}">${t}</button>`).join('')}</div>`;
  $('.side').innerHTML = `<h1>HyperShop prototype</h1><p>A design to try, not the app. Made-up data. Nothing is saved.</p><div class="seg"><button class="demo-b" data-d="back">System back</button><button class="demo-b" data-d="nextday">Next day</button><button class="demo-b" data-d="reset">Start again</button></div>
    <h2>Go to</h2><ol>${STEPS.map(([k, t, s]) => `<li><button data-j="${k}"><span>${t}<small>${s}</small></span></button></li>`).join('')}</ol><h2>Width</h2>${seg('w', [[320, '320'], [360, '360'], [390, '390']])}<h2>Text size</h2>${seg('text', [[100, '100%'], [130, '130%'], [200, '200%']])}<h2>Theme</h2>${seg('theme', [['light', 'Light'], ['dark', 'Dark']])}`;
  document.addEventListener('click', e => { const b = e.target.closest('[data-set],[data-d],[data-j],[data-o]'); if (!b) return; if (b.dataset.set) setting(b.dataset.set, b.value); if (b.dataset.d) { run(b.dataset.d); document.body.classList.remove('opts'); } if (b.dataset.j) jump(b.dataset.j); if (b.dataset.o) document.body.classList.toggle('opts'); });
  setting('theme', q.get('theme') || 'light'); setting('text', q.get('text') || '100'); setting('w', q.get('w') || '390');
  if (q.get('h')) $('.phone').style.setProperty('--h', q.get('h') + 'px'); if (q.get('bare')) document.body.classList.add('bare');
  jump(SCENES[q.get('scene')] ? q.get('scene') : 'shop');
}
window.addEventListener('hashchange', () => location.reload());
start();
