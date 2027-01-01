# Stage 4B: the meal log

1 January 2027. Branch `claude/jolly-euler-tymog6`, from `main` at `d775437` (the merge of #118). Design, flows and
invariants: `docs/design/meal-log.md`. Two commits, `[4B-1]` (what a logged meal is and where it is kept) and `[4B-2]`
(the screens). Android only.

## What was built

| Where | What |
|---|---|
| A recipe's page, the end of the cooking view, a freezer line | "Log meal": a review of when, how many portions (½, 1, 1½, 2, or an exact fraction up to 20) and what will be logged; then "Log", with Undo |
| Recipes tab, the knife and fork beside the freezer | Meal log: one day at a time, "Logged" figures for energy, protein, carbohydrate, fat and fibre, and the day's meals; back, forward (never past today) or a date picked |
| Meal log, "+" | This week's planned meals, what is in the freezer, a saved recipe by name, or "Something else" (a name; any of five figures, none needed) |
| A logged meal | Opens to change when and how many portions (and what was typed), or to delete it, with Undo |

Not built, on purpose: Health Connect, BangGym, the watch, targets, a week view, favourites. No permission,
dependency, version or network call was added. The shopping parser, the catalogue, the list's model, `garmin/`,
`WatchProtocol.kt` and `.github/` are untouched. No paid API call was made and no CI was started.

## The rules, and where each is held

| Rule | Held by |
|---|---|
| Only "Log" logs | `MealLogStoreTest.buyingPlanningCookingAndFreezingLogNothing`; `MealLogJourneyTest.theCookingViewLogsAMealOnlyWhenAsked` |
| Logging changes nothing else (list, ticks, revs, plan, cooked, ready, freezer) | `loggingAMealChangesNothingElse`; the first and last journeys compare everything before and after |
| A planned meal is not a log, and stays planned and uncooked when eaten | `loggingAMealChangesNothingElse` |
| One request, one meal; the same recipe twice is two | `theSameRecipeTwiceIsTwoMealsAndTheSameRequestTwiceIsOne`, `manyAtOnceWriteEachMealOnce` (12 at once), the double tap in the first journey, `aReviewLeftOpenAcrossARestartStillLogsOnce` |
| A snapshot is never worked out again | `aLoggedMealKeepsItsFiguresWhateverBecomesOfTheRecipe` (portions corrected, saved again, deleted) |
| A meal is of what its review showed | `aMealIsOfWhatItsReviewShowed`; `aRecipeChangedBehindAnOpenReviewIsNotLoggedAsItWas` |
| Changing portions is arithmetic; edits are of the version shown | `changingThePortionsIsMoreOfTheSameFiguresAndNothingIsWorkedOutAgain` |
| Unknown is never nought; no portions, no guess | `aRecipeThatDoesNotSayItsPortionsIsLoggedAsNotKnownNotGuessed`, `somethingElseIsANameAndWhatYouKnowOfItWhichMayBeNothing`, `MealLogTest.aTrueNoughtIsNotTheSameAsNothingLoggedOrNothingKnown` |
| A frozen portion is its batch; an old batch is not known unless asked | `aFrozenPortionIsTheBatchItCameFromNotTheRecipeAsItIsNow`, `whatWasFrozenBeforeBatchesWereKeptIsNotKnownUnlessYouSayToUseTheRecipe`, the freezer journey |
| Portions leave the freezer with a meal only when ticked, all or nothing, and come back with Undo | `portionsLeaveTheFreezerWithAMealOnlyWhenTheReviewSaysSoAndAllOrNothing` |
| Midnight, another zone, both clock changes, a backdated meal | `MealLogTest` (4), `aDayIsTheLocalDayEatenOnEarliestFirst`, `theNightTheClocksChangeKeepsEachMealOnItsDay`, the backdated meal in the first journey |
| A day is "Logged", partial and not known said so, nothing logged is not 0 | `MealLogScreenTest` (6 of its 22) |
| v22 → v23 keeps every row; v1 reaches v23 | `schemaTwentyTwoBecomesTwentyThreeWithEveryRowAsItWasAndNothingLogged`, `MigrationTest.aV1InstallReachesTheMealLogWithEveryMigrationInOrder` |
| Backup: round trip, older file, restored twice, 41 bad files refused with nothing written | `MealLogStoreTest` (2), `MealLogBackupFileTest` (2, through `BackupManager`) |

Two of these rules were checked to have teeth by breaking them on purpose (the stale check removed; an old batch
valued by today's recipe unasked): three tests failed, and the code was put back.

## Decisions worth a look

- **The freezer tick is off each time.** Logging from the freezer does not take a portion out unless "Take N out of
  the freezer" is ticked in the review. On would be one tap fewer most days and a wrong count the day the portion was
  already taken out to thaw. It is one constant to flip.
- **Everything in the freezer today logs as "not known"** unless "Use the recipe as saved today" is ticked on that
  meal. Nobody recorded what those batches held. It mends itself as the freezer turns over.
- **More of the same recipe frozen on the same day joins its line only if the figures are the same.** A recipe
  corrected between two batches makes two lines. That is the one change to how the freezer behaves.
- **Nothing is snapshotted at "Mark as cooked"**, which the earlier sketch proposed: cooking is not eating, and the
  snapshot is taken when a meal is logged or a batch frozen.
- **A deleted meal keeps its row.** Its id can never be logged again, and a later Health Connect sync can be told.
- **The day is midnight to midnight.**

## What was run

`HYPERSHOP_SKIP_WATCH=1 tools/verify.sh`, whole, once, on the finished tree: **all checks passed**.

| Step | Result |
|---|---|
| ktlint, from scratch | clean |
| `:core:test` | 474 tests, 0 failed (16 new) |
| `:extract:test` | 69, 0 failed |
| `:claude:test` | 50, 0 failed, 3 skipped (they need a key; none is here, and no paid call was made) |
| `:data:testDebugUnitTest` | 246, 0 failed (25 new) |
| `:app:testDebugUnitTest` | 784, 0 failed (29 new) |
| `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease` | built |
| Release guards, catalogue, nutrition reference, merged manifest (debug and release), secrets scan, main-thread collectors, golden checksum, protocol parity, sync model | passed |
| Watch compile | skipped (`HYPERSHOP_SKIP_WATCH=1`) |

**1,623 tests in all, 0 failed, 3 skipped**: the 1,553 there were and 70 new. Before the screens were written, every
test there was also passed on the data changes alone (1,594 then).

What the gate ran on is what is committed, less this report and two re-recorded screenshots that have nothing to do
with the change (`item-summary-light.png`, `recipe-dice-*.png`), which were put back and not committed, as before.
`[4B-1]` is the `:core` and `:data` part of that tree; it was not put through the whole gate on its own.

Existing tests changed: the migration lists of `MigrationTest` and `NutritionUsualStoreTest` gained `MIGRATION_22_23`
(a Room builder needs every step to the current version). No other existing test was touched.

Maven Central was asked through Google's mirror first, by a Gradle init script outside the repository (KNOWN_ISSUES
77): the same artifacts, no version changed, nothing committed.

## What was not verified

- **No phone.** Robolectric on the JVM only. Not seen: TalkBack, a real keyboard over the review, rotation, a real
  process death (saved state was torn down and restored by Compose's own tester, and the app was started again over
  the same database), a device's dark theme. Sizes were 360 × 740 dp, and 320 × 568 dp at 200% text.
- **Instrumented tests** were built, not run. **CI** did not run, as asked.
- **The time fields** are opened and confirmed by the tests, not typed into.
- A real upgrade of an installed app from v22, and a real backup from the released build: both were tested on files
  the tests make from the exported schemas.
- Whether two taps are few enough. That is yours to say.

## Screenshots

`docs/screenshots/`: `meal-log-light.png`, `meal-log-dark.png`, `meal-log-small-large-text-dark.png` (320 dp, 200%),
`meal-log-picker-light.png`, `meal-log-journey-light.png` (the real app after a meal is logged),
`log-meal-light.png`, `log-meal-recipe-light.png` (over the recipe's page, in the app), `log-meal-frozen-light.png`,
`log-meal-other-light.png`, `log-meal-small-large-text.png` (320 dp, 200%), `freezer-log-meal-light.png`.

Changed because a button or an icon was added to them: the Recipes tab (the knife and fork), a recipe's page and the
cooking view ("Log meal"), the freezer ("Log meal" on each line).

## Limits

KNOWN_ISSUES 78 to 80, and "Limits" in `docs/design/meal-log.md`.
