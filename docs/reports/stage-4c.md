# Stage 4C: meals to Health Connect

1 January 2027. Branch `claude/sleepy-carson-v2tej9`, from `main` at `097d9ac` (the merge of #119). Design and
invariants: `docs/design/health-connect.md`. What a reader goes by: `docs/health-connect-contract.md`. Why the
dependency, the permission and the alias: `docs/decisions/004-health-connect.md`. The phone test owed:
`docs/plans/stage-4c-phone-smoke.md`. Three commits: `[4C-1]` (the design, before any code), `[4C-2]` (the whole of it)
and `[4C-3]` (this report). HyperShop is the writer only; BangGym's reader is another task.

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
| Nothing wakes itself: a refusing Health Connect is not asked without end; a record outbid twice waits | `HealthShareTest` (2) | — |
| A look that is allowed and empty is not taken for "everything removed" | `HealthShareTest` (2) | smoke 15 |
| The process dies after Health Connect took a write or delete and before it was noted | `HealthShareTest`, four ways each: read-back on or off, a not-higher version ignored or written | smoke 24 |
| Failure waits, is not retried before its time, survives the process, goes on return or "Sync now" | `HealthShareTest` (3), `HealthJourneyTest.whatCouldNotBeSentWaits…` (the activity really stopped and resumed) | smoke 23 |
| Permission refused, taken away, taken away between check and call | `HealthShareTest`, `HealthJourneyTest` (2) | smoke 4, 21, 22 |
| A restore (older, newer, empty, mid-send) turns sharing off and sends nothing; a changed meal then goes above what is there | `HealthShareTest` (5), `HealthJourneyTest.aRestoreTurnsSharingOff…` | smoke 30, 31 |
| Another install: ledger emptied; a stale higher version written over by a change; an orphan removed by a delete | `HealthShareTest` (3) | smoke 32 |
| Removed in Health Connect: not written again | `HealthShareTest`, `HealthPlannerTest` | smoke 19, 20 |
| "Share earlier meals": bounded, only where nothing is, never removes | `HealthShareTest` (2), `HealthJourneyTest.earlierMeals…` | smoke 28 |
| "Remove": by id, only the prefix, nothing else; sharing off | `HealthShareTest` (3), the same journey | smoke 29 |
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
   and again. A pass that changes nothing now writes nothing, and a second raise in one pass waits like a failure.
   Each has a test (`aHealthConnectThatSaysYesAndThenRefusesIsNotAskedWithoutEnd`,
   `aRecordSomethingElseKeepsWritingHigherIsTriedTwiceAndThenWaits`) that fails with the fix taken out (below).
7. **A test of mine raced start-up**: sharing turned on before `checkEpoch` had run was turned off by it, correctly.
   The test was wrong, not the app; it now starts the app as the app starts.

## Broken on purpose

Seventeen changes to the code, one at a time, each undone afterwards, against the code as committed; the `:core`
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

## The gate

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
`health-journey-restored-light.png`.

Changed because a card was added: the Settings page.

## Limits

KNOWN_ISSUES 83 to 85, and "Limits" in `docs/design/health-connect.md`.
