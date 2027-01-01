# Stage 4C: meals to Health Connect

1 January 2027. Branch `claude/sleepy-carson-v2tej9`, from `main` at `097d9ac` (the merge of #119). Design and
invariants: `docs/design/health-connect.md`. What a reader goes by: `docs/health-connect-contract.md`. Why the
dependency, the permission and the alias: `docs/decisions/004-health-connect.md`. The phone test owed:
`docs/plans/stage-4c-phone-smoke.md`. Four commits: `[4C-1]` (the design, before any code), `[4C-2]` (the whole of it),
`[4C-3]` (this report), `[4C-4]`, the fixes to what an independent review of `75d623a` found ("The review of
75d623a", at the end), and `[4C-5]`, one more from a review of `6e62c6d` (after it). Where they differ, what is said there is what is true now; rows above it that the review
overturned have been corrected and say so. HyperShop is the writer only; BangGym's reader is another task.

**Nothing here has run on a phone or against a real Health Connect.** Every claim below is one of two kinds, and says
which.

## What was built

| Where | What |
|---|---|
| Settings › Health Connect | What is shared, in five lines; one switch, off; how things stand; "Sync now", "Allow again", "Share earlier meals", "Remove from Health Connect", "Open Health Connect" |
| The meal log's own store | `log`, `edit`, `delete`, `restore` and `undo` each mark the meal in the transaction that writes it. Nothing else in the meal log changed: no screen, no flow, no wording |
| `HealthShare` | The one sync: from the meal as it is, a pass at a time, on a committed mark, on coming to the foreground, or on "Sync now" |
| `HealthConnectStore` | The only code that touches the SDK (`androidx.health.connect:connect-client` 1.1.0) |
| Schema v24 | `HealthSharing`, `HealthLedger`: two new tables, in no backup file |
| The manifest | `android.permission.health.WRITE_NUTRITION`; the alias Android 14 requires; the library's own exported service removed |

Not built, on purpose: any read of another app's data, any background work, any other record type, a meal's name or
type in a record, targets, advice, a "share this one again". The watch (`garmin/`, `WatchProtocol.kt`), Claude, the
parser, the catalogue, the list and `.github/` are untouched. No paid API was called, no CI started, no release made.

## The evidence, and which kind it is

| Claim | JVM (run here) | Phone (not run) |
|---|---|---|
| A record is the five figures in their units and nothing else; its times, offsets, id, version, "manual entry", no device | `HealthConnectStoreTest` builds the SDK's own `NutritionRecord` | smoke 7, 8, 12 |
| 0 to 100,000 is the SDK's range, and a step past it is refused by the SDK itself | `theSdksOwnRangeIsTheMappersRange`: the SDK's constructor throws | — |
| A record starting in the future is refused by the SDK | `theSdkItselfRefusesARecordThatStartsInTheFuture`: found this way, not on the pages | — |
| Partial, "so far", trace and unknown are absent; a known 0 is 0; nothing known, no record; nothing clipped | `HealthMapperTest` (16) | smoke 12, 13 |
| The day is the end's local date: midnight, three zones, both clock changes | `HealthMapperTest` (4 of them), `HealthConnectStoreTest` | smoke 14 |
| Off by default; nothing asks but the switch; nothing from before is sent | `HealthShareTest`, `HealthJourneyTest.offUntilItsSwitchIsTapped…`, `refusedItStaysOff…` | smoke 1 to 5 |
| A meal logged, changed, deleted and undone on the meal log's own screens turns up, changes, goes and comes back | `HealthJourneyTest` (through `HyperShopApp`, with a fake Health Connect) | smoke 7 to 11 |
| Idempotent; nothing stale; no resurrection; a meal changed mid-send | `HealthShareTest` (one meal one record; edit, delete, undo before a sync; edited or deleted while being sent) | smoke 9, 11, 24 |
| Nothing wakes itself: a refusing Health Connect is not asked without end; a record something else writes above ours is left and said, not chased (`[4C-4]`) | `HealthShareTest` (2) | — |
| A look that is allowed and empty is not taken for "everything removed" | `HealthShareTest` (2) | smoke 15 |
| The process dies after Health Connect took a write or delete and before it was noted | `HealthShareTest`, four ways each: read-back on or off, a not-higher version ignored or written | smoke 24 |
| Failure waits, is not retried before its time, survives the process, goes on return or "Sync now" | `HealthShareTest` (3), `HealthJourneyTest.whatCouldNotBeSentWaits…` (the activity really stopped and resumed) | smoke 23 |
| Permission refused, taken away, taken away between check and call | `HealthShareTest`, `HealthJourneyTest` (2) | smoke 4, 21, 22 |
| A restore (older, newer, empty, mid-send) turns sharing off and sends nothing; a restored meal changed or deleted afterwards leaves its record as it is, and the page says so (`[4C-4]`; before it, the change was written over it) | `HealthShareTest` (5), `HealthShareReviewTest`, `HealthJourneyTest.aRestoreTurnsSharingOff…` | smoke 30, 31 |
| Another install: ledger emptied; what the old install left is neither written over nor deleted (`[4C-4]`; before it, both) | `HealthShareTest`, `HealthShareReviewTest` | smoke 32 |
| Removed in Health Connect: not written again | `HealthShareTest`, `HealthPlannerTest` | smoke 19, 20 |
| "Share earlier meals": bounded, only where it is seen that nothing is, never removes, nothing where it cannot look (`[4C-4]`) | `HealthShareTest` (2), `HealthShareReviewTest` (5), `HealthJourneyTest.earlierMeals…` | smoke 2a, 2b, 28 |
| "Remove": by id, only a meal record's id, nothing else; sharing off; forgets only what it saw go, and is complete only on a look it can believe (`[4C-4]`) | `HealthShareTest` (3), `HealthShareReviewTest` (5), the same journey | smoke 29 |
| Batches of 50; one refused record holds up no other; 500 a pass | `HealthShareTest` (2) | smoke 18 |
| The page in every state; switch semantics; 48 dp; 320 dp at 200%; dark; no advice | `HealthScreenTest` (14) | smoke 34 |
| v23 to v24, and v1 to v24, with every row as it was | `MigrationTest` (2) | a real upgrade |
| Reading back with only the write permission; a not-higher version; a delete of a missing id; records after uninstall; the shrunk release build | **not run**: designed around, with both answers tested against the fake | smoke 15 to 17, 32, 35 |
| The real permission screen, and that it offers one thing | **not run** | smoke 3 |

The fake (`FakeHealthStore`) is not Health Connect. It does what the official pages say where they say it, and takes
a switch for each thing they leave open: a not-higher version ignored or written, a delete of a missing id accepted or
refused, reading back allowed, refused, or allowed and empty.

## Found on the way

Each was found by a test or by the gate, and fixed before it was committed.

1. **After a restore the ledger took a changed meal for already shared.** A restored meal counts its versions again
   from the file's; its next edit had the same version number the ledger had recorded as sent, and the edit was not
   sent. Found by `restoringAnOlderBackupTurnsSharingOffAndSendsNothing` (expected 111 kcal, was 800). A restore now
   forgets which version of the meal each record is of.
2. **The SDK refuses a record whose start is in the future**, which the official pages do not say. Found because the
   first `HealthConnectStoreTest` used dates ahead of the machine's clock. The design already never writes ahead; the
   rule is now pinned by a test, and a refusal is of that one record.
3. **The client library merges a service exported to anyone.** `tools/check_manifest.py` stopped on
   `HealthDataSdkService`. It serves the separate Health Connect app of Android 13 and earlier; `minSdk` is 34; it is
   removed in the manifest.
4. **A look that is allowed and shows nothing** would have had every record taken for removed, and every write for
   failed. Not seen happening; found by asking what the untested assumption (reading back with the write permission)
   would do if it were wrong in the quietest way. "Not there" is now believed only after a look has shown a record
   this install wrote (`aLookThatShowsNothingOfOursIsNotTakenForEveryRecordHavingBeenRemoved`).
5. **The page's buttons were 40 dp high.** Found by `HealthScreenTest`; now 48.
6. **Two ways the sync could have woken itself without end.** It is woken by a write to the ledger and writes to the
   ledger. Found by reading it through while the gate ran, not by a failing test: a Health Connect that reports the
   permission held and then refuses each call for want of it had the attempt noted again each time (an identical
   row, which still wakes it); and a record that something else keeps rewriting above ours was sent above it again
   and again. A pass that changes nothing now writes nothing, and a second raise in one pass waits like a failure
   (`[4C-4]` took raising out altogether: nothing is sent above a record that is not ours).
   Each has a test (`aHealthConnectThatSaysYesAndThenRefusesIsNotAskedWithoutEnd`,
   `aRecordSomethingElseKeepsWritingHigherIsTriedTwiceAndThenWaits`) that fails with the fix taken out (below).
7. **A test of mine raced start-up**: sharing turned on before `checkEpoch` had run was turned off by it, correctly.
   The test was wrong, not the app; it now starts the app as the app starts.

## Broken on purpose (`[4C-3]`)

Seventeen changes to the code, one at a time, each undone afterwards, against the code as committed in `[4C-3]`; the `:core`
health tests and `HealthShareTest` run against each. Every one failed at least one test.

| Change | Tests that failed |
|---|---|
| A logged meal is not marked | 35 |
| Partial and trace figures are shared | 3 (`HealthMapperTest`) |
| A figure past the range is let through | 2 |
| A restore keeps which meal version each record is of | 1 |
| A restore leaves sharing as it was | 3 |
| A record removed in Health Connect is written again | 3 |
| A meal changed during a send loses its mark | 2 |
| A failure is retried at once | 6 |
| The attempt is not noted before the call | 5 |
| A meal is marked while sharing is off | 4 |
| The version is the meal's version alone | 1 (`HealthMapperTest`; the sync's own floor still carried the restore test) |
| It sends in the background | 1 |
| "Share earlier meals" writes over what is there | 2 |
| "Remove" deletes ids without the prefix | 1 |
| The ledger is rewritten though nothing changed | 1 |
| A raise is retried without end | 1 |
| "Not there" is believed before reading back is proven | 2 |

## The gate (`[4C-3]`)

`HYPERSHOP_SKIP_WATCH=1 tools/verify.sh`, twice. Once before the last two fixes (finding 6): all checks passed, 1,751
tests. Once on the tree that is committed as `[4C-3]`, this report included but for the counts in this sentence, which
were written in after it: **all checks passed**; 1,753 tests, 0 failed, 3 skipped (the three in `:claude` that need a
key, as before): `:core` 505, `:extract` 69, `:claude` 50, `:data` 303, `:app` 826. ktlint; debug, test and release builds assembled; release guards; catalogue; nutrition
reference; the merged manifest, debug and release (`WRITE_NUTRITION` the only health permission, nothing exported but
what was and the guarded alias); the key scan; collectors; the golden checksum; protocol parity; the sync model. The
watch's compile was skipped, as asked; `garmin/` is untouched. The exact head and the run are in the pull request.

`[4C-2]` and `[4C-3]` are one gated tree, committed in two parts: `[4C-2]` is it without this report, and was not put
through the gate on its own. One screenshot re-recorded by the run and not to do with the change
(`item-summary-light.png`) was put back and not committed, as before; two that tests make and the repository has
never kept (`recipe-dice-*.png`) were removed.

The one failure ever seen in the meal log's Undo journey (KNOWN_ISSUES 82) did not happen in either run.

Existing tests changed: the migration lists of `MigrationTest` and `NutritionUsualStoreTest` gained `MIGRATION_23_24`
(a Room builder needs every step to the current version), and `TestContainer.create` takes a Health Connect (none by
default). No other test from before Stage 4C was touched.

Maven Central answered with HTTP 429 again. Google's mirror of it was asked first, by a Gradle init script outside the
repository (KNOWN_ISSUES 77, 85): the same artifacts, nothing committed.

## What was not verified

- **No phone, no real Health Connect.** The table above says which claims that leaves open; KNOWN_ISSUES 83 lists
  them. The largest: whether HyperShop can read back its own records with only the write permission. If it cannot,
  the sync still works and still never duplicates, but cannot see a record removed in Health Connect, and says so on
  the page.
- **The real permission flow**: that Android shows the screen, that the alias is accepted, that it offers one thing.
- **The release build**, shrunk: assembled by the gate, not run.
- **Instrumented tests** were built, not run. **CI** did not run, as asked (`[skip ci]` on every commit).
- **TalkBack** has not spoken the page. Its semantics (a switch, named, with a live status line) are asserted.
- **A real process death**: a new `HealthShare` over the same database stands in for a new process, and an exception
  thrown from inside the fake for the process dying.
- A real upgrade of an installed app from v23: tested on a file made from the exported schema.
- BangGym's reader against the contract: not written, not here.

## Screenshots

`docs/screenshots/`: `health-off-light.png`, `health-on-light.png`, `health-attention-dark.png` (failing, removed
there, not shared, can't check), `health-not-allowed-light.png`, `health-unsupported-light.png`,
`health-remove-light.png`, `health-earlier-light.png`, `health-small-large-text-dark.png` (320 dp, 200%);
from the app itself, `health-journey-off-light.png`, `health-journey-on-light.png`, `health-journey-failing-light.png`,
`health-journey-restored-light.png`; and with `[4C-4]`, `health-left-and-held-light.png` (entries left alone, meals
held back) and `health-journey-held-light.png` (earlier meals waiting, in the app).

Changed because a card was added: the Settings page.

## The review of 75d623a (`[4C-4]`)

An independent review of `75d623a` found four things. Each was reproduced before it was touched: twenty regression
tests were written against `75d623a` as it stood (`HealthShareReviewTest`), and eighteen failed there. The two that
passed were of things that already held (a restore after the first fifty stops the next fifty; "Remove" deletes found
and known ids together) and are kept. Then the fixes, and more tests for what the fixes add. No new feature.

| Found | Shown by (failing on `75d623a`) | Now |
|---|---|---|
| **1. A pass checked consent and the foreground once, at the start.** A restore (which does not wait for the sync), the app leaving the screen, the permission going, or a meal changing after that were not seen: the old log's meals were still sent | `aRestoreDuringTheLookSendsNothingOfTheLogThatWas`; `theAppLeavingTheScreenDuringTheLookSendsNothing` (answered DONE, not BACKGROUND); `thePermissionGoingDuringTheLook…` (the call was made, and refused); `aMealEditedDuringTheLookIsNeverSentAsItWas` (400 kcal sent, then 800); `aMealDeletedDuringTheLookIsNeverSent`; `aRestoreBetweenTheDeletesAndTheWritesStopsTheWrites`; `aRestoreWhileRecordsGoOneByOne…`; `aLogRestoredAndSharingTurnedOnAgainUnderAPass…` (the ledger took the new log's version 1 for the old log's) | Every call that changes Health Connect is let through singly by `admit`: foreground, Health Connect there, permission held; then in one transaction the switch on, the log's `generation` unchanged, and each meal still exactly the row read (a restored meal can have the same version number), with the attempt noted there. Between the deletes and the writes, and before each record sent on its own. Once any has gone, nothing more is sent; what was already taken is noted as taken |
| **2. Records that were not ours could be written over or deleted.** "Share earlier meals" wrote under the meal's own version where it could not look; a change went one above whatever was found, or above what a failed write revealed, whoever's it was; a delete checked no version | `shareEarlierMealsWritesNothingWhereItCannotLook`, `…WhereALookShowsNothingOfOurs`, `…FindsARecordThatIsNotWhereTheMealNowIs`; `afterAReinstallARecordOfTheOldInstallIsNeitherWrittenOverNorDeleted`; `afterARestoreAChangedMealIsNotWrittenOverTheRecordOfTheLogThatWas`; `aRecordThatIsNotTheOneLastWrittenIsNeitherWrittenOverNorDeleted`; `aHigherVersionThatAppearsAsTheWriteGoes…` (sent twice, the second above it); `aVersionThatCannotBeGoneAboveIsNotWrappedRound` (a negative version was sent) | One rule (`HealthPlanner`): a record is written over or deleted only when it is this install's own last write, under the version the ledger noted. Any other record is left and counted on the page (`CONFLICT`), never gone above. A write found not to have been taken is not called done. A meal logged here with sharing on is `owned`; any other is written only after a look over everything HyperShop has there shows nothing under its id, and is held back where that cannot be seen (`UNVERIFIED`), going by itself once a look has shown a record of ours. No version is wrapped round. A restore ends `owned` |
| **3. "Remove" deleted what it found or else what it knew.** Where a look was allowed and showed nothing, it deleted nothing, and put every known record down as removed by its owner | `removeWhereALookShowsNothingStillDeletesWhatTheLedgerKnows…` (two records left there, both marked removed outside); `removeKeepsTheLedgerOfARecordHealthConnectWouldNotDelete` (a refused delete was forgotten) | Found and known ids together, each a meal record's id, each call only in the foreground with the permission held. The ledger forgets only what it saw go; a refused delete, or a record still seen afterwards, is kept. "Removed by its owner" only on a look that can be believed. `RemoveResult.complete` only when such a look shows nothing left; otherwise the page says it could not check and to look in Health Connect |
| **4. The contract said a lower-case UUID; the code took any suffix.** And the build Obtainium installs is the debug one, under another data origin | `theIdIsThePrefixAndTheMealsUuidAndNothingElseIsOne`, `aMealWhoseIdIsNotAUuidHasNoRecord` (`:core`) | `HealthContract.isMealId`: the canonical lower-case UUID and nothing else, in making an id, in reading one back, in deleting. No other form was ever written, so none is allowed for. A meal with any other id is not shared (`BAD_ID`). The contract names both origins (`HealthContract.ORIGINS`) and tells a reader to count an id once and how. Contract 1 is otherwise as it was: the five fields, known-only, the end and its offset, the 60 seconds, no names |

### What that costs, said plainly

- After a restore or a reinstall, changing or deleting a meal that had been shared no longer changes its record. It is
  counted on the page as left alone until "Remove from Health Connect" and "Share earlier meals".
- On a new install with nothing of HyperShop's in Health Connect, "Share earlier meals" writes nothing until one meal
  logged now has been seen there; then the earlier ones follow by themselves. The dialog and the page say so.
- On a phone where HyperShop cannot read back its own records, meals from before are never shared. Meals logged from
  then on are, as before.
- A check and the call after it are two acts. A restore in the instant between them is not stopped (KNOWN_ISSUES 86).

### Broken on purpose again

Twenty-one changes to the fixed code, one at a time, each undone. Every one failed at least one test. Two did not at
first (the consent-and-log check inside the transaction, and the foreground check there): each was covered only
together with a neighbouring check, so a test that tells them apart was added for each
(`aRestoreOfTheVerySameMealsDuringTheLook…`, `aLogRestoredAndTheSwitchOnAgainDuringTheLook…`,
`theAppLeavingTheScreenAsThePermissionIsAskedAbout…`), and they were run again. The early foreground check before the
permission is asked about is only a short cut to the one in the transaction; no test tells those two apart.

| Change | Tests that failed |
|---|---|
| A call is let through though the log or the switch has gone | 3 |
| A meal changed since it was read is sent as it was | 2 |
| The permission is not asked about before a call | 1 |
| The foreground is not asked about in the last check before a call | 1 |
| Records sent one by one are not let through one by one | 1 |
| The log a pass began under is not asked about | 1 |
| A pass goes on as if the log were the one it began under | 2 |
| A restore does not make it another log | 3 |
| A restored log keeps its records as its own | 3 |
| A meal edited here is owned like one logged here | 1 |
| A meal from before is written where nothing can be seen | 8 |
| A meal from before is looked for only where it now is | 4 |
| A look that shows nothing is believed at once | 4 |
| Any record found is written over | 10 |
| Any record found is deleted with its meal | 4 |
| A write that was not taken is called done | 3 |
| A version is wrapped round | 2 |
| "Remove" deletes what it found, or else what it knows | 3 |
| "Remove" forgets what was refused | 3 |
| "Remove" says it is complete without a look it can believe | 2 |
| Any suffix is a meal id | 2 |

### Tests changed

`HealthShareReviewTest` is new (29). `HealthPlannerTest` was rewritten for the one rule (21). In `HealthShareTest` (42)
every id is a UUID now; three tests that held the old behaviour were taken out or turned round (a change going above
an old install's record and a delete removing it; a higher version found after a write being written over; a record
outbid twice waiting) and four had their last lines turned round (a restored meal changed, an earlier meal left alone
and then changed, what "Remove" answers). `HealthMapperTest` gained the id and the origins (18).
`HealthScreenTest` (16), `HealthConnectStoreTest` (11) and `HealthJourneyTest` (8, the earlier-meals journey now waits
and follows) in `:app`. No test outside Stage 4C was touched. The schema is still v24: it has not been released, and
its two tables gained a column each (`generation`, `owned`).

### The gate (`[4C-4]`)

`HYPERSHOP_SKIP_WATCH=1 tools/verify.sh`, once, on the tree that is committed as `[4C-4]`, this report included: all
checks passed. The exact head, the counts and the run are in the pull request. Nothing was run on a phone.

## The review of 6e62c6d (`[4C-5]`)

One finding, in "Remove from Health Connect" only. Its deletes were checked (foreground, permission) before each
batch; when Health Connect refused a batch and the ids were then sent one at a time, nothing was checked again before
each of those calls, nor before the look at the end.

Five tests were written against `6e62c6d` as it stood and all five failed there: with the app off the screen after a
batch was refused, three more calls were made (`removeSendsNothingMoreOnceTheAppHasLeftTheScreenAfterABatchIsRefused`);
after the first single call, two more (`…AfterTheFirstSingleCall`); with the permission or Health Connect itself gone
after the first single call, one more was made and refused (`removeAsksAboutThePermissionBeforeEachSingleCall…`,
`removeAsksWhetherHealthConnectIsThereBeforeEachSingleCall`); and with the app off the screen before the last look,
the look was made and the removal called complete (`removeNeverSaysNothingIsLeftOnALookItCannotBelieve`, whose other
cases, a look refused or showing nothing, already held).

Now every call of a removal goes through `admitRemoval` first: the app on the screen, Health Connect there, the
permission held. The batch, each single call, and the last look. Where one is not let through, nothing more is sent;
what Health Connect had taken is forgotten by the ledger, what was never asked about is kept as it was, sharing stays
off, and the answer is not complete. "Open Health Connect" and the message that points there are as they were. No new
feature; the contract is untouched.

`HealthShareReviewTest` is 34 tests. The gate: `HYPERSHOP_SKIP_WATCH=1 tools/verify.sh`, once, on the tree committed as
`[4C-5]`, this paragraph included: all checks passed. The head and the counts are in the pull request. Not run on a
phone.

## Limits

KNOWN_ISSUES 83 to 86, and "Limits" in `docs/design/health-connect.md`.
