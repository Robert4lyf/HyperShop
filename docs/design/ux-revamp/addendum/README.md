# Addendum 1: eating days, and nutrition from the recipe's page

2 January 2027. Ideas to look at, after the [first design](../README.md), which stays as it was. None of this is in the
app.

## What I recommend

1. **Use the recipe page's own nutrition first.** Do this before anything else here. It is small, and the gain is large.
2. **Eating days: yes, as an extra you can ignore.** Build it after portions left is working.
3. Keep the three tabs. The other ideas are [later](#later-in-this-order).

Try it: download [`index.html`](index.html) and open it. It works offline. It starts on the Good Food recipe, on a
Sunday; **Next day** moves time on.

## Eating days

| Choose | Today | Eaten |
| --- | --- | --- |
| <img src="images/2-choose-days.png" width="260" alt="Four portions, one each on Monday to Thursday"> | <img src="images/3-today.png" width="260" alt="Meals, with today's planned portion and an Eaten button"> | <img src="images/4-eaten.png" width="260" alt="After Eaten: logged, three portions left"> |

More: [the recipe](images/1-recipe.png), [change or skip](images/5-change.png), [a day not logged](images/6-not-logged.png),
[large text](images/9-large-text.png), [dark](images/10-dark.png).

**Add to list does not change.** Eating days is a row on the recipe. Open it and it offers one portion a day from
tomorrow; change any of them, or leave some with no day. Its button adds to the list and keeps the days together.

**What it saves, honestly.** For a dish of four, against the first design, it costs one tap and saves one a day: 2 taps
then 4, not 1 then 8.
The larger gain is not having to remember or choose. If your days change a lot, moving portions will use that up.

Rules:

- **A day is a note, not a meal.** It changes nothing on the list, the batch, the freezer, the log or Health Connect.
- **Only Eaten logs it.** It makes the same checks as Log. If something changed since the card was drawn, it says so and
  logs nothing.
- **What is cooked decides.** Eaten shows only when there is enough left. Freeze two, and the later days say "none left".
  The days themselves are not rewritten.
- **A day that goes by logs nothing.** The next day asks once: Log meal, or Not eaten.
- **Logging it any other way answers that day**, so it is not asked twice.
- **Planned and logged are never added together.** Planned figures are the recipe's now. They are fixed when you tap Eaten.

**Why this is not the old planner.** That was a week to fill in, and a way to put things on the list. Here you start from
a recipe, give days only to portions it makes, and up to a week ahead. Meals shows today, and yesterday if it is not
answered. There is no week page.

## Nutrition from the recipe's page

| As imported | After changing an ingredient |
| --- | --- |
| <img src="images/7-nutrition.png" width="260" alt="256 kcal and 19 g protein, from Good Food"> | <img src="images/8-nutrition-changed.png" width="260" alt="Partial estimate worked out from the ingredients"> |

Your [example recipe](https://www.bbcgoodfood.com/recipes/pulled-chicken-black-bean-chilli), a portion:

| | Energy | Protein | To check |
| --- | --- | --- | --- |
| The page's own figures | 256 kcal | 19 g | 0 |
| Worked out by the app on `main`, with no help | 90 kcal | 1 g | 5 |
| The same with [#121](https://github.com/Robert4lyf/HyperShop/pull/121) | 124 kcal | 2 g | 4 |

The app is honest about this: it says "Partial estimate". But the page already has the answer, and the import throws it
away (`Extractor.kt:337`, which reads the title, servings, lines, steps and photo).

**How many pages have it.** I read the 12 recipe pages listed in `testdata/pages/SOURCES.md`. One refused. Of the other
11, 8 give all five figures and 3 give none. So most, not all, and the app's own working out still matters.

Rules:

- **One source at a time**: your own figures, then the page's, then worked out. Never a mix in one figure.
- **Use the page's** when it gives energy, protein, carbohydrate and fat a portion, and says how many it serves. Missing
  fibre is "Not known". Anything less is worked out.
- **Check that they add up.** Energy should be near what the protein, carbohydrate, fat and fibre come to. The nine pages
  that give figures, yours included, were within 10%. Beyond 15%, work it out.
- **Changing an ingredient or an amount** switches to worked out. The page's stays one tap away, marked "before your
  change". A new name, note, photo, rating or serving on the list changes nothing.
- **To serve is not added.** Rice, tortillas and toppings are listed and left at that. Log them separately if you had them.
- **Meals already logged never change**, whichever source is picked later.

Watch for:

- **Salt.** All four Good Food pages label grams of salt as milligrams of sodium. HyperShop does not show salt, and
  should not start with this.
- **A page can be wrong and still add up.** Delish gives its chicken pot pie 3 g of carbohydrate. That is why the source
  is named and can be changed.
- **American sites** usually count fibre inside carbohydrate; British ones do not. Keep what the page says.

## The smallest order to build it

| | What | Needs | Data |
| --- | --- | --- | --- |
| 1 | **Page nutrition** on new imports, "From Good Food", and the three choices | #121 and #122 merged first: one changes the same page, the other the database | One new field on the saved recipe, and a new source in logged meals |
| 2 | **Three tabs** ([plan](../PLAN.md), phase 1) | Your yes | None |
| 3 | **Portions left** (phase 4) | [#122](https://github.com/Robert4lyf/HyperShop/pull/122) | As #122 |
| 4 | **Eating days** | 3 | One new table: recipe, day, portions |

The rest of the first plan follows in its own order. Within 1, start with reading, keeping and showing the figures. For
recipes you already have, add a "Check the page" button that fetches once when tapped.

For whoever builds it:

- The saved-page fixtures have had their nutrition removed, so 1 needs new ones.
- `PlannedMeal` holds a week, not a day, and "Most used" counts it. Leave it alone; eating days get their own table.
- `CLAUDE.md` says only "Log" logs a meal, and that a recipe's nutrition is never kept. Both need rewording, on purpose.
- Both new kinds of data go in the backup, and an older backup must still restore.

## Later, in this order

1. **Log again.** Your regular foods at the top of Other meal, one tap each. Small, and uses only what is already logged.
2. **Planned figures for the next days**, on the Meal log's own pages. Almost free once there are eating days.
3. **Use soon.** Fresh fruit and veg to check, such as seven days after you bought them. The app already knows what was
   bought and when.
   - A short group in Meals, only when something is due: Used, Discarded, Keep longer, and which saved recipes use it.
   - A reminder to look, never an expiry date or a promise that food is safe. A date on the pack comes first. No meat,
     fish or dairy.
   - Not an inventory: no amounts, and nothing counts as "at home".
   - Each number of days needs a source, as the food table has.
   - Keep it in the app at first. A daily notification needs a permission the app does not ask for today.
4. **Repeat last week.** Last, because this is how the old planner comes back.

## Decisions for you

1. **Is Eaten allowed to log with one tap**, with no sheet in between? The card shows the dish, portion and figures first,
   and there is an Undo. I would.
2. **Should meals with a page's figures go to Health Connect?** Figures you type do; partial estimates do not. I would
   share them, as a deliberate change to the [contract](../../../health-connect-contract.md).

## What was checked

- `node docs/design/ux-revamp/prototype/tests/flows.js --days` passes: the first design's 15 journeys with the same taps,
  10 new ones, and 240 pictures (48 screens at five sizes and themes) for cut-off text, 48 dp buttons and contrast.
- The first prototype rebuilds to exactly the same file, and its own tests still pass.
- The two "worked out" rows came from the app's own calculator, run on scratch copies of `main` (`546885f`) and #121
  (`e7cccb0`). The page was read on 2 January 2027.
- **Not done:** no app code, no Android checks for this addendum, no phone. What you get by answering a check in the
  prototype is made up, and so are its porridge and dal. The chilli's name, ingredients and figures are Good Food's; the
  steps are in my own words.

Source: [`days.js`](../prototype/src/days.js), [`days.css`](../prototype/src/days.css), laid over the first prototype.
