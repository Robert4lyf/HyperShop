# Plan

Nothing here has started. Each phase is its own pull request, can ship alone, and leaves the data as it is unless it
says otherwise. In order of what helps most for the least risk. The [addendum](addendum/README.md) puts nutrition from the
recipe's page before these, and eating days after phase 4.

| | What | Needs | Data change |
| --- | --- | --- | --- |
| 1 | **Three tabs.** Meals shows the log row, freezer row, ready to cook, on your list. Recipes loses its icons; menus and floating buttons get words | Your yes to three tabs | None |
| 2 | **A recipe is a page** with a pinned next step. Cooking gets an arrow back and a pinned Mark as cooked | 1 | None |
| 3 | **The log sheet.** Bottom sheet, wide button, message where you can see it, and the freezer tick on if you say so | 1 | None |
| 4 | **Portions left.** Batch card, how many it made, freeze from a batch, none left, New batch | #122 on `main` | #122's own, and perhaps one column: see below |
| 5 | **Nutrition page.** To check first, answers in place | #121 on `main` | None |
| 6 | **Settings as one list**, and the empty list's way to Meals | 1 | None |

Before phase 4, Meals has no "Ready to eat" card. It should not guess a count.

## With the two changes in progress

- **[#121](https://github.com/Robert4lyf/HyperShop/pull/121), ingredient coverage.** It changes `Nutrition.kt`,
  `NutritionText.kt` and `UsualFoods.kt`. Only phase 5 touches those. The design already has its "Which one?" choice and
  drained weights. Leave phase 5 until it is in.
- **[#122](https://github.com/Robert4lyf/HyperShop/pull/122), cooked batches.** Read at `bc1bee0`; not run here. The prototype follows it: one batch of a
  recipe at a time, the first log asks how many it made, nothing over what is left, deleting a meal gives the portion
  back, freezing takes from the batch, and only asking starts another. Two things for phase 4 to settle with it:
  - **Mark as cooked.** #122 says it starts nothing. Decision 3 would have it ask "Portions made" and start the batch
    there. That is a change to #122's rule, so it needs your yes. Without it, the card appears after the first log.
  - **"1 frozen" on the card.** #122 keeps one number, `gone`, for frozen and given away together. To say them apart needs
    one more column. Without it the card says "1 frozen or gone", and loses the blue tub.

## What must not change

- Adding, ticking and finishing: the same taps, offline, with the watch in step. No phase touches `:core`, the watch
  protocol or `garmin/`.
- Only "Log" logs a meal. A logged meal's figures stay as they were logged. Undo is whole or not at all.
- Meals has no week page to fill in and no second way onto the list. [Eating days](addendum/README.md), if they are built,
  are set from a recipe, only for portions it makes, and adding to the list never asks for them.
- The sync with Health Connect, the backup file and the import review.

## Easy to get wrong

- **The word "meals" is taken.** `Routes.MEALS` is the meal log today. Give the new tab another route.
- **The last tab is saved by name**, and an old value of `meals` opens the list. Save a new name for the new tab.
- **Each tab keeps its place**, and back goes sheet, page, tab, out. Widgets and the shortcut still open the list.
- **Nothing shows before start-up is ready.** The new tab waits like the others.
- **Recipe as a page, not a sheet**, needs its own route, and its message must show above its pinned bar.

## Checking each phase

- `tools/verify.sh` is green, and `JourneyTest` passes with the same or fewer taps for shopping.
- New journeys for the tasks in the audit's table, at 360 dp, and at 320 dp with 200% text.
- On the phone, by hand: back from every screen, rotate, leave and return, dark theme, TalkBack through Meals and Log,
  a shared recipe, the widget, and a watch tick with the app closed.
- An update over the current version, with a backup taken first: list, recipes, freezer and log are all still there.

## Done when

- [ ] You can find the freezer, the meal log and what is ready to cook without being told where
- [ ] Shopping takes no more taps than now
- [ ] After cooking, the app says how many portions there are, and the count is right the next day
- [ ] At none left there is no Log meal, and New batch is the only way to start again
- [ ] Logging says what it leaves, and its Undo is on screen
- [ ] No main feature is behind an unnamed icon
- [ ] At 320 dp with 200% text, no title or button is cut
- [ ] Back never loses your place or leaves the app early
- [ ] The watch, Health Connect, backup and import work as before
