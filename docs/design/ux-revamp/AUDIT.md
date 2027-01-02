# Audit and design

Of `main` at `546885f`. [README](README.md) has the short version; [PLAN](PLAN.md) the order of work.

**How each statement is known**

- **Run**: the real app shell, clicked through by a test under Robolectric on 360×740 dp (and 320×568 dp at 200% text),
  with made-up recipes. Its screens are in [`images/today`](images/today). Taps were counted by the test.
- **Code**: read in the source, not seen running.
- **Prototype**: counted by [`prototype/tests/flows.js`](prototype/tests/flows.js) in Chromium.

`main` has neither draft in it: #121 (ingredient coverage) or #122 (cooked batches). Where #122 changes a finding, it says so.

Nobody was watched using the app, and it was not run on a phone. Speed, TalkBack and one-handed reach were not measured.

## What makes it confusing

1. **Cooked food disappears.** After "Mark as cooked", the message is "Cooked Weeknight chilli". The recipe drops down
   the list and offers "Add to list" again. Nothing says four portions exist. *Run:*
   [`recipes-after-cooking`](images/today/recipes-after-cooking.png)
2. **The meal log and freezer are behind unnamed icons**, in a row of four at the top of Recipes. *Run:*
   [`recipes`](images/today/recipes.png). At 320 dp and 200% text they cut the title to "Reci…":
   [`recipes-320-200`](images/today/recipes-320-200.png)
3. **A recipe's page has six actions in three styles**, below the ingredients: Mark as cooked, Add to list, Open
   recipe, Cooking view, Put in the freezer, Log meal. The one you need next does not stand out.
   *Run:* [`recipe-ready`](images/today/recipe-ready.png)
4. **Logging from a recipe's page shows nothing.** The message and its Undo appear under the page. *Run and code:*
   [`recipe-after-logging`](images/today/recipe-after-logging.png), `RecipesRoute.kt:233`
5. **Logging never says what is left**, and "Put in the freezer" starts at 4 portions however many were eaten.
   *Run:* [`log-dialog`](images/today/log-dialog.png), [`freeze-dialog`](images/today/freeze-dialog.png). #122 fixes this
   in the log and on the recipe's page. Points 1 and 2 stay: you still have to open the right recipe to see it
6. **The same "+" means three things**: add a recipe, put in the freezer, log a meal. *Run.*
7. **Finishing a shop leads nowhere.** The list says "Nothing on the list", and the message about what is ready to cook
   goes away. *Run:* [`shop-finished`](images/today/shop-finished.png)

Smaller things:

- **Going back looks four ways**: an arrow, "Back to recipe", "Review later", "Cancel". *Run and code.*
- **Six wordings for how many portions**: Serves, Cooking for, Portions made, Portions, Set servings, Set portions.
- **The log's picker lists a recipe twice**, under This week and Saved recipes. *Run:*
  [`log-picker`](images/today/log-picker.png)
- **Two share entries** in the list's menu, "Share shopping list" and "Share list as text". *Code.*
- **Green words on tinted panels are faint**: Cancel and Log on the dialog are 4.1:1, and 4.5:1 is the usual minimum.
  Measured from the picture's colours.

## Ratings

My judgement from the evidence above, out of 5.

| | Today | Why |
| --- | --- | --- |
| Shopping | 5 | Add, tick and finish are quick, with no dead ends until the end |
| Finding things | 2 | Log, freezer and cooking are behind icons or under the ingredients |
| Speed | 3 | Shopping is quick. Logging a cooked meal takes 4 or 5 taps, eating from the freezer 5 |
| Clarity | 2 | Planned, cooked, eaten and frozen amounts are never shown together |
| Accessibility | 3 | Icons have spoken names and targets are large. Titles are cut at 200% and some green text is faint |
| Coherence | 3 | One look throughout, but four ways back and one "+" with three meanings |

## Every screen, and the way to it

| Screen | Today | Proposed |
| --- | --- | --- |
| Shopping list | Tab. The app opens on the tab you left | Tab, **Shop** |
| Item, edit item, leftovers on finishing | From the list | The same |
| Recipes | Tab | Tab |
| Recipe | Sheet over Recipes | Full page, from any tab |
| Cooking view | Recipe › small text button | Meals › **Cook**, or the recipe |
| Nutrition › line › usual foods | Recipe › card; up to four layers | Recipe › page; common answers in place |
| Meal log | Recipes › fork icon | Meals › top row |
| Log a meal | Log › "+", recipe, cooking view, freezer | Meals, recipe, cooking, freezer, log |
| Freezer | Recipes › snowflake | Meals › **Freezer · 5 portions** |
| Import review | Share to the app, or Recipes › "+" | The same; the button says **Add recipe** |
| Settings | Gear on both tabs | Every tab's menu › **Settings** |
| Walking order | Settings | Settings, and Shop's menu |
| Ingredient library, usual foods | Settings | Settings |
| Health Connect | Settings; Android's own link | Those, and Meals' menu |
| Widget, "Add item" shortcut, watch | Open or update the list | The same |
| Voice test, debug tools | Settings › Advanced | The same |

## The main tasks

Starting from the shopping list. "Swipe" is a scroll needed to reach the button on that screen size.

| Task | Today (run) | Proposed (prototype) | |
| --- | --- | --- | --- |
| Add an item, tick it, finish | 4 taps | 4 taps | Same. Counts the keyboard's Done |
| Pick a recipe, serve 6, on the list | 4 taps, 1 swipe | 4 from its row, 5 from its page | The page sets servings before adding |
| See what is ready after a shop | 1 | 1 | Now there is a button for it |
| Start cooking | 3 | **2** | |
| Mark as cooked | **2** | 4 | Costs two: one to start cooking, one for how many it made |
| Log a portion of a cooked meal | 4 or 5 | **3** | And it says what is left |
| Freeze 2 portions | 6 | **3** | |
| Eat a frozen portion, and take it out | 5 | **4** | 5 if the tick stays off |
| Log something typed in | 7 | **6** | |
| See today's meals | 2 | 2 | A named row, not an icon |
| Change a logged meal | 5 | 5 | |
| Give an ingredient its weight | 6, 1 swipe | **5** | |
| Open Settings | **1** | 2 | Rarely used, and now it has a name |
| See the watch's status | 1, 1 swipe | 2, 1 swipe | At 360×740 dp |
| Open the Health Connect page | 2, 2 swipes | 3 | Last tap counted by hand |
| Rename, edit or delete a recipe | **3** | 4 | Counted by hand. The per-card menu moves to the recipe's page |

Today's 4 taps to log from a recipe's page leave out scrolling: the test opened the page already scrolled. At 320 dp and
200% text it took 3 swipes.

## The design

**Where things live.** *Shop* is what to buy. *Meals* is food that exists or is about to. *Recipes* is what you could
make.

**Four amounts, four places.**

| Amount | Shown as | Where |
| --- | --- | --- |
| Planned | "Serves 4", "4 to buy" | The recipe, its row, On your list |
| Cooked | "4 made" | Asked once, when marked as cooked |
| Eaten | Ticked tub, "1 eaten" | The batch. Only Log adds to it |
| Frozen | Blue tub, "1 frozen" | The batch, and the Freezer |

Some given away is put right by hand, in the recipe's menu, and shows as "1 gone". Left is made, less all of these.
Each portion is drawn as a tub, always with the number in words beside it.

**One next step per screen.** The recipe's pinned bar changes with where it stands: Add to list, then On your list, then
Cook, then Log meal. Everything else is in the menu, as words.

**When it runs out.** At none left, the card loses Log meal and offers **New batch**. Only saying how many it made
starts a batch: on New batch, on Mark as cooked, or with a recipe's first log. The card goes the next day; the recipe's
page keeps New batch.

**Nutrition.** The things to check come first, and the common answers (a weight, which of two) are given in place. The
words the app uses for how complete a figure is do not change: Partial estimate, Estimated so far, About, Not known.
No targets, scores or streaks.

**Look.** The app's own colours, font, shapes and recipe art. One addition: a darker green (`#0F6E35`) for green words on
tinted panels, which brings them to 4.9:1 or better.

**Words.** Portions for food, Serves for a recipe. One arrow for back. Floating buttons say what they add.

### The smaller option

Keep two tabs. Replace the fork and snowflake with a named row at the top of Recipes, **Meal log · Freezer · 5
portions**, and add a batch card above Ready to cook. It is less work and fixes points 1 and 2. It is not my choice:
Recipes would then hold four jobs, and cooked food would still be two steps from where you look for it. Four tabs, with
the freezer on its own, is worse: the freezer is opened too rarely to earn one.

### Why a Meals tab again

Step Z took out a Meals tab on purpose, to have fewer ideas. That one had a week pager, meals planned but not on the
list, and a second way to put things on it. This one has none of them, and must not get them. A day for a
portion of one recipe, as the [addendum](addendum/README.md) has it, is a different thing: it is optional, is set from
the recipe, and shows in Meals only when the day comes. Since then the app gained
the freezer and the meal log, which ended up as icons on Recipes.

## What the prototype checks

`node docs/design/ux-revamp/prototype/tests/flows.js` passes: 15 click-through journeys, and 170 pictures (34 states at
390 dp light and dark, 320 dp, 360 dp at 130% text, 320 dp at 200%) with every button at least 48 dp, every word at
least 4.5:1 and nothing off the side. Text at 130% and 200% follows Android 14's own curve, checked against its
`FontScaleConverterFactory`.

## Limits

- It is a web page drawn to look like the app, not the app. Real layouts will differ by a few dp.
- Import review is a stand-in. That screen is not being redesigned.
- Rows such as Units or Edit recipe say "as in the app today" when tapped.
- "Fork" and "gear" findings come from sighted reading of pictures. Ask someone who does not know the app to find the
  freezer; that would settle it faster than any rating here.
