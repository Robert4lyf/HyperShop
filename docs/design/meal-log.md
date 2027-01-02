# The meal log (Stage 4B)

Saying what you ate, from the recipes, the week's meals and the freezer you already have, in two taps. A record of
meals logged, with what is known of them. Not a calorie diary: no targets, no "day complete", no advice.

Android only. Nothing of the watch, the protocol, Health Connect, BangGym or any network call. Built on Stage 4A
(`docs/design/nutrition.md`), which is unchanged.

## What was there to build on

| Existing | What it is | What 4B does with it |
|---|---|---|
| Recipes tab, a recipe's page, the cooking view | `RecipesRoute`, `CookingView` | "Log meal" on the page and at the end of the cooking view |
| The week's meals | `PlannedMeal`, no screen of its own since Step Z | Offered first in the log's picker ("This week") |
| "Ready to cook", "Mark as cooked" | `RecipeNote.readySince`, `lastCookedAt` | Nothing. Cooked is not eaten |
| The freezer | `FreezerEntry`: portions of one thing frozen on one day | "Log meal" on a line; a new batch keeps what a portion held |
| A recipe's estimate | `NutritionCalculator`, worked out and never kept | Read once when a meal is logged, and frozen into it |

## Flows

**Log a meal** (the one way a meal is written):

1. "Log meal" on a recipe's page, at the end of the cooking view, on a freezer line, or "+" on the Meal log
   (this week's meals, the freezer, saved recipes by name, or "Something else").
2. The review: for a recipe, of which batch ("Batches", below); when (today and now, each changeable; never a time still to come, to the minute: "That time hasn't
   come yet." and no "Log"), how many portions (½, 1, 1½, 2, or "Other":
   "1.25", "3/4", "1 1/2"; more than none, at most 20), and what will be logged, in the card's own words ("About 476
   kcal · 37 g protein", "Partial estimate: …", "Nutrition not known: portions not set").
3. "Log". One meal is written. A message with Undo.

**Meal log** (the knife and fork on the Recipes tab, beside the freezer): one day at a time, today first, back a day
and forward, or a date picked. "Logged" with energy, protein, carbohydrate, fat and fibre over the meals logged that
day, then the meals, earliest first. A meal opens to change when, how many portions (and for something typed its name
and figures) or to delete it, with Undo.

**Something else**: a name, and any of the five figures you know for a portion. None is needed. An empty field is not
known; a typed 0 is nought.

**From the freezer**: the review says which batch ("Frozen 4 Dec") and has one tick, off each time: "Take 1 out of the
freezer", offered only for whole portions that are there. Unticked, the freezer is not touched. Ticked, the meal and
the portions leaving are one transaction, and exactly as many leave as were eaten. Undo puts both back, or neither:
if the meal was changed since, the line is another line now, it has no room, or a backup was restored in between,
nothing is undone and it says which ("Not undone: no room on that freezer line").

## Batches (Stage 4F)

What a recipe serves is not a stock of it: it can be cooked again for ever. Until 4F nothing said how much of one
cooking was left, so a recipe that serves four could be logged any number of times. Now a portion of a saved recipe is
a portion of a **batch**: one cooking of it, which made so many and is eaten once.

- **The first meal** of a recipe with no batch asks "Portions made" in the review, starting at what the recipe makes
  (its portions for nutrition, else its servings), scaled to what the cooking view is set to or what it was last put on
  the list for (within 14 days). Where the recipe doesn't say, the field is empty and "Log" waits. "Log" writes the
  batch and the meal together. "Left now" is asked as well where it may not be all of it: portions were logged before
  there were batches, or frozen in the last few days.
- **After that** the review and the recipe's page say "3 of 4 left". A choice over what is left is disabled, typed ones
  too; a part left over has a choice of its own. At 0 nothing can be logged but "Start new batch".
- **"Start new batch"** is the only way to another, in the review (begun by its "Log") or from "3 of 4 left" on the
  recipe's page (begun by "Start"), where "Portions left" can also be put right. That logs nothing: some was given away.
- **Everywhere the same batch**: the recipe's page, the cooking view, "+" with this week's meals or a saved recipe.

Rules:

1. **Only asking begins a batch.** Opening a page or the review, shopping, planning, "ready to cook", "Mark as cooked"
   and freezing begin none. No date, edit or count ends or refills one.
2. **What is left is worked out**: what it made, less what went another way (`gone`), less the meals of it that are not
   deleted. Never stored, so a delete or a smaller portion gives back by itself. All exact fractions.
3. **The cap is in the store**, in the transaction that writes: `log`, `edit` (only the increase), `restore`. A review is
   of the batch it showed, with as much left (`isWhatWasShown`), so of two open on the last portion one is logged and
   the other says "That has changed since. Look again." An Undo of a delete that no longer fits changes nothing and says
   "Not undone: not enough left in that batch".
4. **A batch is what was cooked.** `made` never changes, and a portion holds what it held when the batch was begun: a
   recipe corrected, rescaled or planned for more since changes neither. The review offers "Use the recipe as saved
   today" where the two differ. Portions made count portions; they don't rescale the figures, which are the recipe's.
5. **A meal keeps its batch.** An older batch with some left is no longer offered once another is begun, and still
   holds its own meals to what it made.
6. **Undo of the meal that began a batch** takes the batch too, if nothing else has been had from it or said of it.

**The freezer.** "Put in the freezer" on a recipe with a batch has "From the batch · 3 of 4 left", ticked: the portions
leave the batch and go in the freezer in one transaction, with the batch's figures (`CookedBatches.freeze`). Each such
move is a line of its own that says which batch it is of (`FreezerEntry.batchId`): nothing joins it, not another batch of
the same recipe on the same day with the same figures, nor portions put in on their own. Unticked, or with no batch, the
freezer is as it was. What is eaten from the freezer is the freezer's and never the batch's. The line's own "+" and a line
edited by hand are corrections of the freezer and never touch a batch.

Undo of a move goes by a receipt (`FreezerReceipt`: the line, its batch's row and the log's epoch, as the move left them),
whole or not at all: eaten from, changed, taken back already, the batch said to have more or less, or a backup restored
since, and nothing moves and it says which. A line of a batch is put back (Undo of taking it out, or of a meal from it)
only while its batch is as it was then, so no portion is in the batch and the freezer both. A batch with a line in the
freezer is not undone. "Frozen lately" counts only what went in on its own after the batch was begun; which came first is
kept in order by the app, not left to the clock.

**Before batches.** What was logged before v25 is of no batch and stays so: not counted, not guessed at, not capped.

## What is kept

Schema v25, additive: a table `CookedBatch` (`id`, `libraryKey`, `number`, `made`, `gone`, `snapshot`, `startedAt`; one
`number` per recipe, the highest is the one there is) and two nullable columns, `MealLog.batchId` and
`FreezerEntry.batchId`. No row is changed.

Schema v23, additive: a table `MealLog` and a nullable column `FreezerEntry.batch`. No existing column, row or meaning
changes.

`MealLog`: `id` (a UUID the screen makes once), `kind` (RECIPE, FROZEN, OTHER), `name` (as it was called then),
`day` + `minute` + `offsetSeconds` + `zone` (`EatenAt`), `portions` (an exact fraction, "3/2"), `snapshot`
(`MealSnapshot` JSON), `libraryKey` (which recipe; followed nowhere), `version`, `createdAt`, `updatedAt`,
`deletedAt`.

`MealSnapshot`, what **one portion** held: for each of the five nutrients an amount (a decimal to four places) or
nothing, its `Coverage` as Stage 4A had it (complete, so far, partial, none), and whether it is only a trace; where it
came from (`RECIPE`, `BATCH`, `TYPED`, `NONE`), why nothing is known where that is so, the recipe's hash, the food
table's version, the portions the batch was divided by and who said so, when it was taken, and `calc`, the version of
these rules.

## Invariants

1. **Only "Log" logs.** `MealLog.log` is the only insert. Buying, planning, "ready to cook", "Mark as cooked",
   freezing, and taking a portion out of the freezer write no meal
   (`MealLogStoreTest.buyingPlanningCookingAndFreezingLogNothing`).
2. **Logging changes nothing else.** Not the list, a tick, a rev, the plan, `cookedAt`, "ready to cook", or the
   freezer (`loggingAMealChangesNothingElse`). The one exception is the freezer tick above, shown in the review.
3. **One request, one meal.** The id is made when the review opens and kept across a rotation and a restart. The same
   id again (a second tap, a retry, the screen made again) writes nothing. The same recipe twice in a day is two
   reviews, two ids and two meals, on purpose. A deleted meal keeps its row, so its id is never logged again.
4. **A snapshot is taken once and never worked out again.** Editing the recipe, correcting an ingredient, something
   remembered since, a new food table, deleting the recipe or importing it again change no logged meal.
5. **Changing the portions is arithmetic.** What was eaten is one portion's figures times the portions, exactly. An edit
   changes the portions, the time, or (something typed only) its name and typed figures. Nothing is re-estimated.
6. **Unknown is never nought.** A recipe with no portions set has no portion to log: the meal is logged with nothing
   known, and says why. Nothing is divided by a guess. A partial estimate is logged partial and stays so.
7. **A frozen portion is the batch it came from.** A batch frozen from now on keeps a snapshot of a portion as the
   recipe stood that day (`FreezerEntry.batch`); more of the same recipe with other figures is another line. What was
   frozen before v23 has none: it is logged as not known, or, only if you tick "Use the recipe as saved today", with
   today's figures, recorded as `RECIPE`, never as the batch's.
8. **A meal is of the very thing its review showed.** `log` reads it again in its transaction and compares all of it
   (`MealPreview.isWhatWasShown`): the kind of meal, its name, its recipe, its figures, and for a freezer line the
   line itself (id, recipe, name, day and its batch record, which has the moment it was taken) and, when portions
   leave it, how many were on it. Anything else, and nothing is written: "That has changed since. Look again." An
   edit or a delete is of the `version` the screen showed, and a meal's open page is of the version it opened on:
   changed anywhere else, it closes and says so.
   **Everything is checked before anything is written.** In `log` and in `undo` the last check comes before the first
   write, so a refusal changes nothing, the freezer included.
9. **The day is the local day it was eaten on.** Kept as the wall clock's day and minute, the zone and its offset then.
   A phone in another zone later moves no meal. A time the clocks skipped is the time they showed instead, and the
   review shows that time, not the one typed; one they showed twice is the first when chosen, is the moment it is when
   it is now, and says which ("01:30 (UTC)"). A time not changed is kept as it was. Midnight starts the next day.
10. **A day's figures are of what was logged.** "Logged", never "total". A nutrient with a meal missing from it or
    short in it says "partial"; with no figure at all, "not known". A day with no meals says "Nothing logged", never 0.

## No double counting

A portion is counted when it is logged as eaten, and at no other time. Cooking four portions, eating one and freezing
three is one meal logged now and three later, each from the freezer line when it is eaten: freezing counts nothing and
taking out counts nothing. Two logs of the same thing on one day are two rows on that day's list, each with its time
and where it came from, and either can be deleted. Later, Health Connect gets one record per row, by the row's id.

## Backup

`BackupData.mealLog` (deleted rows included) and `FreezerEntry.batch`. A file is refused whole, before a row is
written, if any meal does not read back, has an id that is not one or is there twice, a day, minute, offset, zone,
portions or snapshot that cannot be, figures from a source its kind cannot have, or times out of order; or a batch
that is not one. Since v25 also `cookedBatches` and a meal's `batchId`: refused if a batch has numbers that cannot be,
is there twice, or was eaten more than it made, or a meal or a freezer line is of a batch that is not there or is another
recipe's, or a line doesn't hold what that batch's portions hold. An
older file has none, and restores with none. An older file has neither and restores with nothing logged and no batch figures. A restore replaces
the log, as it does everything else, so the same file twice is the same rows, under the same ids and versions.

## For Health Connect later (not built)

A meal's `id` is a stable `clientRecordId`, its `version` a `clientRecordVersion`; `deletedAt` says which records to
delete; `EatenAt.instant` and `offsetSeconds` are a record's time and zone offset. A nutrient that is not complete
would be left out of a record, not written as 0. No permission, dependency or code for it is here.

## Limits

- The figures are Stage 4A's estimate of the ingredients, with its limits. Nothing is weighed.
- A portion is the recipe's portion. Eating "a bit more than one" is typed as a fraction.
- No favourites or history for "Something else": it is typed each time.
- A day is midnight to midnight. A meal at 00:30 is the new day's.
- One day at a time: no week view, no averages, no targets.
- What was already in the freezer has no batch figures until it is eaten and replaced.
- On the night the clocks go back, the second of the two 01:30s can be logged as it happens, not chosen afterwards.
- Portions put in the freezer by its own "+", or with the batch's tick off, can be counted in both: say what is left.
- What is left of a batch is not thrown away for you: it stays until it is eaten, put right or another is begun.
- A review of a recipe renamed meanwhile is refused and has to be opened again. It is strict on purpose.
