# Stage 4F: cooked batches

1 January 2027. Branch `claude/optimistic-volta-k6y5q2`, from `main` at `546885f` (the merge of Stage 4C). Rules and limits:
`docs/design/meal-log.md`, "Batches". Android only. Not #121 (ingredient coverage), and nothing of it is touched.

## What was wrong

"Log meal" on a saved recipe's page logged a portion of the *recipe*. Each review has its own id, on purpose, and nothing
said which cooking it was of, so a recipe that serves four could be logged for ever. Reproduced on `546885f` through the
app's own shell before any change: `aRecipeThatServesFourIsNotEatenFiveTimes`, "expected:<4> but was:<5>".

## What changed

A portion of a saved recipe is now a portion of a batch: one cooking of it, which made so many and is eaten once. The
first review says how many were made (asked where the recipe doesn't say); after it "3 of 4 left"; at 0 only "Start new
batch" goes further. The cap is in the store, in the transaction that writes.

| Asked for | Held by |
|---|---|
| 4, 3, 2, 1, 0 on the recipe's page, a restart in between; the fifth refused; a new batch only when asked | `fourThreeTwoOneNoneAndAnotherOnlyWhenAsked`, `fourPortionsAreEatenOnFourDaysAndTheFifthIsRefused` |
| No batch from looking, shopping, planning, cooking or freezing; none ended by a date | `onlyAskingBeginsABatch` |
| Fractions, typed amounts | `partsOfAPortionAddUpExactly`, `partOfAPortionLeftIsAllThereIsToHave` |
| Unknown yield is asked | `whatItMadeIsAskedWhenTheRecipeDoesNotSay`, `whatIsOfferedIsTheRecipesYieldOrWhatItWasLastShoppedFor` |
| Edit, delete, and their Undo, held to the batch | `changingAMealTakesMoreOnlyWhileThereIsMoreAndGivesBackTheRest`, `aDeletedMealIsLeftOfItsBatchAgainAndComesBackOnlyWhileThereIsRoom`, `undoOfAMealGivesItBackAndTakesAwayABatchItBeganOnlyIfNothingElseDid` |
| Double tap, retry, stale and simultaneous reviews | `theSameRequestIsOneMealOfOneBatchHoweverOftenItIsSent`, `reviewsOpenAtOnceOfTheSameBatchAreNotAllLogged`, `aReviewOfABatchThatHasChangedSinceIsNotLoggedAndChangesNothing`, `manyThingsAtOnceNeverTakeMoreThanThereIs`, `aBatchThatRanOutBehindAnOpenReviewIsNotLogged` |
| Rotation and process death | `aNewBatchBeingSaidOutlivesARestartAndIsBegunOnce` |
| The recipe changed since; two recipes, two batches | `aBatchHoldsWhatItHeldWhateverBecomesOfTheRecipe`, `aRecipeCorrectedSinceIsOnlyGoneByWhenTicked`, `twoRecipesAndTwoBatchesAreEachTheirOwn`, `aMealOfAFinishedBatchGoesBackToItAndNeverToTheOneAfter` |
| "+", this week's meals and the cooking view are held to it too | `theMealLogsOwnWaysInAreHeldToTheSameBatch`, `cookedForMoreItOffersThatManyAndIsTheSameBatchOnTheRecipesPage` |
| What was logged before is left alone | `mealsFromBeforeBatchesStayAsTheyAreAndHowMuchIsLeftIsAsked`, `whatWasLoggedBeforeBatchesIsLeftAloneAndHowMuchIsLeftIsAsked` |
| The freezer: no portion in two places; unchanged without a batch | `portionsFrozenFromABatchLeaveItAndAreNotThereTwice`, `undoOfFreezingGivesTheBatchBackOnlyWhatComesOut`, `whatIsFrozenFromNoBatchIsAsItAlwaysWasAndIsRememberedWhenOneIsBegun`, `whatIsFrozenFromTheBatchLeavesItUnlessTheTickIsTakenOff` |
| Backup: round trip, older file, 23 bad files refused with nothing written | `CookedBatchStoreTest` (4), `MealLogBackupFileTest` |
| Health Connect: same ids, versions and figures; nothing sent for a batch or for what was logged before | `aBatchIsNothingToHealthConnectAndAMealOfOneIsTheSameRecordAsEver`; `HealthShare*Test` |
| 320 dp wide with text at 200% | `onASmallScreenWithLargeTextEverythingAboutABatchCanBeReached` |

Each rule was checked to have teeth by breaking it on purpose: no cap in `log`, in `edit`, in `restore`; the batch left
out of what a review is compared by; a begun batch kept after its Undo; deleted meals still counted; freezing without
taking from the batch; today's recipe for the batch's figures; an overeaten batch let into a restore. Nine of nine failed
a test, and the code was put back.

## Schema and backup

- **v24 to v25, additive**: a table `CookedBatch` and a nullable column `MealLog.batchId`. No row is changed, no batch is
  made for what is there.
- **Backup**: a new list, `cookedBatches`. An older file restores with none. A file from this version read by an older app
  loses its batches and keeps its meals (unknown keys are ignored there). The installed app cannot be put back to v24.

## The gate

`HYPERSHOP_SKIP_WATCH=1 tools/verify.sh`: all checks passed. ktlint from scratch; 1,844 JVM tests, none failed, 3 skipped
(`:claude`, which need a live key): `:core` 520, `:extract` 69, `:claude` 50, `:data` 363, `:app` 842; debug, test and
release builds; the merged manifest (no new permission or exported activity); the food table, the catalogue, the golden
data and the protocol unchanged.

New here: 48 tests (`CookedBatchTest` 7, `CookedBatchStoreTest` 27, `MigrationTest` +1, `CookedBatchJourneyTest` 13).
Older tests changed because what they say has changed: a recipe's meal now begins or belongs to a batch, its message ends
"2½ of 4 left", and a restore of a deleted meal answers with a reason. An earlier run of the gate failed on one test that
lists the migrations by hand (`NutritionUsualStoreTest`); the new one was added to its list.

## Not done

- Not run on a phone. Everything here is the JVM: Robolectric, the app's own shell, a real SQLite.
- No GitHub Actions run, on purpose. The watch app is untouched; its strict compile was skipped.
- Limits by design: KNOWN_ISSUES 92.
