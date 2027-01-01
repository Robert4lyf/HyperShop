# HyperShop → Health Connect: what a reader can rely on (contract 1)

For BangGym's reader. What HyperShop writes, exactly. Design and reasons: `docs/design/health-connect.md`. Constants:
`android/core/src/main/kotlin/com/robert4lyf/hypershop/core/health/HealthContract.kt`.

## Finding the records

| | |
|---|---|
| Record type | `NutritionRecord` |
| Data origin | **either** `com.robert4lyf.hypershop` (a release build) **or** `com.robert4lyf.hypershop.debug` (a debug build, which is what an APK built with `assembleDebug` installs as, Obtainium's included) |
| `metadata.clientRecordId` | `hypershop.meal.1.` + the meal's id: a UUID in canonical form, lower case, 36 characters (`[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}`), and nothing after it |
| Contract version | the `1` in that prefix. A different number is a different contract: ignore what you don't know |
| `metadata.clientRecordVersion` | goes up whenever the record is rewritten. Compare it only with another record of the same `clientRecordId`; don't decode it |
| `metadata.recordingMethod` | manual entry |
| `metadata.device` | none |

Read with a data-origin filter for **both** packages, and take only ids that are the prefix and a UUID as above: no
other form of id has ever been written, and HyperShop itself treats anything else as not one of its meal records. One
record is one meal event; the same recipe eaten twice in a day is two records with two ids.

**The same meal can be under both origins.** A backup made by one build and restored in the other carries the meals'
ids with it, and each build writes only under its own origin and cannot see or remove the other's. So: **count a
`clientRecordId` once.** Where one id is under both origins, take the record with the higher `clientRecordVersion`
(the later write) and ignore the other. Never add the two.

## Time

| | |
|---|---|
| `endTime` | when it was eaten, to the whole minute |
| `startTime` | `endTime` − 60 seconds. It means nothing; a record needs an interval |
| `endZoneOffset`, `startZoneOffset` | both the wall clock's UTC offset where and when it was eaten |

**The day a meal belongs to is the local date of `endTime` at `endZoneOffset`.** Nothing else: not `startTime`, not
the reader's own zone, not a Health Connect period bucket.

- Eaten at 00:00: `startTime` is 23:59 the day before, and the meal is the new day's.
- The night the clocks go back, the two 01:30s differ by their offset. The night they go forward, 01:30 does not occur.
- A phone since moved to another zone changes nothing: the offset is the one recorded.
- `endTime` is never in the future when written, and neither is `startTime`.

## Figures

| Field | Unit | |
|---|---|---|
| `energy` | kilocalories | what was eaten at that meal: one portion × portions |
| `protein` | grams | |
| `totalCarbohydrate` | grams | by weight (not "as monosaccharide") |
| `totalFat` | grams | |
| `dietaryFiber` | grams | AOAC |

Every other field is null: `name`, `mealType` (unknown), sugar, salt, all the rest.

- **null means not known, or known only in part.** Never treat it as 0.
- **0 means nought**, known.
- Each field stands alone: a record may have `energy` and no `dietaryFiber`.
- Every record has at least one of the five. A meal with none has no record.
- A value is 0 to 100,000: the exact amount eaten, as the nearest double. It is not rounded for display (a third of
  400 kcal is 133.33333333333334) and never rounded down to 0. Nothing is clipped: a meal with a figure past 100,000 is
  not written at all.
- **They are estimates from ingredients**, not measurements. Health Connect has no field to say so; this sentence is
  the only place it is said.

## What is missing

- Meals logged before sharing was turned on (unless backfilled), and while it is off.
- Meals from before that HyperShop held back because it could not see what was already under their ids.
- Meals with no complete figure.
- Anything not logged in HyperShop. Buying, planning, cooking and freezing write nothing.

**So a day's sum is "logged in HyperShop and known", never "all that was eaten".** For each field, count the records
that have it beside the sum: five meals with energy and three with fibre is a fibre total of three meals. Do not
show a day as complete, and do not compare it with a target as if it were.

## Change

- A changed meal (time, portions, figures) is the same `clientRecordId` rewritten with a higher version. Its time can
  move to another day.
- A deleted meal's record is deleted. So is the record of a meal whose figures stopped being known. A record can come
  back (an Undo).
- A record the user deletes in Health Connect is not written again.
- After a restore of a HyperShop backup, or a reinstall, Health Connect keeps what was shared before. It is not
  rewritten to match, and a later change or deletion of such a meal in HyperShop does not touch its record either. So a
  record can be of a state of the meal that HyperShop's own log no longer shows, and a meal deleted there can still
  have one. HyperShop tells its user; the records carry no sign of it.
- Writes happen only while HyperShop is open, so a record can lag the log. Read by time range each time (or use
  Health Connect's change tokens); do not assume a record seen once is still there or unchanged.

## For the reader's own totals

Health Connect's aggregates add every app's nutrition together (nutrition is not de-duplicated) and attribute by
their own rules; with both HyperShop builds installed at some time they can hold the same meal twice. To use
HyperShop's figures: read the raw records of both origins, keep each `clientRecordId` once (above), attribute by the
rule above, and sum only the non-null fields. If the user also logs food in another app, that is theirs to decide; HyperShop's records
say nothing about it.
