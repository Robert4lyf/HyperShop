# Stage 4A follow-up: remembered ingredient corrections

1 January 2027. Branch `claude/relaxed-allen-xbo2ev`, from `main` at `5cfed0f` (the merge of Stage 4A, #117).
Design: `docs/design/nutrition.md`, "Remembered for other recipes". Two commits: `[4A-7]` (`fb330f6`), and `[4A-8]`,
the fixes to what an independent review of `fb330f6` found ("The review of fb330f6", below). Where they differ, what
is said here is of the second.

## What was built

A correction to a recipe's nutrition is still of that recipe, and is by default. Two kinds can now also be kept for
other recipes, each only when "Remember for other recipes" is ticked on it. The tick is off every time the page opens.

| Kind | Example, as shown before it is kept | Offered when |
|---|---|---|
| Which food a name means | "milk" is Milk, whole, pasteurised, average · UK and metric recipes | a food was chosen on a line whose name the table does not settle |
| What one of something weighs | 1 medium egg = 58 g · Eggs, chicken, whole, raw · edible part · UK and metric recipes | a weight was typed on a line that counts things, or cups or spoons of them, with no weight in the recipe |

What one weighs has a field of its own ("One weighs, g"), filled with the weight typed shared among as many as the line
says, to be looked at and put right. The recipe's total is never what is remembered.

Not built, on purpose: anything of 4B to 4D, a library of your own foods, remembered labels. No permission,
notification, network call, dependency or version was added. The shopping parser, the catalogue, `garmin/`,
`WatchProtocol.kt` and `.github/` are untouched. No paid API call was made and no CI was started.

## The rules, and where each is held

| Rule | Held by |
|---|---|
| Nothing is learnt by saving a correction | the tick is off by default and sends nothing unless on (`NutritionRememberTest`) |
| Only a food for an unsettled name, or the weight of one | `UsualEntry.food` / `.weight` return nothing for any other line; the view model asks `NutritionCalculator.mayRemember` again from the recipe as saved |
| Never from optional, a pinch, "A or B", a label, "not eaten", "count it", a range, a guessed amount, a flagged line, a line with its own weight, a tin/jar/packet, bone/skin/shell, a seasoning, salt, water | `NutritionCalculator.foodScope` / `weightScope`, `UsualEntry.weighable`; `NutritionUsualTest.nothingIsLearntFrom…`, `.onlyWhatTheLineAllowsMayBeRemembered` |
| Exact identity, no aliases | `LineReader.said`: name word for word, plus every word not on a short list of words that say nothing; region; for a weight the food (id, CoFID row, state), unit, size, cut. `NutritionUsualTest.whatALineSaysIsEveryWordNotKnownToSayNothing` |
| A weight in the recipe, then this recipe's correction, then what is remembered, then a typical weight | `NutritionCalculator.line`; `.aWeightInTheRecipeAlwaysWins`, `.whatYouSaidAboutThisRecipeWinsOverWhatIsRemembered`, `.yoursComesBeforeATypicalWeightAndIsSaidToBeYours` |
| In doubt: offered, never applied | `LineMemory.offeredWeight` / `offeredFood`; `.aLineInDoubtIsOfferedWhatIsRememberedAndNeverGivenIt` |
| The edible part, once | a remembered weight is used as it is, like a typical one; no edible proportion after it; none is kept for a with-waste food or line |
| Said to be yours, not measured today | `Caveat.USUAL_WEIGHT` / `USUAL_FOOD`; counted among "amounts estimated from the recipe" |
| A changed table never re-points it | `UsualEntry.isOf` (id, CoFID row, state); `.whatWasRememberedForAFoodTheTableNoLongerHasThatWayIsNotUsed` |
| The agreement to what is left out is to the list as it is | unchanged logic; `.anAgreementToWhatIsLeftOutIsNotStretchedOverALineThatJoinsItByWhatIsRemembered` |
| Nothing of the list | `NutritionUsualStoreTest.rememberedWithACorrection…` (every table, every rev), `NutritionUsualJourneyTest` (list, ticks, revs, week) |

## The cases asked for

All weights are made up for the tests.

| Case | Expected, and what the test saw |
|---|---|
| UK eggs: "2 medium eggs" | asked unaided; with "1 medium egg = 58 g": 116 g, 151.96 kcal, "your usual weight" |
| Two against four eggs, a half, one and a half, a third | 116, 232, 29, 87 g; 58/3 g exactly |
| Large against medium; no size | "2 large eggs", "2 extra large eggs", "2 small eggs", "2 eggs": all still asked; each its own entry |
| Chicken breasts by the count | "2 chicken breasts" 300 g, "3 chicken breasts, diced" 450 g, as Chicken, light meat, raw |
| Raw against cooked | "2 cooked chicken breasts" is the grilled row and is still asked |
| Diced, a cup, against each | "1 cup diced chicken breast" still asked; "1 cup chopped green onion = 50 g" does not answer "finely sliced", "packed", unsized, a tablespoon, four of them, or a metric cup |
| Grams stated | "500g chicken breast" 500 g, no word of yours; "2 x 170g chicken breasts" 340 g; "(about 300g)" still asked, yours offered; "1 cup … (60g)" 60 g |
| A correction of this recipe | 410 g typed beats 2 × 150; skimmed chosen beats "milk is whole milk"; forgotten, the recipe's own stand |
| An unrelated food | "2 potatoes", "8 tortillas", "2 turkey breasts", "2 duck eggs": exactly as unaided |
| Optional, a pinch, one of two | no tick offered, nothing applied, `mayRemember` false |
| A table that moved | same version bump: still applies; another CoFID row or state under the id, or the food gone: asked again; the name learnt by the table: the table's reading |
| Hand-made entries | another food under the line's key, two entries for one thing: neither used |
| Partial and unknown | a recipe with one line answered is still "Partial estimate", every other line as it was; nothing remembered → identical to before |
| Typical weight | an onion is 143 g unaided, 2 × 180 with yours, and "2 large onions" still the table's 300 g |

## The fifteen recipes

`docs/reports/stage-4a-remembered-coverage.md`, written by `NutritionCoverageTest`.

- **Unaided, unchanged**: 78 counted, 41 left out, 10 nothing in it, 57 asked, none complete. The regenerated
  `stage-4a-coverage.md` is byte for byte the one committed with Stage 4A.
- **With eight simulated answers ticked** (a chicken breast, a tortilla, an egg, a large egg, "milk", "pepper", a cup
  of chopped green onions, a tablespoon of brown sugar): 85 counted, 42 left out, 49 asked; one recipe of fifteen with
  nothing asked.
- **Repeat questions genuinely avoided among the fifteen: 0.** All eight lines answered are the lines the answers were
  given on, which a correction of that recipe alone would also have kept answered. No two of the 57 say the same thing
  the same way: "4 eggs beaten" and "1 large egg"; a cup of green onions "chopped" and "finely sliced"; "2 tbsp milk"
  and milk with a note about making it dairy-free.
- **Seven lines written for the test** that say those things in other amounts ("2 eggs", "3 chicken breasts, diced",
  "300ml milk"): 7 asked unaided, 7 answered. **Thirteen that only look the same**: none changed; one offered.
- **Still asked (49)**: 16 names the table doesn't know; 10 "A or B"; 7 with no amount; 6 that need the weight of one
  and could be remembered once said; 4 "which one?" that could be remembered once chosen; 6 ranges, doubts and a
  weight in its shell. (After the review below, "¾ cup finely chopped yellow onion, (from 1 small yellow onion)" has
  another amount on it and is in doubt: it moved from the first of those groups to the last. No count changed.)

So this does not make the audit look better, and should not: the saving is the question not asked the next time a
recipe says "2 eggs", not a higher count today. How often that happens depends on how recipes word things, and is
not measured here. Nothing in this says an estimate is accurate.

## Storage, migration and backup

| | |
|---|---|
| Schema | v21 → v22. `MIGRATION_21_22` creates one table, `NutritionUsual(key TEXT PRIMARY KEY, entry TEXT, updatedAt INTEGER)`. No existing table or row is altered. `22.json` is committed |
| Tested | a v21 file with a recipe note (rating, notes, method, nutrition corrections), a freezer row and Meta becomes v22 with each as it was and no remembered row; then opened by Room as the app opens it, and written to. The two whole-chain opens of `MigrationTest` (v1 and v2 to now) include the new step |
| Bounds | 500 entries; 2,000 characters each; one of something at most 5 kg; names, marks and ids by pattern |
| Read | a row that does not read back, or is under a key that is not its own, is ignored and never stops a recipe opening; two for one thing: neither |
| Backup | written under `nutritionUsual`. Older app, newer file: the key is ignored, everything else restores. Newer app, older file: restores with nothing remembered, replacing what the phone had, as a restore does for everything. The backup format version is unchanged (additive key, as the freezer and nutrition corrections were) |
| Refused whole, before any write | a duplicate, a row that is not JSON or not an entry, one under another key, a path for a key, a negative or absurd weight, a packet for a measure, SQL in a name, an unknown version, megabytes of padding, 501 rows (`NutritionUsualStoreTest.aBackupCarriesIt…`) |
| Concurrency | a change to what is kept about a recipe is read, decided and written in one Room transaction, against what its page showed; a correction and what is ticked with it together or not at all; a tick, a change, a forget and a reset each compare what is kept to what the screen saw; twelve corrections at once to twelve lines are all kept |

## The review of fb330f6

Four gaps, each reproduced by a failing test on `fb330f6` before it was fixed. No feature was added.

| Found | Reproduced on `fb330f6` | Now |
|---|---|---|
| **1. A save was read, checked and written in three steps.** The view model read the recipe, checked what was ticked, read again, and the store wrote all that is said about the recipe in place of what was kept, with no look at what was remembered. Between them another screen's correction could be lost, and a remembered value written over unseen | A store test doing what the view model did, with another screen's write in between: the other correction gone (2 expected, 1 kept), and a remembered 61 g written over by 58 | One transaction, `ListRepository.changeNutrition`: read, decide, write. The page says what it showed (`LineSaid`: the recipe, what was kept about the line, and for each thing ticked what was remembered for the same thing or that nothing was). Anything else found, and nothing is written, the correction included: "That has changed since. Look again." Ticking over something remembered says so first ("In place of 1 medium egg = 61 g") |
| **2. The page for one remembered thing followed the list.** It found its entry by key each time it was drawn, and kept what was typed. With the entry changed underneath, Save and Forget named the new one, so the store's own check passed | Two UI tests: Save after a change underneath named 61 g, not the 58 g the page opened on; the same from a recipe's line | The page holds the entry it was opened on; "Forget all" holds the list it was asked about; a line's page holds the line (by what it is known by, not its place) and what was kept about it, and closes if the line goes. The store refuses what is behind |
| **3. What was offered outlived the food it was for.** "Use your usual: 150 g each, 300 g" stayed with another food chosen on the page, and 300 g it had put in stayed too | A UI test: the offer still there after choosing turkey | Offered only for the food the page stands at. Choosing another takes back a weight the offer put in, and unticks Remember |
| **4. So many parts read as so many whole ones.** "2 chicken breasts (halves)" had the scope of two chicken breasts | A core test: scope expected none, was "chicken breast, each, 2" | A count of parts has no scope at all: not learnt from, applied or offered (`LineReader.countsParts`). Another amount on the line ("2 onions (3 if small)") is a doubt: offered only. Real fractions are kept: "½ chicken breast", "1 1/2", "half a", "half a dozen eggs", "two eggs". Whole things cut afterwards are still whole ("halved", "cut in half", "cut into 8 strips"). A part in the name ("chicken breast halves") is its own thing |

New and changed tests: `NutritionUsualTest.soManyPartsAreNotSoManyWholeOnes…`; `NutritionUsualStoreTest.aChangeIsDecidedFromWhatIsKeptWhenItIsWritten…`
and `.whatIsTickedIsKeptOnlyAgainstWhatTheScreenSawRemembered…` (expected nothing and found something; expected one
value and found another; expected one and found it forgotten; two ticked and one behind; a reset from a list that is
behind); `NutritionRememberTest` +7 (the stale page from the list and from a line, the offer and the other food, what
a Save carries, what a tick replaces, a line's page that closes, the reset's list); `NutritionUsualJourneyTest`'s
second test, through the view model: seven stale saves, each refused whole and each saying the same short thing, and
two corrections at once both kept.

The audit is as it was: unaided 78/41/10/57, with the eight simulated answers 49 asked, **0 repeat questions avoided
among the fifteen**. One line moved between two groups of what is still asked (above).

## What was run

`HYPERSHOP_SKIP_WATCH=1 tools/verify.sh`, whole, on the code of `[4A-8]` as committed: **all checks passed**. (`[4A-7]`
had passed it twice, with 1,543 tests.)

| Step | Result |
|---|---|
| ktlint, from scratch | clean |
| `:core:test` | 458 tests, 0 failed |
| `:extract:test` | 69, 0 failed |
| `:claude:test` | 50, 0 failed, 3 skipped (they need a key; none is here, and no paid call was made) |
| `:data:testDebugUnitTest` | 221, 0 failed |
| `:app:testDebugUnitTest` | 755, 0 failed |
| `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease` | built |
| Release guards, catalogue, nutrition reference, merged manifest (debug and release), secrets scan, main-thread collectors, golden checksum, protocol parity, sync model | passed |
| Watch compile | skipped (`HYPERSHOP_SKIP_WATCH=1`) |

1,553 tests in all; 49 of them new since Stage 4A (`NutritionUsualTest` 18, `NutritionCoverageTest` +1,
`NutritionUsualStoreTest` 9, `NutritionRememberTest` 18, `NutritionUsualJourneyTest` 2, and the migration lists of
`MigrationTest`), ten of those for the review. **No flaky test** was seen in any of the three whole runs;
`DiscoveryTest` (KNOWN_ISSUES 75) passed each time.

Two things about the runs themselves:

- Maven Central refused this container (HTTP 429, `retry-after` about three hours) before the Robolectric runtime
  was fetched. The runs used a Gradle init script outside the repository that asks Google's mirror of Maven Central
  first. Same artifacts, frozen versions, nothing committed (KNOWN_ISSUES 77).
- A whole run re-records every screenshot. `item-summary-light.png` came out different and two `recipe-dice-*.png`
  appeared; none has anything to do with this change, and they were put back and not committed.

## What was not verified

- **No phone.** Robolectric on the JVM only. Not seen: TalkBack reading the tick and the preview, a real keyboard
  over "One weighs", rotation, a device's dark theme. Screen sizes were 360 × 740 dp, and 320 × 568 dp at 200% text.
- **Instrumented tests** were built (`assembleDebugAndroidTest`), not run. **CI** did not run, as asked.
- **No watch compile** (`HYPERSHOP_SKIP_WATCH=1`); the watch app and the protocol are unchanged and the parity check
  passed.
- A real upgrade of an installed app from v21, and a real backup file from the released build: the migration and
  the backup were tested on files made by the tests from the exported schemas.
- How many questions it saves in use. See above.

## Screenshots

`docs/screenshots/`: `nutrition-remember-light.png` (the tick, what one weighs, what will be kept),
`nutrition-remember-small-large-text.png`, `nutrition-usual-line-light.png` (a line counted by what is remembered),
`recipe-nutrition-usual-light.png` (another recipe, not asked), `settings-usual-row-light.png`,
`usual-foods-light.png`, `usual-foods-change-light.png`, `usual-foods-small-large-text-dark.png`,
`usual-foods-change-small-large-text-dark.png`. `nutrition-editor-light.png` changed: the tick is now on it.

## Limits

KNOWN_ISSUES 76. In short: exact matching saves less than a looser one would and is wrong less; labels are not
remembered; a food choice is forgotten, not edited; one region for metric and British imperial.
