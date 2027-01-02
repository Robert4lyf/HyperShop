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
| The freezer: no portion in two places; unchanged without a batch | `portionsFrozenFromABatchLeaveItAndAreNotThereTwice`, `undoOfFreezingPutsThemBackOnceAndOnlyWhileAllIsAsItLeftIt`, `whatIsFrozenFromNoBatchIsAsItAlwaysWasAndIsRememberedWhenOneIsBegun`, `whatIsFrozenFromTheBatchLeavesItUnlessTheTickIsTakenOff` |
| Backup: round trip, older file, 31 bad files refused with nothing written | `CookedBatchStoreTest` (4), `MealLogBackupFileTest` |
| Health Connect: same ids, versions and figures; nothing sent for a batch or for what was logged before | `aBatchIsNothingToHealthConnectAndAMealOfOneIsTheSameRecordAsEver`; `HealthShare*Test` |
| 320 dp wide with text at 200% | `onASmallScreenWithLargeTextEverythingAboutABatchCanBeReached` |

Each rule was checked to have teeth by breaking it on purpose: no cap in `log`, in `edit`, in `restore`; the batch left
out of what a review is compared by; a begun batch kept after its Undo; deleted meals still counted; freezing without
taking from the batch; today's recipe for the batch's figures; an overeaten batch let into a restore. Nine of nine failed
a test, and the code was put back.

## The review of bc1bee0

One finding: moving portions from a batch to the freezer, and its Undo, knew them by recipe, day and figures. Six tests
written against `bc1bee0` failed there:

| Reproduced | There | Now |
|---|---|---|
| Two batches of one recipe frozen on one day | one line of 3 | a line for each, each of its batch |
| One put in on its own after a move | joined the moved line, and was not seen as frozen since | its own line, and seen |
| The same Undo twice | took a portion that was put in on its own | the second does nothing and says so |
| Undo after "3 left" was said by hand | emptied the line and gave back part | refused, nothing moves |
| Undo of taking a line out, twice | wrote over the line as it was by then | refused |
| Undo of beginning a batch with portions in the freezer | the batch went from under them | refused |

`FreezerEntry.batchId` says which batch a line was moved out of. Every Undo that moves such portions goes by a receipt:
the line, its batch's row and the log's epoch must be just as they were. Part of a move is never put back. Found while
writing it, and closed the same way: a portion could be back in the batch and, by an older Undo (of taking the line out,
or of a meal eaten from it), in the freezer too.

| Asked for | Held by |
|---|---|
| Two batches, same day and figures; with portions put in on their own | `twoBatchesOfOneRecipeFrozenOnOneDayAreTwoLinesEachOfItsOwn` |
| Put in again after the line was used up; a repeated or a stale Undo | `undoOfFreezingPutsThemBackOnceAndOnlyWhileAllIsAsItLeftIt`, `undoOfFreezingIsRefusedOnceTheBatchWasSaidToHaveMoreOrLess`, `undoOfFreezingSaysWhyWhenThePortionsAreNotThereToGoBack` |
| After a restore, of the very same lines too | `afterARestoreNoUndoFromBeforeItTouchesTheFreezerOrABatch` |
| A frozen meal: review, log, Undo | `portionsEatenFromALineOfABatchAreNotThereAgainInTheBatch`, and the review of one line refused for the other in the first |
| "Frozen lately", the clock standing still or put back | `whatWentInOnItsOwnSinceTheBatchIsToldApartWhateverTheClockSays` |
| The batch under a line | `aBatchWithPortionsInTheFreezerIsNotUndoneAwayFromUnderThem` |
| The freezer without batches | `FreezerTest` and the freezer journeys, as they were |
| v24 to v25, and the backup | `v24GainsBatchesWithNoneBegunAndEveryMealOfNone`; the round trip and older file in `CookedBatchStoreTest`, and 8 more bad files |

Thirteen deliberate breakages of these rules. Eleven were caught; two were not (a batch's line told from the rest by its
time alone), which took the clock being put back between two batches to show. That test was written
(`aLineOfAnEarlierBatchIsKnownByItsBatchWithTheClockPutBackBetweenThem`), and both are caught.

## Schema and backup

- **v24 to v25, additive**: a table `CookedBatch` and two nullable columns, `MealLog.batchId` and `FreezerEntry.batchId`. No
  row is changed, no batch is made for what is there. The second column was added to v25 after `bc1bee0`, as v25 has not
  been released: a build of `bc1bee0` itself, if one was installed, cannot be updated in place.
- **Backup**: a new list, `cookedBatches`. An older file restores with none. A file from this version read by an older app
  loses its batches and keeps its meals (unknown keys are ignored there). The installed app cannot be put back to v24.

## The gate

`HYPERSHOP_SKIP_WATCH=1 tools/verify.sh`: all checks passed. ktlint from scratch; 1,852 JVM tests, none failed, 3 skipped
(`:claude`, which need a live key): `:core` 520, `:extract` 69, `:claude` 50, `:data` 370, `:app` 843; debug, test and
release builds; the merged manifest (no new permission or exported activity); the food table, the catalogue, the golden
data and the protocol unchanged.

New in this stage: 56 tests (`CookedBatchTest` 7, `CookedBatchStoreTest` 34, `MigrationTest` +1, `CookedBatchJourneyTest`
14), eight of them from the review. Older tests changed because what they say has changed: a recipe's meal now begins or
belongs to a batch, its message ends "2½ of 4 left", and a restore of a deleted meal answers with a reason.
`FreezerTest` is as it was.

## Not done

- Not run on a phone. Everything here is the JVM: Robolectric, the app's own shell, a real SQLite.
- No GitHub Actions run, on purpose. The watch app is untouched; its strict compile was skipped.
- Limits by design: KNOWN_ISSUES 92.
