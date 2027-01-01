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
2. The review: when (today and now, each changeable; never a time still to come, to the minute: "That time hasn't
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

## What is kept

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
that is not one. An older file has neither and restores with nothing logged and no batch figures. A restore replaces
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
- A review of a recipe renamed meanwhile is refused and has to be opened again. It is strict on purpose.
