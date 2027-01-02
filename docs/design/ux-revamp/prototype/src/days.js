// Addendum 1: eating days, and a recipe's nutrition from its own page. Laid over app.js; the first prototype
// (../index.html) is built without this file and stays as it was. Ideas to look at: none of this is in the app.

// What the app's own calculator makes of this recipe unaided, run on #121 at e7cccb0: 124 kcal and 2 g of protein a
// portion, four lines to check. What a check adds once answered is made up.
const BEAN = [
  { st: 'ok', food: 'Oil, sunflower', g: 28, per: [62, 0, 0, 6.9, 0], src: 'typical weight' }, { st: 'ok', food: 'Onions, raw', g: 286, per: [25, .7, 5.45, .07, 1.6], src: 'typical weight' },
  { st: 'check', why: 'Needs a weight', food: 'Chicken, dark meat, raw', g: null, ask: 'weight', guess: 400, per: [109, 21, 0, 3, 0] }, { st: 'ok', food: 'Garlic, raw', g: 9, per: [2.25, .2, .3, 0, 0], src: 'typical weight' },
  { st: 'ok', food: 'Oregano, dried (USDA)', g: 3, per: [2, .05, .2, 0, .2], src: 'typical weight' }, { st: 'ok', food: 'Cumin seed (USDA)', g: 2, per: [2, .1, .2, .1, .2], src: 'typical weight' },
  { st: 'check', why: 'Which one?', food: null, g: null, ask: 'which', opts: ['Chipotle in adobo', 'Chipotle paste'], per: [2, 0, 0, 0, 0] }, { st: 'ok', food: 'Passata (USDA)', g: 350, per: [30.5, 1.4, 5.3, .2, 1.7] },
  { st: 'check', why: 'Which one?', food: null, g: null, ask: 'which', opts: ['Stock shot', 'Stock cube'], per: [2, 0, 0, 0, 0] }, { st: 'check', why: 'Needs its drained weight', food: 'Black beans, canned (USDA)', g: null, ask: 'weight', guess: 240, per: [55, 4, 8, 0, 4] },
  { st: 'ok', food: 'Lime juice, fresh', g: 22, per: [.5, 0, .1, 0, 0], src: 'typical weight' }, { st: 'out', why: 'Optional' },
];
const BEAN_EDIT = { st: 'check', why: 'Needs its drained weight', food: 'Black beans, canned (USDA)', g: null, ask: 'weight', guess: 480, per: [110, 8, 16, 0, 8] };

/* ---------- demo data: one real recipe, as its page gives it, and a longer calendar ---------- */
DAYS.push('Sun 17 Jan', 'Mon 18 Jan', 'Tue 19 Jan', 'Wed 20 Jan', 'Thu 21 Jan', 'Fri 22 Jan', 'Sat 23 Jan', 'Sun 24 Jan', 'Mon 25 Jan', 'Tue 26 Jan', 'Wed 27 Jan');
const LAST_START = DAYS.length - 7;
const firstDemo = demo;
demo = () => {
  const s = firstDemo(); s.plan = []; // one row for each recipe and day: { rid, day, n }. A plan, never a meal
  s.recipes.unshift({ id: 'bean', title: 'Pulled chicken & black bean chilli', serves: 4, site: 'bbcgoodfood.com', stars: 0, src: 'pub', pub: [256, 19, 18, 10, 7], from: 'Good Food', fig: null,
    ing: [['2 tbsp sunflower oil', 'OTHER', 2, 'tbsp', 'sunflower oil'], ['2 onions sliced', 'PRODUCE', 2, '', 'onions'], ['4 boneless, skinless chicken thighs', 'MEAT_FISH', 4, '', 'chicken thighs'], ['3 garlic cloves finely chopped', 'PRODUCE', 3, 'clove', 'garlic'], ['1 tbsp oregano', 'SPICES', 0], ['1 tsp cumin seeds', 'SPICES', 0], ['3 tbsp chipotle in adobo or 1 tsp chipotle paste', 'SPICES', 1, 'tsp', 'chipotle paste'], ['350g passata', 'TINS_JARS', 350, 'g', 'passata'], ['½ chicken stock shot or cube', 'SPICES', 1, '', 'chicken stock cube'], ['400g can black beans drained but not rinsed', 'TINS_JARS', 1, 'tin', 'black beans'], ['½ lime juiced', 'PRODUCE', 1, '', 'lime'], ['cooked rice or tortillas, coriander, feta, lime wedges and chopped red onion, to serve (optional)', 'OTHER', 0]],
    meth: ['Soften the onions in the oil. Add the chicken, garlic and spices.', 'Stir in the chipotle, passata and stock. Simmer until the chicken is tender.', 'Shred the chicken. Stir in the beans and lime juice.'],
    nut: BEAN.map(l => ({ ...l })) });
  return s;
};

/* ---------- eating days ---------- */
const wd = d => dateOf(d).slice(0, 3);
const planOf = (rid, from = S.day) => S.plan.filter(p => p.rid === rid && p.day >= from).sort((x, y) => x.day - y.day);
const total = m => Object.values(m).reduce((t, n) => t + n, 0);
// How many portions there are to give a day: what is left of the batch, or what it is being shopped or cooked for.
const portionsOf = r => active(r.id)[0] ? left(active(r.id)[0]) : r.onList || (r.ready && r.cookFor) || V.srv?.[r.id] || r.serves;
// Which days the batch reaches, earliest first. Worked out each time: freezing or eating some never rewrites a plan.
function reach(rid) { const b = lastBatch(rid), r = rec(rid); if (!b || r.onList || r.ready) return () => true; let pool = left(b); const ok = new Set(); for (const p of planOf(rid, S.day - 1)) if (p.n <= pool) { pool -= p.n; ok.add(p); } return p => ok.has(p); }
function dayList(rid) {
  const ps = planOf(rid), ok = reach(rid), f = p => (p.day === S.day ? 'Today' : wd(p.day)) + (p.n !== 1 ? ` ×${num(p.n)}` : ''), no = ps.filter(p => !ok(p));
  return [ps.filter(ok).map(f).join(', '), no.length ? `none left for ${last(no.map(f))}` : ''].filter(Boolean).join(' · ');
}
const planFig = (p, r = rec(p.rid)) => { const n = nutrition(r); return n.none ? 'Nutrition not known' : figText(n.fig, p.n, LEAD[n.state]); };

const firstRecipe = PAGES.recipe;
PAGES.recipe = t => {
  const pg = firstRecipe(t), r = rec(t.id), ds = dayList(r.id);
  if (r.src === 'pub') pg.html = pg.html.replace('Nutrition per portion', `From ${r.from} · per portion`);
  if (r.src === 'own') pg.html = pg.html.replace('Nutrition per portion', 'Your figures · per portion');
  if (!r.serves || finished(r.id) && !r.onList && !r.ready) return pg;
  const row = `<button class="row" ${a('days', r.id)}><span class="q">${ic('calendar_today', 'i22')}</span><span class="m"><span class="tm" style="display:block">Eating days</span>${ds ? `<span class="bm q" data-t="days">${ds}</span>` : ''}</span>${ic('chevron_right', 'q')}</button>`;
  pg.html = pg.html.replace(/<\/div>(\s*<div class="sec"><h2>Ingredients)/, (_, s) => row + '</div>' + s);
  return pg;
};
SHEETS.days = s => {
  const r = rec(s.rid), cap = portionsOf(r), free = cap - total(s.m), put = !r.onList && !r.ready && !active(r.id).length;
  const rows = Array.from({ length: 7 }, (_, i) => S.day + i).map(d => { const n = s.m[d] || 0, l = d === S.day ? `Today · ${dateOf(d).slice(0, 6)}` : dateOf(d);
    return `<div class="day ${n ? 'on' : ''}" role="group" aria-label="${l}"><span class="m">${l}</span>${n ? `${ib('remove', `Fewer on ${wd(d)}`, a('dn', d, -1))}<b class="num">${num(n)}</b>` : ''}${ib('add', `More on ${wd(d)}`, a('dn', d, 1), free >= 1 || free === .5 ? '' : 'disabled')}</div>`; }).join('');
  return sheet('Eating days', r.title, `<div class="kv2">${cap <= 12 ? `<div class="tubs" aria-hidden="true">${tub('left', 1, true).repeat(Math.floor(total(s.m)))}${tub('gone', 1, true).repeat(Math.ceil(free))}</div>` : ''}<p class="ts" data-t="free">${free ? `${por(free)} with no day` : `All ${num(cap)} have a day`}</p></div><div class="days">${rows}</div>`,
    `${total(s.m) ? btn('x', a('cleardays'), 'Clear') : ''}${btn('f lg', a('dodays'), put ? 'Add to list' : 'Save', put ? 'shopping_cart' : '', 'data-t="dodays"')}`);
};
Object.assign(ACT, {
  // Opening the sheet offers one a day from tomorrow. Nothing is kept until its button is tapped.
  days(rid) { const r = rec(rid), ps = planOf(rid), m = {}; if (ps.length) ps.forEach(p => m[p.day] = p.n); else for (let i = 1; i <= Math.min(6, Math.floor(portionsOf(r))); i++) m[S.day + i] = 1; show({ k: 'days', rid, m }); },
  dn(d, by) { const s = sh(), free = portionsOf(rec(s.rid)) - total(s.m), n = (s.m[d] || 0) + (+by > 0 ? Math.min(1, free) : -1); if (n > 0) s.m[d] = n; else delete s.m[d]; },
  cleardays() { sh().m = {}; },
  dodays() {
    const s = sh(), r = rec(s.rid), u = keep(), put = !r.onList && !r.ready && !active(r.id).length;
    if (put) putOnList(r, portionsOf(r));
    S.plan = S.plan.filter(p => p.rid !== r.id || p.day < S.day).concat(Object.entries(s.m).map(([d, n]) => ({ rid: r.id, day: +d, n })));
    N.sheets = []; say(put ? `${r.title} added to your list` : 'Eating days saved', u);
  },
});

/* ---------- today ---------- */
const todays = () => S.plan.filter(p => p.day === S.day), missed = () => S.plan.filter(p => p.day === S.day - 1);
function plannedCard(p) {
  const r = rec(p.rid), b = active(r.id)[0], ok = reach(r.id)(p), cook = !r.onList && r.ready;
  const why = b ? ok ? '' : `Only ${por(left(b))} left` : cook ? 'Not cooked yet' : r.onList ? `On your list · ${toBuyFor(r.id)} to buy` : 'No portions left';
  const main = b && ok ? btn('f grow', a('eaten', r.id), 'Eaten', 'check', `aria-label="Eaten: ${esc(r.title)}" style="flex:1 1 130px"`) : cook ? btn('f grow', a('cook', r.id), 'Cook', 'soup_kitchen', 'style="flex:1 1 130px"') : '';
  return `<section class="card" data-t="planned"><button style="display:flex;gap:12px;align-items:center;width:100%;min-height:48px" ${a('recipe', r.id)}>${art(r, 52)}<span style="flex:1;min-width:0"><span class="tm" style="display:block">${r.title}</span><span class="bm q">${por(p.n)} · ${planFig(p)}</span></span></button>
    ${why ? `<p class="bm w" style="margin-top:8px">${why}</p>` : ''}<div class="acts" style="margin-top:12px">${main}${btn('t', a('change', r.id, p.day), 'Change', '', `aria-label="Change ${esc(r.title)}" style="flex:1 1 110px"`)}</div></section>`;
}
const missedRow = p => { const r = rec(p.rid); return `<section class="card" data-t="missed"><p class="tm">${r.title}</p><p class="bm q">${por(p.n)} · not logged</p><div class="acts" style="margin-top:10px">${active(r.id).length ? btn('t', a('latelog', r.id), 'Log meal', 'restaurant', 'style="flex:1 1 130px"') : ''}${btn('x', a('skip', r.id, p.day), 'Not eaten', '', 'style="flex:1 1 110px"')}</div></section>`; };
const stockRow = b => { const r = rec(b.rid), ds = dayList(r.id); return `<div class="grp" data-t="stock"><button class="row" style="padding:10px 12px;flex-wrap:wrap" ${a('recipe', r.id)}>${art(r, 40)}<span style="flex:1 1 150px;min-width:0"><span class="tm" style="display:block">${r.title}</span><span class="bm q">${num(left(b))} of ${num(b.made)} portions left</span></span>${tubs(b, 0, true)}</button></div>`; };
const firstMeals = PAGES.meals;
PAGES.meals = t => {
  const pg = firstMeals(t), td = todays(), ms = missed(); if (!S.plan.length) return pg;
  const el = document.createElement('div'); el.innerHTML = pg.html; const sc = $('.scroll', el), strip = $('.strip', el);
  const sum = td.reduce((f, p) => { const n = nutrition(rec(p.rid)); return n.none ? f : [f[0] + n.fig[0] * p.n, f[1] + n.fig[1] * p.n]; }, [0, 0]);
  const html = (td.length ? sec('Planned today', td.length > 1 ? `<span class="bm q">${Math.round(sum[0])} kcal · ${Math.round(sum[1])} g protein</span>` : '') + td.map(plannedCard).join('') : '') + (ms.length ? sec('Yesterday') + ms.map(missedRow).join('') : '');
  strip.insertAdjacentHTML('afterend', html);
  // The dish planned today has its button above; below it is only what is left of the batch.
  S.batches.filter(b => active(b.rid)[0] === b).forEach(b => { const c = sc.querySelectorAll('[data-t=batch]'); const i = S.batches.filter(x => active(x.rid)[0] === x).indexOf(b); const card = c[i]; if (!card) return;
    if (td.some(p => p.rid === b.rid)) card.dataset.swap = b.id; else { const ds = dayList(b.rid); if (ds) $('.bm.q', card).textContent += ' · ' + ds; } });
  el.querySelectorAll('[data-swap]').forEach(c => c.outerHTML = stockRow(S.batches.find(b => b.id == c.dataset.swap)));
  el.querySelectorAll('.grp .row').forEach(row => { const rid = (row.dataset.a || $('[data-a^="recipe|"]', row)?.dataset.a || '').match(/^recipe\|(.*)/)?.[1], r = rid && rec(rid), q = $('.bm.q', row); if (r && q && (r.onList || r.ready) && dayList(rid) && !row.closest('[data-t=stock]')) q.textContent += ' · ' + dayList(rid); });
  // Said once: a dish planned today that is still to cook has its Cook above.
  el.querySelectorAll('.grp [data-a^="cook|"]').forEach(c => { if (!td.some(p => a('cook', p.rid) === `data-a="${c.dataset.a}"`)) return; const row = c.closest('.row'), g = row.parentElement; row.remove(); if (!g.children.length) { g.previousElementSibling.remove(); g.remove(); } });
  if (td.length) pg.fab = pg.fab && btnFab(S.batches.some(b => active(b.rid)[0] === b) ? 'Other meal' : 'Log meal', a('picker'), true);
  return { ...pg, html: el.innerHTML };
};
SHEETS.change = s => {
  const r = rec(s.rid), b = active(r.id)[0], others = planOf(r.id).filter(p => p.day !== s.from && p.day !== s.day).reduce((t, p) => t + p.n, 0), most = Math.max(portionsOf(r) - others, 0);
  return sheet('Change', r.title, `<div><p class="ts" style="margin-bottom:6px">Portions</p>${radios('Portions', [.5, 1, 1.5, 2].map(n => [n, num(n), n > most]), s.n, 'setn')}</div>
    <div><p class="ts" style="margin-bottom:6px">Day</p>${radios('Day', Array.from({ length: 7 }, (_, i) => [S.day + i, i ? dateOf(S.day + i).slice(0, 6) : 'Today']), s.day, 'setday')}</div>`, btn('x', a('skip', s.rid, s.from), 'Skip') + btn('f lg', a('dochange'), 'Save', '', s.n > most ? 'disabled' : ''));
};
Object.assign(ACT, {
  eaten(rid) {
    const u = keep(), r = rec(rid), b = active(rid)[0], p = todays().find(x => x.rid === rid), n = nutrition(r); if (!b || !p || p.n > left(b)) return say('That has changed since. Look again.');
    b.eaten += p.n; if (!left(b)) b.endDay = S.day; S.plan = S.plan.filter(x => x !== p);
    S.log.push({ id: ++S.uid, day: S.day, time: S.time, name: r.title, rid, n: p.n, fig: n.none ? null : [...n.fig], partial: !n.none && !['done', 'pub', 'own'].includes(n.state), from: 'batch', batch: b.id });
    say(`${r.title} logged. ${left(b) ? `${por(left(b))} left` : 'No portions left'}`, u);
  },
  change: (rid, day) => show({ k: 'change', rid, from: +day, day: +day, n: S.plan.find(p => p.rid === rid && p.day == day).n }),
  dochange() { const s = sh(), u = keep(), there = s.day !== s.from && S.plan.find(p => p.rid === s.rid && p.day === s.day); S.plan = S.plan.filter(p => !(p.rid === s.rid && (p.day === s.from || p.day === s.day))).concat({ rid: s.rid, day: s.day, n: s.n + (there ? there.n : 0) }); N.sheets = []; say(s.day === s.from ? 'Changes saved' : `Moved to ${dateOf(s.day)}`, u); },
  skip(rid, day) { const u = keep(); S.plan = S.plan.filter(p => !(p.rid === rid && p.day == day)); N.sheets = []; say(`Skipped. ${active(rid)[0] ? `${por(left(active(rid)[0]))} left` : 'Nothing logged'}`, u); },
  latelog(rid) { ACT.log('batch', active(rid)[0].id); const s = sh(), p = missed().find(x => x.rid === rid); s.day = S.day - 1; s.n = Math.min(p.n, left(active(rid)[0])); },
  nextday() { S.day = Math.min(S.day + 1, LAST_START); S.time = '12:45'; V.logDay = null; },
});
// Logging a portion any other way answers the plan for that day too, so nothing is asked twice.
const firstLog = ACT.dolog, firstOff = ACT.offlist, firstDel = ACT.dodelrecipe;
ACT.dolog = () => { const s = sh(), n0 = S.log.length; firstLog(); if (S.log.length === n0) return; const m = S.log.at(-1), r = s.rid && rec(s.rid); if (r && s.src !== 'freezer') { if (['pub', 'own'].includes(nutrition(r).state)) m.partial = false; const p = S.plan.find(x => x.rid === s.rid && x.day === s.day); if (p) { p.n -= s.n; S.plan = S.plan.filter(x => x.n > 0); } } };
ACT.offlist = id => { firstOff(id); if (!active(id).length) S.plan = S.plan.filter(p => p.rid !== id); };
ACT.dodelrecipe = id => { firstDel(id); S.plan = S.plan.filter(p => p.rid !== id); };

const firstLogPage = PAGES.log;
PAGES.log = t => { const pg = firstLogPage(t), d = V.logDay ?? S.day, td = d === S.day ? todays() : []; if (td.length) pg.html = pg.html.replace(/<div style="height:88px"><\/div><\/div>$/, x => `${sec('Planned')}<div class="grp" data-t="logplan">${td.map(p => `<div class="row" style="padding-left:16px"><span class="m"><span class="tm" style="display:block">${rec(p.rid).title}</span><span class="bm q">${por(p.n)} · ${planFig(p)}</span></span></div>`).join('')}</div>` + x); return pg; };

/* ---------- a recipe's nutrition: its page's own figures first ---------- */
LEAD.pub = LEAD.own = '';
const firstNutrition = nutrition;
const worked = r => { const n = firstNutrition(r); if (n.fig) n.fig = n.fig.map(v => v == null ? v : Math.round(v)); return n; };
nutrition = r => r.src === 'pub' ? { fig: r.pub, state: 'pub', check: 0, out: 0 } : r.src === 'own' ? { fig: r.own, state: 'own', check: 0, out: 0 } : worked(r);
const firstNutritionPage = PAGES.nutrition, firstWhich = ACT.which;
PAGES.nutrition = t => {
  const r = rec(t.id); if (!r.pub) return firstNutritionPage(t);
  const n = nutrition(r), f = n.fig, calc = worked(r), opt = (k, title, sub) => `<button class="row" role="radio" aria-checked="${r.src === k}" ${k === 'own' ? a('ownfig', r.id) : a('src', r.id, k)}><span class="rad"></span><span class="m"><span class="tm" style="display:block">${title}</span><span class="bm q">${sub}</span></span>${k === 'own' ? ic('chevron_right', 'q') : ''}</button>`;
  const head1 = { pub: `From ${r.from}`, own: 'Your figures', partial: 'Partial estimate', sofar: 'Estimated so far', done: 'Worked out' }[n.state], rest = r.ing.at(-1)[0].replace(/,? to serve.*$/, '');
  let low = '';
  if (r.src === 'calc') { const el = document.createElement('div'); el.innerHTML = firstNutritionPage(t).html; $('.card', el).remove(); low = $('.scroll', el).innerHTML; }
  return { html: `${head('Nutrition', r.title, '', true)}<div class="scroll" data-s="nut-${r.id}">
    <section class="card" data-t="figures"><p class="ts ${n.check ? 'w' : 'q'}">${head1} · per portion</p><div class="figs" style="margin:6px 0 4px"><div><p class="num">${n.state === 'done' ? 'About ' : ''}${f[0]} kcal</p><p class="bm q">Energy</p></div><div><p class="num">${f[1]} g</p><p class="bm q">Protein</p></div></div><p class="bm q">${f[2]} g carbohydrate · ${f[3]} g fat · ${f[4]} g fibre</p></section>
    ${sec('Figures from')}<div class="grp" role="radiogroup" aria-label="Figures from">${opt('pub', r.from, `${r.pub[0]} kcal · ${r.pub[1]} g protein${r.edited ? ' · before your change' : ''}`)}${opt('calc', 'Worked out', `${calc.state === 'done' ? 'About ' : ''}${calc.fig[0]} kcal · ${calc.fig[1]} g protein${calc.check ? ` · ${calc.check} to check` : ''}`)}${opt('own', 'Your own', r.own ? `${r.own[0] ?? '?'} kcal · ${r.own[1] ?? '?'} g protein` : 'Type them')}</div>
    ${low || `${sec('Not added')}<div class="grp"><div class="row"><span class="m"><span class="tm" style="display:block">To serve</span><span class="bm q">${cap(rest)}</span></span></div></div><div style="height:24px"></div>`}</div>` };
};
SHEETS.ownfig = s => sheet('Your figures', `${rec(s.rid).title} · per portion`, `<div style="display:flex;gap:10px;flex-wrap:wrap">${[['Energy, kcal', 'o0'], ['Protein, g', 'o1'], ['Carbohydrate, g', 'o2'], ['Fat, g', 'o3'], ['Fibre, g', 'o4']].map(([l, k]) => `<label class="tf" style="flex:1 1 130px"><span>${l}</span><input data-i="${k}" inputmode="decimal" value="${esc(V[k] ?? '')}"></label>`).join('')}</div>`, btn('f lg', a('doown'), 'Save'));
Object.assign(ACT, {
  src(id, k) { const r = rec(id); if (r.src === k) return; const u = keep(); r.src = k; say(k === 'pub' ? `Using ${r.from}’s figures` : 'Using the worked-out figures', u); },
  which(id, i, o) { if (id !== 'bean') return firstWhich(id, i, o); Object.assign(rec(id).nut[i], { st: 'ok', food: o, src: 'your choice' }); },
  ownfig(id) { const r = rec(id); (r.own || nutrition(r).fig).forEach((v, i) => V['o' + i] = v ?? ''); show({ k: 'ownfig', rid: id }); },
  doown() { const r = rec(sh().rid), u = keep(), v = [0, 1, 2, 3, 4].map(i => V['o' + i] === '' || isNaN(V['o' + i]) ? null : +V['o' + i]); if (v[0] == null) return say('Type the energy'); r.own = v; r.src = 'own'; N.sheets = []; say('Your figures saved', u); },
  // Stands in for the app's own Edit recipe, which is not redrawn here: a second can of beans.
  editbean() { const r = rec('bean'), u = keep(), i = r.ing.findIndex(x => /black beans/.test(x[0])); r.ing[i][0] = '2 x 400g cans black beans drained but not rinsed'; r.ing[i][2] = 2; r.nut[i] = { ...BEAN_EDIT }; r.edited = true; r.src = 'calc'; say('Recipe changed. Nutrition is worked out from it now', u); },
});
const firstMenu = menu;
menu = m => m === 'recipe:bean' ? firstMenu(m).replace(/data-a="same\|Edit recipe"/, a('editbean')) : firstMenu(m);

/* ---------- scenes and the demo's own list ---------- */
const sunday = () => { S.day = 5; S.time = '10:20'; S.batches = []; S.log = [{ id: 31, day: 5, time: '08:30', name: 'Porridge', n: 1, fig: [290, 9, 45, 7, 5], from: 'typed' }]; S.items = S.items.filter(i => i.parts.some(p => p[0] === null) && !i.done); rec('pie').ready = false; rec('traybake').onList = null; N.tab = 'recipes'; };
const monday = (cookedToo = true) => { sunday(); const r = rec('bean'); S.plan = [6, 7, 8, 9].map(day => ({ rid: 'bean', day, n: 1 })); if (cookedToo) S.batches = [{ id: 51, rid: 'bean', made: 4, eaten: 0, frozen: 0, day: 5 }]; else r.ready = true; S.day = 6; S.time = '19:05'; S.log.push({ id: 32, day: 6, time: '08:10', name: 'Porridge', n: 1, fig: [290, 9, 45, 7, 5], from: 'typed' }); N.tab = 'meals'; };
Object.assign(SCENES, {
  'd-recipe'() { sunday(); push('recipe', { id: 'bean' }); }, 'd-days'() { SCENES['d-recipe'](); ACT.days('bean'); }, 'd-added'() { SCENES['d-days'](); ACT.dodays(); },
  'd-today'() { monday(); }, 'd-eaten'() { monday(); ACT.eaten('bean'); const m = N.snack; setTimeout(() => { N.snack = m; draw(); }); }, 'd-change'() { monday(); ACT.change('bean', 6); }, 'd-notcooked'() { monday(false); },
  'd-missed'() { monday(); S.day = 7; S.time = '12:30'; }, 'd-two'() { monday(); S.batches.push({ id: 52, rid: 'dal', made: 4, eaten: 2, frozen: 0, day: 4 }); S.plan.push({ rid: 'dal', day: 6, n: 1 }); }, 'd-short'() { monday(); S.batches[0].frozen = 2; push('recipe', { id: 'bean' }); },
  'd-log'() { monday(); push('log'); }, 'd-nutrition'() { SCENES['d-recipe'](); push('nutrition', { id: 'bean' }); }, 'd-edited'() { SCENES['d-nutrition'](); ACT.editbean(); N.snack = null; }, 'd-own'() { SCENES['d-nutrition'](); ACT.ownfig('bean'); },
});
STEPS.unshift(['d-recipe', 'Add with eating days', 'Sunday: pick the days, add to list'], ['d-today', 'Eat today’s portion', 'Monday: one tap, or change it'], ['d-missed', 'A day not logged', 'Tuesday: nothing was logged for you'], ['d-nutrition', 'The page’s own nutrition', 'And what an edit does (menu, Edit recipe)']);
if (!location.hash) { const shop = SCENES.shop; SCENES.shop = () => { SCENES.shop = shop; SCENES['d-recipe'](); }; }
