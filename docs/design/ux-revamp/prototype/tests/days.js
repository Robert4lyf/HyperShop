// The addendum's own journeys; run with  node flows.js --days
exports.scenes = ['d-recipe', 'd-days', 'd-added', 'd-today', 'd-eaten', 'd-change', 'd-notcooked', 'd-missed', 'd-two', 'd-short', 'd-log', 'd-nutrition', 'd-edited', 'd-own'];
exports.tests = ({ at, app, tap, type, sees, not, sysBack, count, assert, restart, page }) => {
  const next = () => page().evaluate(() => document.querySelector('[data-d=nextday]').click()), BEAN = 'Pulled chicken & black bean chilli';
  const card = t => app().locator(`[data-t=${t}]`, { hasText: BEAN });
  return {
    async 'adding without days is as it was'() {
      await at('d-recipe'); await tap('Add to list'); await sees('added to your list'); await sees('On your list'); await not('Mon,');
      await at('recipes'); await tap(`Add ${BEAN} to list`); await sees('added to your list');
    },
    async 'Sunday to Thursday: pick days, shop, cook, and a tap a day'() {
      await at('d-recipe'); restart(); await tap('Eating days'); await sees('All 4 have a day'); await tap('Add to list'); count('From the recipe: one a day, and on the list'); await sees('Mon, Tue, Wed, Thu'); await sees('added to your list');
      await tap('Undo'); await not('Mon, Tue'); await sees('Add to list'); await tap('Eating days'); await tap('Add to list'); await sysBack();
      await tap('Shop', 'tab'); for (const b of await app().locator('.tick').all()) await app().locator('.tick[aria-checked=false]').first().click(); await tap('Finish shopping'); await sees('ready to cook');
      await tap('Meals', 'tab'); await sees('Serves 4 · Mon, Tue, Wed, Thu'); await not('Planned today'); await tap(`Cook ${BEAN}`); await tap('Mark as cooked'); await tap('Done'); await sees('4 of 4 portions left'); await sees('Cooked today · Mon, Tue, Wed, Thu');
      for (const [l, d] of [['3 portions left', 'Tue, Wed, Thu'], ['2 portions left', 'Wed, Thu'], ['1 portion left', 'Thu'], ['No portions left', '']]) {
        await next(); await sees('Planned today'); await sees('1 portion · 256 kcal · 19 g protein'); await sees('nothing logged'); // a day that comes logs nothing
        restart(); await tap(`Eaten: ${BEAN}`); if (l[0] === '3') count('Each day, with Meals open'); await sees(`logged. ${l}`); await sees('1 meal logged'); await sees('256 kcal · 19 g protein'); await not('Planned today'); if (d) await sees(d); }
      await next(); await not('Planned today'); assert.equal(await app().getByRole('button', { name: /^Eaten/ }).count(), 0);
    },
    async 'some with no day, two on a day, and never more than there are'() {
      await at('d-recipe'); await tap('Eating days'); await tap('Fewer on Thu'); await sees('1 portion with no day'); await tap('More on Mon'); await sees('All 4 have a day'); const d = app().getByRole('dialog'); assert.ok(await d.getByRole('button', { name: 'More on Fri' }).isDisabled());
      await tap('Clear'); await sees('4 portions with no day'); await tap('More on Sat'); await tap('Add to list'); await sees('Sat'); await not('Mon,');
    },
    async 'Eaten, and its Undo'() {
      await at('d-today'); await sees('Today · 1 meal logged 290 kcal · 9 g protein'); await tap(`Eaten: ${BEAN}`); await sees('2 meals logged 546 kcal · 28 g protein'); await sees('3 of 4 portions left');
      await tap('Undo'); await sees('1 meal logged 290 kcal'); await sees('Planned today'); await sees('4 of 4 portions left');
    },
    async 'change: move, another amount, skip'() {
      await at('d-today'); await tap(`Change ${BEAN}`); await tap('Fri 22', 'radio'); await tap('Save'); await sees('Moved to Fri 22 Jan'); await not('Planned today'); await sees('Tue, Wed, Thu, Fri'); await sees('1 meal logged');
      await at('d-today'); await tap(`Change ${BEAN}`); assert.ok(await app().getByRole('radio', { name: '2', exact: true }).isDisabled(), 'the others have a day'); await tap('½', 'radio'); await tap('Save'); await sees('½ portion · 128 kcal');
      await tap(`Eaten: ${BEAN}`); await sees('3½ portions left'); await at('d-today'); await tap(`Change ${BEAN}`); await tap('Skip'); await sees('Skipped. 4 portions left'); await sees('1 meal logged'); await tap('Undo'); await sees('Planned today');
    },
    async 'Log meal answers the day too'() {
      await at('d-today'); await tap('Other meal'); await app().getByRole('dialog').getByRole('button', { name: new RegExp('^' + BEAN) }).click(); await tap('Log 1 portion'); await sees('3 portions left'); await not('Planned today');
    },
    async 'a day gone by logs nothing, and is asked about once'() {
      await at('d-missed'); await sees(/Yesterday Pulled chicken & black bean chilli 1 portion · not logged/); await sees('nothing logged'); await sees('4 of 4 portions left'); await card('missed').getByRole('button', { name: 'Log meal' }).click(); await sees('Yesterday'); await tap('Log 1 portion'); await sees('3 portions left'); await sees('nothing logged'); await not('not logged');
      await at('d-missed'); await next(); await sees('1 portion · not logged'); assert.equal(await card('missed').count(), 1, 'only yesterday is asked about'); await tap('Not eaten'); await sees('4 portions left');
    },
    async 'what is there decides, not the plan'() {
      await at('d-notcooked'); await sees('Not cooked yet'); await not('Ready to cook'); assert.equal(await app().getByRole('button', { name: /^Eaten/ }).count(), 0); await card('planned').getByRole('button', { name: 'Cook' }).click(); await sees('Mark as cooked');
      await at('d-short'); await sees('Today, Tue · none left for Wed and Thu'); await sees('2 frozen');
    },
    async 'planned is never added to logged'() { await at('d-two'); await sees('Today · 1 meal logged 290 kcal · 9 g protein'); await sees('Planned today 576 kcal · 33 g protein'); await tap(/Meal log/); await sees('Logged · 1 meal 290 kcal'); await sees('Planned'); await sees('1 portion · About 320 kcal · 14 g protein'); },
    async 'figures from the page, an edit, and your own; what was logged stays'() {
      await at('d-today'); await tap(`Eaten: ${BEAN}`); await tap(new RegExp('^' + BEAN)); await sees('From Good Food · per portion'); await tap(/256 kcal/); await sees('From Good Food'); await sees('18 g carbohydrate · 10 g fat · 7 g fibre'); await sees('Not added'); await sysBack();
      await tap('More', 'button', 0, true); await tap('Edit recipe', 'menuitem'); await sees('worked out from it now'); await tap(/Partial estimate/); await sees('256 kcal · 19 g protein · before your change'); await sees('To check');
      await tap(/^Good Food/, 'radio'); await sees('From Good Food'); await tap(/^Your own/, 'radio'); await type('Energy, kcal', '300'); await tap('Save'); await sees('Your figures'); await sees('300 kcal');
      await sysBack(); await sysBack(); await tap(/Meal log/); await sees('1 portion · 256 kcal · 19 g protein');
    },
  };
};
