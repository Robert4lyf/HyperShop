# Stage 4B: the meal log

1 January 2027. Branch `claude/jolly-euler-tymog6`, from `main` at `d775437` (the merge of #118). Design, flows and
invariants: `docs/design/meal-log.md`. Three commits: `[4B-1]` (what a logged meal is and where it is kept), `[4B-2]`
(the screens, `36fde40`), and `[4B-3]`, the fixes to what an independent review of `36fde40` found ("The review of
36fde40", below). Where they differ, what is said here is of the third. Android only.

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
| A meal is of the very thing its review showed | `aMealIsOfWhatItsReviewShowed`; `aRecipeChangedBehindAnOpenReviewIsNotLoggedAsItWas`; `MealLogReviewTest` (2) |
| Changing portions is arithmetic; edits are of the version shown | `changingThePortionsIsMoreOfTheSameFiguresAndNothingIsWorkedOutAgain` |
| Unknown is never nought; no portions, no guess | `aRecipeThatDoesNotSayItsPortionsIsLoggedAsNotKnownNotGuessed`, `somethingElseIsANameAndWhatYouKnowOfItWhichMayBeNothing`, `MealLogTest.aTrueNoughtIsNotTheSameAsNothingLoggedOrNothingKnown` |
| A frozen portion is its batch; an old batch is not known unless asked | `aFrozenPortionIsTheBatchItCameFromNotTheRecipeAsItIsNow`, `whatWasFrozenBeforeBatchesWereKeptIsNotKnownUnlessYouSayToUseTheRecipe`, the freezer journey |
| Portions leave the freezer with a meal only when ticked, all or nothing, and come back with Undo | `portionsLeaveTheFreezerWithAMealOnlyWhenTheReviewSaysSoAndAllOrNothing` |
| Midnight, another zone, both clock changes, a backdated meal | `MealLogTest` (4), `aDayIsTheLocalDayEatenOnEarliestFirst`, `theNightTheClocksChangeKeepsEachMealOnItsDay`, the backdated meal in the first journey |
| A day is "Logged", partial and not known said so, nothing logged is not 0 | `MealLogScreenTest` (6 of its 22) |
| v22 → v23 keeps every row; v1 reaches v23 | `schemaTwentyTwoBecomesTwentyThreeWithEveryRowAsItWasAndNothingLogged`, `MigrationTest.aV1InstallReachesTheMealLogWithEveryMigrationInOrder` |
| Backup: round trip, older file, restored twice, 41 bad files refused with nothing written | `MealLogStoreTest` (2), `MealLogBackupFileTest` (2, through `BackupManager`) |

With the review's three screen fixes taken out again on purpose (the page following the live meal, "Log" allowed at
a time to come, an unchanged time worked out afresh), four of the new screen tests fail; they were put back.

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

## The review of 36fde40

Five findings, all real. Each was reproduced by a test that failed on `36fde40` before anything was changed.

| Found | Reproduced by | Fixed by |
|---|---|---|
| (1) `log` took portions out of the freezer, then could still refuse the meal; the refusal committed the missing portions. `takeOut` was any number up to the stock | `aLogThatIsNotWrittenLeavesTheFreezerExactlyAsItWas` (half a portion "took out" one and logged), `portionsLeaveOnlyTheStockTheReviewShowed` | Every check before the first write, the row's own soundness included. Portions leave only as the whole portions eaten, and only from the stock the review showed. Past the last check there are two writes and no refusal |
| (5) The stale check compared figures only: another freezer line under the same id (after a restore), another batch with the same figures, or a renamed recipe was logged under the old review | `anotherLineUnderTheSameIdIsNotLoggedAsTheOneReviewed`, `aRecipeRenamedOrReplacedBehindTheReviewIsNotLoggedUnderTheOldReview` | The request carries everything the review showed and `log` compares all of it (`MealPreview.isWhatWasShown`): kind, name, recipe, figures, and the freezer line by id, recipe, name, day and batch record |
| (2) Undo deleted the meal, then silently failed to return the portion when the line was full, and returned it to whatever row had the id | `undoWithNoRoomInTheFreezerUndoesNothing`, `undoPutsPortionsBackOnlyOnTheLineTheyLeft`, `undoAfterARestoreUndoesNothing`, `undoBringsBackTheLastPortionAsTheLineItWasAndKeepsWhatElseChanged` | `undo` answers an `UndoResult`, checks everything first, and either does both halves or neither: the meal changed, the line is another line or batch, no room, or a restore since (the list's epoch). The message says which. Asked twice, done once; four at once with four stock changes end right (`manyUndosAndStockChangesAtOnceEndWholeEitherWay`) |
| (3) A meal's open page found the live meal each time it was drawn, while its fields stayed as first filled: Save or Delete named the newer version with the old fields | `MealLogScreenTest.aPageOpenOnAMealThatChangesElsewhereClosesAndIsNeverSavedOverTheChange` (fails with the fix taken out); through the app and the store, `MealLogJourneyTest.aMealsPageOpenWhileTheMealChangesBehindItIsNeverSavedOverTheChange` | The page holds the id and the version it opened on. Another version: it closes and says "That has changed since. Look again." The store refuses the old version too, whoever asks |
| (4) A time up to 36 hours ahead was accepted, and the day picker only stopped at today | `nothingIsEatenAtATimeStillToCome` (a minute ahead was logged), `MealLogScreenTest.aTimeStillToComeIsSaidAndCannotBeLogged`, `MealLogJourneyTest.aTimeLaterTodayIsNotLoggedFromTheApp` | Refused to the minute in the store; in the review, "That time hasn't come yet." and no "Log". A logged meal's own time always stands; a time it is moved to must have come |

Also asked for, and checked:

- **The time shown is the time logged.** A skipped 01:30 is shown as the 02:30 it is logged as
  (`onTheNightTheClocksGoForwardTheTimeShownIsTheTimeLogged`). In the hour that comes twice, now is logged as the
  moment it is and says which (`…NowIsTheSecondOfTwo…`: before, it was logged an hour early), a time chosen is the
  first and says so, and a meal at the second keeps it when only its portions change, in the store and through its
  page. A backdated day with a late time is fine.
- **An old batch valued by today's recipe says what it is.** Under the tick: "An estimate from the recipe as it is
  today. Not what this batch held." On the logged meal: "From the freezer · by the recipe as it was when logged, not
  the batch's own figures". Its provenance (`RECIPE`, never `BATCH`) survives an edit, a corrected recipe and the
  recipe's deletion, and the next meal from the same line does not inherit the choice
  (`anOldBatchValuedByTodaysRecipeSaysSoAndStaysSoForGood`).
- **The freezer tick stays off each time**, as decided.

The time is now typed into two fields of the app's own (hour, minute) in place of Material's `TimeInput`, so that the
tests can type a time; nothing else about the review's layout changed.

Changed expectations in the earlier tests, each because a rule got stricter: a meal "later today" is refused where it
was logged; `takeOut` other than the portions eaten is refused, where it was "stale"; requests carry the whole review.

## What was run

`HYPERSHOP_SKIP_WATCH=1 tools/verify.sh`, whole, on the finished tree of `[4B-3]`: **all checks passed**.

| Step | Result |
|---|---|
| ktlint, from scratch | clean |
| `:core:test` | 474 tests, 0 failed |
| `:extract:test` | 69, 0 failed |
| `:claude:test` | 50, 0 failed, 3 skipped (they need a key; none is here, and no paid call was made) |
| `:data:testDebugUnitTest` | 258, 0 failed (12 new with the review) |
| `:app:testDebugUnitTest` | 794, 0 failed (10 new with the review) |
| `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease` | built |
| Release guards, catalogue, nutrition reference, merged manifest (debug and release), secrets scan, main-thread collectors, golden checksum, protocol parity, sync model | passed |
| Watch compile | skipped (`HYPERSHOP_SKIP_WATCH=1`) |

**1,645 tests in all, 0 failed, 3 skipped**: the 1,553 there were before Stage 4B, 70 new with `36fde40` and 22 more with its review.

**That was the second whole run.** The first failed in one test, which is not hidden here:
`MealLogJourneyTest.aFrozenPortionIsLoggedFromItsBatchAndLeavesTheFreezerOnlyWhenTicked`, at the step where "Undo" is
tapped on a meal logged with a freezer portion: the meal and the portion were not back within 10 seconds. It is a
test from `36fde40`, on a path the review changed. It then passed in the whole app suite run straight after, in 240
runs of the journeys alone (all eight, thirty times in one JVM), and in the second whole gate. A probe ruled out the
message timing out (it never does under the test runner). The cause was not found. Between the two gate runs only that
test changed: it reads the freezer's table directly instead of subscribing to it for each look, and reports what
was in the log, the freezer and on the screen if it happens again. No product code changed between them. KNOWN_ISSUES
82. The store's own Undo tests, five of them and one with eight Undos and stock changes at once, have never failed.

What the gate ran on is what is committed, less this report and re-recorded screenshots that have nothing to do with
the change, which were put back and not committed, as before. `[4B-1]` and `[4B-2]` were gated together as `36fde40`
(1,623 tests then); `[4B-1]` was not put through the whole gate on its own.

Existing tests changed: the migration lists of `MigrationTest` and `NutritionUsualStoreTest` gained `MIGRATION_22_23`
(a Room builder needs every step to the current version). No other test from before Stage 4B was touched.

Maven Central was asked through Google's mirror first, by a Gradle init script outside the repository (KNOWN_ISSUES
77): the same artifacts, no version changed, nothing committed.

## What was not verified

- **No phone.** Robolectric on the JVM only. Not seen: TalkBack, a real keyboard over the review, rotation, a real
  process death (saved state was torn down and restored by Compose's own tester, and the app was started again over
  the same database), a device's dark theme. Sizes were 360 × 740 dp, and 320 × 568 dp at 200% text.
- **Instrumented tests** were built, not run. **CI** did not run, as asked.
- **A write failing half-way.** After the last check `log` and `undo` make two writes each with nothing that can
  refuse between them; only the database itself failing could stop the second, which throws and rolls back the
  first. That path is not tested.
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

KNOWN_ISSUES 78 to 81, and "Limits" in `docs/design/meal-log.md`.
