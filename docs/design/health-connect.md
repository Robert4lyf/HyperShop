# Sharing meals with Health Connect (Stage 4C)

What you logged as eaten (Stage 4B, `docs/design/meal-log.md`) written to Android's Health Connect, so BangGym can
read it. HyperShop writes; it reads nothing of anyone else's. Off until you turn it on.

Android only, on the phone. Nothing of the watch, the protocol, Claude, the list, the plan or the freezer. No network
call, no background work, no other health data. The meal log's own screens and flows are as they were.

The reader's side of this is `docs/health-connect-contract.md`. The phone test still owed is
`docs/plans/stage-4c-phone-smoke.md`.

## What the SDK says (checked 1 January 2027)

| Fact | Source |
|---|---|
| `androidx.health.connect:connect-client` 1.1.0 is the latest stable (8 October 2025); it needs `compileSdk` 36 | Jetpack release notes; "Get started" |
| `NutritionRecord`: every nutrient optional; energy "Valid range: 0-100000 kcal", protein, carbohydrate, fat and fibre "0-100000 grams"; `name` optional; `mealType` defaults to unknown; offsets nullable | `NutritionRecord` reference |
| A record's metadata is made by a factory with a recording method: `Metadata.manualEntry(clientRecordId, clientRecordVersion, device = null)` | `Metadata` reference |
| A write with a `clientRecordId` already there replaces it when its `clientRecordVersion` is higher. When it is not higher, one page says it is ignored and another that it "is written as new data"; neither says what an equal version does | "Write data"; "Synchronize data" |
| Own records can be deleted by `clientRecordId`; a delete by time range is "automatically filtered" to the caller's own | "Delete data"; `HealthConnectClient` |
| What a delete does for an id that is not there: not stated | — |
| Nutrition is not de-duplicated between apps: an aggregate "combine[s] all data of the type … from all apps" | "Aggregate data" |
| How an aggregate attributes a record that spans two buckets: not stated | — |
| "At most 1000 records per write request" | "Write data" |
| On Android 14 an app must declare an exported `VIEW_PERMISSION_USAGE` alias, held to `START_VIEW_PERMISSION_USAGE` | "Get started" |
| A record whose start is in the future cannot be built: "Record start time must not be in the future" | not on the pages; the SDK's own check, found by building one (`HealthConnectStoreTest`) |
| The client library merges in a service exported to anyone, for the Health Connect app of Android 13 and earlier | the merged manifest; `tools/check_manifest.py` stopped on it |

HyperShop's `minSdk` is 34, so Health Connect is the phone's own (no separate app to install), and the library's
service for the older, separate app is taken out of the manifest: nothing exported comes with the library. Two things
the pages do not settle are designed around, not assumed: what a not-higher version does, and what a delete of a
missing id does.

Reading back what HyperShop itself wrote, with only the write permission, is how the platform works (a caller with the
write permission and no read permission is held to its own records) but is not stated on the pages above and has not
been run on a phone. So it is tried, and when it is refused there is a fallback (below).

## What is shared

One `NutritionRecord` for each meal logged as eaten that has at least one figure to share. Nothing else.

| Field | Value |
|---|---|
| `energy` | kilocalories eaten, or absent |
| `protein`, `totalCarbohydrate`, `totalFat`, `dietaryFiber` | grams eaten, or absent |
| `startTime`, `endTime` | the minute before it was eaten, and when it was eaten |
| `startZoneOffset`, `endZoneOffset` | the wall clock's offset where it was eaten |
| `metadata` | manual entry; `clientRecordId` `hypershop.meal.1.<the meal's id>`; a `clientRecordVersion` that only goes up |
| everything else | absent: no name, no meal type, no recipe, no device, no other nutrient |

**A figure is shared only when it is complete and known** (`Coverage.COMPLETE`, and not just a trace): what was
eaten is one portion's figure times the portions, exactly (written as the nearest double; never rounded to a nought). A partial estimate, "estimated so
far", a trace and "not known" are absent, never 0. A known nought (a typed 0, or a complete recipe with none of it) is
0. Each of the five is judged on its own, so a record can have energy and no fibre.

**No figure, no record.** A meal with nothing complete is not written; if it had a record (an edit of something typed
took its figures away), that record is removed.

**Nothing is clipped.** A figure past what Health Connect takes (100,000 kcal or grams) is not cut down to fit: that
meal is not written at all, and the page says so.

**Nothing is written ahead of its time.** A record ends when the meal was eaten and the log refuses a time still to
come, so a record's start is never in the future. If the clock is put back after a meal is logged, the meal waits
until its time has come (the SDK would refuse it otherwise).

**An old freezer batch is what the log says it is.** The record is made from the meal's own snapshot, never from
today's recipe. A batch frozen before v23 was logged as "not known" (no record) unless you ticked "Use the recipe as
saved today" in its review; then the snapshot is the recipe's, by your choice, and that is what is shared.

**These are estimates.** Health Connect has nowhere to say so: no coverage, no provenance. The contract says it for the
reader. The recording method is "manual entry": you said you ate it.

## When

- After a meal is logged, changed, deleted or undone, once that is committed, while the app is open.
- When the app comes back to the foreground.
- "Sync now" on the page.

Nothing else: no worker, no alarm, no polling, no background permission. What could not be sent waits, durably, for
the next of those three.

## Turning it on and off

Settings › Health Connect: what is shared, one switch (off), and a status line.

- **On**: tapping the switch is what asks Health Connect for the one permission (write nutrition). Nothing asks before
  that tap. Refused: it stays off and says so.
- **From then on**: meals logged or changed while it is on. **Nothing from before is sent** unless you ask ("Share
  earlier meals": the last 7, 30 or 90 days, at most 500 meals, and never over a record already there).
- **Off**: nothing more is written. What was shared stays in Health Connect; it is not removed.
- **A record HyperShop already wrote is kept true**: if its meal is changed or deleted while sharing is off, that is
  sent when sharing is next on. A meal first logged while it was off is not.
- **"Remove from Health Connect"**, confirmed: turns sharing off and deletes the records HyperShop wrote, by their ids,
  and nothing else. Or "Open Health Connect" to manage them there.
- **Permission taken away** (in Health Connect or Settings): nothing is sent, nothing is lost, the page says so and
  offers "Allow again". It is never asked for unprompted.
- **Not there** (no Health Connect, or it needs an update): the switch is disabled and the page says why.

## What is kept (schema v24, additive)

Two tables. Neither is in a backup file; no existing table, column or row changes.

`HealthSharing`, one row: `enabled`; `stoppedBy` (why it was turned off for you: a restore); `lastSyncAt`,
`lastResult`; `verified` (whether reading back our own records worked last time).

`HealthLedger`, a row for each meal that has been marked to share, by `mealId`:

| Column | Meaning |
|---|---|
| `pending` | there is something to do for this meal |
| `insertOnly` | it was marked by "Share earlier meals": write it only if no record is there |
| `hc`, `hcVersion`, `hcExport`, `hcEnd` | what Health Connect is known to hold of it: `NONE`, `PRESENT` (which version of the meal, under which `clientRecordVersion`, ending when), or `REMOVED_OUTSIDE` |
| `tryOp`, `tryVersion`, `tryExport`, `tryEnd` | the write or delete last started and not yet confirmed |
| `failures`, `retryAt`, `error` | how often it has failed, and not before when to try again |
| `skipped` | why the meal as it is has no record (`NO_FIGURES`, `OUT_OF_RANGE`) |

## The sync

**State, not a queue of operations.** A mark says "look at this meal"; what to do is worked out from the meal as it is
when the sync looks, and the ledger. So there is no stale edit to arrive late: an edit, a delete and an undo in any
order end as whatever the meal is at the end.

1. **Mark, in the meal's own transaction.** `MealLog.log`, `edit`, `delete`, `restore` and `undo` mark the meal as they
   write it: when sharing is on, or when the ledger already has a row for it. A process death after the commit loses
   nothing.
2. **One pass at a time** (a mutex), in batches of 50, at most 10 batches a pass. A pass needs: sharing on, Health
   Connect there, the permission held, the app in the foreground.
3. **Look** (when reading back is allowed): HyperShop's own records over the batch's times, by data origin. A record
   that is found is there. One that is not found counts as "not there" only once a look has shown a record this install
   wrote (`verified`); until then, and whenever a write Health Connect has just taken is not shown by the look after
   it, nothing is concluded from not finding. A Health Connect that lets an app look and shows it nothing is then the
   same as one that refuses: the fallback below, not every record taken for removed.
4. **Decide**, for each meal (`HealthPlanner`, pure):
   - it should have a record and the ledger says one was written and it is **not there**: it was removed in Health
     Connect. `REMOVED_OUTSIDE`: not written again, by an edit or by "Share earlier meals". Said on the page.
   - the write last started is **already there** with that version (the process died after Health Connect took it and
     before it was noted): confirmed, nothing sent.
   - `insertOnly` and a record is there: left as it is, and noted as present.
   - it should have a record: write, under a `clientRecordVersion` above any known for it.
   - it should have none (deleted, nothing complete, out of range): delete if one is or may be there; else nothing.
5. **Note the attempt, then call.** `tryOp`, `tryVersion` and `tryExport` are written before Health Connect is called.
   A version is never used for two different contents.
6. **Look again, then confirm.** A write is confirmed when the record is there under the version sent; a delete when it
   is gone. Confirmed in one transaction that also asks whether the meal is still the version that was sent: if it has
   moved on, the mark stays.
   More marked than a pass takes (500) is not a failure: the pass says there is more, and the next goes on.
7. **Failure.** Not reachable or refused for now: `failures` goes up and `retryAt` is set (1 min, 5 min, 30 min, 2 h,
   12 h), the pass stops, and nothing spins: only the three triggers above start another, and only "Sync now" ignores
   `retryAt`. A record Health Connect will not take is retried on its own, so one bad record holds up nothing else.
   Permission gone: the pass stops, nothing counts as a failure.
8. **Nothing wakes itself.** The sync is woken by a write to the ledger, and writes to it. So a pass that ends where
   the last one did writes nothing: a Health Connect that says the permission is held and then refuses every call is
   asked twice, not without end. A record something else keeps rewriting above ours is sent above it once in a pass,
   and after that waits like any failure.

**The version.** `clientRecordVersion = (updatedAt in ms << 20) | version`, which only goes up for a meal on one
phone (`updatedAt` never goes back, `version` always goes up, and is under 2^20). It is also later for a later edit
after a restore or a reinstall, when the meal's own `version` would have started again below what Health Connect
holds. Where a look finds a higher version there already, a change you made is sent above it (the ledger remembers
the floor); "Share earlier meals" never is.

## When reading back is refused

Or allowed and empty. Then nothing can be looked at, and the page says so (`verified` = no: "HyperShop can't check
what Health Connect holds here"):

- a write or delete is taken as done when Health Connect accepts the call;
- a record removed in Health Connect cannot be seen to be gone, so a later change to that meal writes it again. An
  unchanged meal is never re-sent either way;
- a delete is sent only for a record the ledger says was written or started;
- "Share earlier meals" writes under the meal's own version, so a newer record already there is Health Connect's to
  keep (by its own rule);
- "Remove from Health Connect" removes what the ledger knows; anything older is removed in Health Connect itself.

## Restore, reinstall, another phone

- **A backup file holds none of this**: not the switch, not the ledger. Restoring one **turns sharing off** (in the
  restore's own transaction), drops every mark and leaves the ledger's knowledge of what Health Connect holds: that a
  record is there, and under which version. Which version of the meal it was of is forgotten, since a restored log
  counts its versions again and the same number can be another state of the meal. Nothing is sent because of a
  restore, older, newer or empty. The page says why it is off.
- **Health Connect is not rewritten to match a backup.** What was shared before a restore stays: a meal the backup
  has in an older form, or does not have, keeps its record. Turned on again, a restored meal is sent only when you
  change it, and then above whatever is there. To start over: "Remove from Health Connect", then "Share earlier meals".
- **A system restore, a transfer to another phone, a reinstall** (the database arrives without this phone's marker
  file, `checkEpoch`): sharing is off and the ledger is emptied, since it described another install's Health Connect.
  Records from an earlier install are found by the look, not by the ledger.
- **Health Connect reset, or a record deleted there**: respected. Seen at the next change to that meal, and not
  written again.

## Invariants

1. Off by default; on only by the switch, which is also the only thing that asks for the permission.
2. Only the meal log is shared: one record per logged meal with a complete figure. Nothing is derived from the list,
   the plan, "cooked", "ready to cook" or the freezer.
3. Absent is never 0, and 0 is never absent. Nothing is clipped.
4. A record is made from the meal's snapshot and portions, and from nothing else.
5. Nothing before sharing was turned on is sent, unless "Share earlier meals" was asked and confirmed.
6. Nothing is removed from Health Connect except the record of a meal you deleted (or whose figures went), or by
   "Remove from Health Connect". Never by date, never another app's.
7. A record removed in Health Connect is not written again, where that can be seen.
8. A restore never turns sharing on and never sends anything.
9. One pass at a time; an attempt is noted before it is made and confirmed after; a version means one content.
10. No figure, name or id of a meal is logged, and none leaves the phone except into Health Connect.
11. No advice, no target, and nothing in HyperShop changes because of what is shared.

## Limits

- Not run on a phone: everything here is JVM evidence against a fake Health Connect (`docs/reports/stage-4c.md`).
- "Sync now" after a failure tries everything that is waiting, at most 500 meals a pass; the rest goes on the next.
- Health Connect's own day totals add every app's nutrition together and may put a meal eaten at exactly 00:00 on the
  day before (its record starts at 23:59). The contract tells a reader to go by the end time.
- A change made while the app is closed cannot happen; a sync that failed waits until the app is next opened.
- A record removed in Health Connect stays removed for good; there is no "share it again" for one meal.
- With a clock set back by more than the time since a meal's last change on another install, a write could be below
  the version already there; the look finds and corrects that, the fallback cannot.
