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
  earlier meals": the last 7, 30 or 90 days, at most 500 meals, and never over a record already there). A meal from
  before is written only once HyperShop has seen that nothing is under its id; where it cannot see, it is held back and
  the page says so.
- **Off**: nothing more is written. What was shared stays in Health Connect; it is not removed.
- **A record HyperShop already wrote is kept true**: if its meal is changed or deleted while sharing is off, that is
  sent when sharing is next on. A meal first logged while it was off is not.
- **"Remove from Health Connect"**, confirmed: turns sharing off and deletes the records HyperShop wrote, by their ids,
  and nothing else. It says "removed" of what it saw go, and says so when it could not check that nothing is left. Or
  "Open Health Connect" to manage them there.
- **Permission taken away** (in Health Connect or Settings): nothing is sent, nothing is lost, the page says so and
  offers "Allow again". It is never asked for unprompted.
- **Not there** (no Health Connect, or it needs an update): the switch is disabled and the page says why.

## What is kept (schema v24, additive)

Two tables. Neither is in a backup file; no existing table, column or row changes.

`HealthSharing`, one row: `enabled`; `stoppedBy` (why it was turned off for you: a restore); `lastSyncAt`,
`lastResult`; `verified` (whether a look has shown HyperShop a record of its own); `generation` (which log this is: it
goes up at a restore, and when the database turns up on another install).

`HealthLedger`, a row for each meal that has been marked to share, by `mealId`:

| Column | Meaning |
|---|---|
| `pending` | there is something to do for this meal |
| `insertOnly` | it was marked by "Share earlier meals": write it only if no record is there |
| `owned` | only this install, in this log, has ever written this record: the meal was logged here with sharing on, or nothing was there when it was first written. A restore ends it |
| `hc`, `hcVersion`, `hcExport`, `hcEnd` | what Health Connect is known to hold of it: `NONE`, `PRESENT` (which version of the meal, under which `clientRecordVersion`, ending when), or `REMOVED_OUTSIDE`. `hcVersion` is null for a record that is there and not known to be any state of this log's meal |
| `tryOp`, `tryVersion`, `tryExport`, `tryEnd` | the write or delete last let through and not yet confirmed |
| `failures`, `retryAt`, `error` | how often it has failed, and not before when to try again |
| `skipped` | why nothing is written for the meal as it is: `NO_FIGURES`, `OUT_OF_RANGE`, `BAD_ID`; `CONFLICT` (a record is there that is not this install's last write); `UNVERIFIED` (what is there cannot be seen) |

## The sync

**State, not a queue of operations.** A mark says "look at this meal"; what to do is worked out from the meal as it is
when the sync looks, and the ledger. So there is no stale edit to arrive late: an edit, a delete and an undo in any
order end as whatever the meal is at the end.

**One rule for what may be touched.** A record is written over or deleted only when it is the very record this install
last wrote: under the version the ledger noted, for a known state of this log's meal. Anything else that is there is
someone else's to keep (an earlier install's, a newer log's, nobody knows whose): it is left as it is, and the page
says one is (`CONFLICT`). It is never gone above, however low its version. And where HyperShop cannot see what is
there, it sends nothing that could land on top of it (`UNVERIFIED`).

1. **Mark, in the meal's own transaction.** `MealLog.log`, `edit`, `delete`, `restore` and `undo` mark the meal as they
   write it: when sharing is on, or when the ledger already has a row for it. `log` also notes that the record is this
   log's own (`owned`): its id was made a moment ago, so nothing can be under it. A process death after the commit
   loses nothing.
2. **One pass at a time** (a mutex), in batches of 50, at most 10 batches a pass, under the log (`generation`) it
   began with. A pass needs: sharing on, Health Connect there, the permission held, the app in the foreground.
3. **Look**: HyperShop's own records, by data origin. For a batch of `owned` meals, over the times this install put
   them at. If any meal in it is not `owned`, over **everything** HyperShop has there: such a record may be at another
   time than the meal now is. A record that is found is there. One that is not found counts as "not there" only once a
   look has shown a record of ours (`verified`), and for a meal that is not `owned` only from a look over everything;
   otherwise nothing is concluded. A Health Connect that lets an app look and shows it nothing is the same as one that
   refuses.
4. **Decide**, for each meal (`HealthPlanner`, pure):

   | The meal | What is seen | Done |
   |---|---|---|
   | any | the ledger says a record was there, it is **not there**, and no delete of ours was under way | `REMOVED_OUTSIDE`: not written again, by an edit or by "Share earlier meals" |
   | should have a record | the write last let through, **already there** (the process died before it was noted) | confirmed, nothing sent |
   | should have a record | **our last write** | written over, one version above it at least |
   | should have a record | **another record** (any version, higher or lower) | left; `CONFLICT` |
   | should have a record, `owned` | nothing, or cannot look | written |
   | should have a record, not `owned` | **nothing**, by a look over everything | written; it is `owned` from then on |
   | should have a record, not `owned` | **cannot look** | held back; `UNVERIFIED`, until a look has shown a record of ours |
   | `insertOnly` | a record | left as it is, and noted. Not a conflict: it was asked only to fill what is missing |
   | should have none | **our last write** | deleted |
   | should have none | **another record** | left; `CONFLICT` |
   | should have none, `owned` | cannot look, and one was or may have been written | deleted |
   | should have none, not `owned` | cannot look, and one is known to be there | held back; `UNVERIFIED` |
   | should have none | nothing, or nothing known | nothing |

   Where there is no version above our own last write (it is the highest there is), nothing is sent: a version is
   never wrapped round.
5. **Let each call through, singly** (`admit`). Immediately before every call that changes Health Connect (the
   deletes, then the writes, and each record sent on its own after a batch is refused): the app still on the screen,
   Health Connect there, the permission held; then, in one transaction, the switch still on, the log still the one the
   pass began under, and each meal still exactly the row that was read. A meal that is not is left out (whatever
   changed it has marked it again). In the same transaction the attempt is noted (`tryOp`, `tryVersion`,
   `tryExport`). If the switch, the foreground or the log has gone, nothing more is sent. A version is never used for
   two different contents.
6. **Look again, then confirm.** A write is confirmed when the record is there under the version sent; a delete when it
   is gone. If what is there is above what was sent, the write was not taken or was written over: it is **not** called
   done and not sent again above it (`CONFLICT`). Confirmed in one transaction that also asks whether the meal is still
   the row that was sent and the log still that log. Whatever stopped a pass, what Health Connect had already taken is
   noted as taken.
   More marked than a pass takes (500) is not a failure: the pass says there is more, and the next goes on.
7. **Failure.** Not reachable or refused for now: `failures` goes up and `retryAt` is set (1 min, 5 min, 30 min, 2 h,
   12 h), the pass stops, and nothing spins: only the three triggers above start another, and only "Sync now" ignores
   `retryAt`. A record Health Connect will not take is retried on its own, so one bad record holds up nothing else.
   Permission gone: the pass stops, nothing counts as a failure.
8. **Nothing wakes itself.** The sync is woken by a write to the ledger, and writes to it. So a pass that ends where
   the last one did writes nothing: a Health Connect that says the permission is held and then refuses every call is
   asked twice, not without end.

**What a check before a call cannot do.** The check and the call are not one act: Health Connect is another process.
A restore, an edit or the permission going in the instant between the last check and Health Connect taking the call
is not stopped. The call is then noted as what it is, a record that is there (after a restore: not this log's own,
and of no known version of its meal), and never as up to date.

**The version.** `clientRecordVersion = (updatedAt in ms << 20) | version`, which only goes up for a meal on one
phone (`updatedAt` never goes back, `version` always goes up, and is under 2^20). The ledger keeps what it last wrote,
and a write goes one above that where the meal's own is not already higher. It is never raised above a record that is
not ours.

## Where HyperShop cannot look

Reading back its own records with only the write permission is how the platform is understood to work; it has not
been run on a phone. Where it is refused, or allowed and empty (`verified` is not yes; the page says "HyperShop can't
check what Health Connect holds here"):

- **A meal logged now is shared and kept true as ever.** Its record is `owned`: nothing can be under an id made a
  moment ago but what this install writes. A write or delete of it is taken as done when Health Connect accepts the
  call.
- **A meal from before is not shared**: one restored, one logged while sharing was off, one marked by "Share earlier
  meals". Something may be under its id, and it cannot be seen. It is held back (`UNVERIFIED`) and the page says so.
  It goes by itself once a look has shown a record of ours, which happens as soon as a meal logged now is found there.
- A record removed in Health Connect cannot be seen to be gone, so a later change to that (owned) meal writes it
  again. An unchanged meal is never re-sent either way.
- "Remove from Health Connect" deletes what the ledger knows by id, and says that it could not check that nothing is
  left.

No read permission is asked for to get round this. Health Connect has none narrower than "read nutrition", which is
every app's; holding that to be sure of our own would be the wrong trade. What cannot be verified is withheld.

## Restore, reinstall, another phone

- **A backup file holds none of this**: not the switch, not the ledger. Restoring one **turns sharing off** (in the
  restore's own transaction), drops every mark, and makes it another log (`generation`): a pass under way sends nothing
  more. The ledger keeps that a record is there and under which version; it forgets which version of the meal that
  was, and that the record is this log's own. Nothing is sent because of a restore, older, newer or empty. The page
  says why it is off.
- **Health Connect is not rewritten to match a backup, even by a later change.** A restored meal is not known to be
  newer than the record shared from the log that was, whatever is done to it afterwards: change it or delete it, and
  the record is left as it is and counted on the page (`CONFLICT`). A meal logged after the restore is this log's own
  and goes as ever. To make Health Connect match the log: "Remove from Health Connect", then "Share earlier meals".
- **A system restore, a transfer to another phone, a reinstall** (the database arrives without this phone's marker
  file, `checkEpoch`): sharing is off and the ledger is emptied, since it described another install's Health Connect.
  What an earlier install left there is found by the look over everything, and left: not written over, not deleted.
- **Health Connect reset, or a record deleted there**: respected. Seen at the next change to that meal, and not
  written again.

## "Remove from Health Connect"

Sharing goes off first. The ids are those the ledger says were or may have been written **and** those a look finds,
together; each is a meal record's id (`hypershop.meal.1.` and a UUID) or it is not named. Deleted by id, in batches of
50. Every call is let through on its own first (`admitRemoval`): the app on the screen, Health Connect there, the
permission held. That is the call for a batch, each single call after a batch is refused, and the second look at the
end. Where one is not let through the removal stops there: what Health Connect has taken is noted, what was never
asked about is kept as it was, and it is not complete.

- The ledger forgets a record only when Health Connect took its delete and it is not seen afterwards.
- One whose delete is refused (it may not be there; what a delete of a missing id does is not documented), or that is
  still seen afterwards, is **kept** in the ledger, and counted as possibly still there.
- One the ledger knew that a believable look did not find before anything was deleted was removed in Health Connect by
  its owner, and is noted as that. A look that shows nothing without ever having shown anything is not believed: the
  known ids are deleted by id all the same, and none is put down as removed by its owner.
- It is **complete** only when a look that can be believed shows nothing of HyperShop's left and nothing is kept.
  Otherwise the page says how many were removed, that it could not check, and to look in Health Connect.

## Invariants

1. Off by default; on only by the switch, which is also the only thing that asks for the permission.
2. Only the meal log is shared: one record per logged meal with a complete figure. Nothing is derived from the list,
   the plan, "cooked", "ready to cook" or the freezer.
3. Absent is never 0, and 0 is never absent. Nothing is clipped.
4. A record is made from the meal's snapshot and portions, and from nothing else.
5. Nothing before sharing was turned on is sent, unless "Share earlier meals" was asked and confirmed; and then only
   where it is seen that nothing is there.
6. A record is written over or deleted only when it is this install's own last write. Never by date, never another
   app's, never a record whose id is not a meal's.
7. A record removed in Health Connect is not written again, where that can be seen.
8. A restore never turns sharing on, never sends anything, and ends every claim that a record is this log's own.
9. One pass at a time; each call is let through on its own, noted before it is made and confirmed after; a version
   means one content; a write that was not taken is never called done.
10. No figure, name or id of a meal is logged, and none leaves the phone except into Health Connect.
11. No advice, no target, and nothing in HyperShop changes because of what is shared.

## Limits

- Not run on a phone: everything here is JVM evidence against a fake Health Connect (`docs/reports/stage-4c.md`).
- Strict on purpose: after a restore or a reinstall, a meal that was shared before is not updated in Health Connect by
  changing it here; it is counted as left alone until "Remove from Health Connect" and "Share earlier meals". On a
  new install with an empty Health Connect, "Share earlier meals" waits until one meal logged now has been seen there.
- Where HyperShop cannot read back its own records, meals from before are never shared.
- The check before a call and the call are two acts: see "What a check before a call cannot do".
- A look over everything reads at most 5,000 of HyperShop's records; past that it counts as not being able to look.
- "Not there" rests on Health Connect showing an app all of its own records once it shows it any. Its pages say an app
  has no limit on reading its own data; if a phone hid some, a meal from before could be written over one.
- Health Connect's own day totals add every app's nutrition together and may put a meal eaten at exactly 00:00 on the
  day before (its record starts at 23:59). The contract tells a reader to go by the end time.
- A change made while the app is closed cannot happen; a sync that failed waits until the app is next opened.
- A record removed in Health Connect stays removed for good; there is no "share it again" for one meal.
- "Sync now" tries everything that is waiting, at most 500 meals a pass; the rest goes on the next.
- A process that dies between Health Connect taking the first write of a meal logged now and the ledger noting it,
  with the record then removed in Health Connect before the app is next opened, writes it once more.
