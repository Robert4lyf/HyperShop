# Stage 4A: recipe nutrition, the foundation

31 December 2026. Branch `claude/trusting-archimedes-tt94gv`, from `main` at `719a535`. Design:
`docs/design/nutrition.md`. Sources and licences: `nutrition/SOURCES.md`.

This report covers the first four commits (`[4A-1]` to `[4A-4]`, head `7e46f38`), the follow-up to the owner's
review of them (`[4A-5]`, head `566708c`), and a last correctness pass after the review of that (`[4A-6]`). Where they
differ, the figures here are the latest.

## What was built

1. `[4A-1]` A food table of CoFID 2021 foods, separate from the shopping catalogue, generated from the published
   workbook and checked by a second, independent reading.
2. `[4A-2]` A pure Kotlin calculator in `:core`: a saved recipe as written, and what you said about it, in; an exact
   estimate out, with every line counted, left out for a stated reason, or asked about.
3. `[4A-3]` Your corrections kept with the recipe's library entry (`RecipeNote.nutrition`, schema v21).
4. `[4A-4]` A small card on a saved recipe's page and a review behind it.
5. `[4A-5]` The follow-up: typical weights from USDA FoodData Central, carbohydrate by weight, fibre on one basis,
   wording that claims no more than is known, and lines left out by the app that are listed and agreed to once.

Not built, on purpose: anything of 4B to 4D (portions eaten, snapshots, Health Connect, BangGym, the watch). No
permission, notification, log, network call, dependency, server or API model was added. `garmin/`, `WatchProtocol.kt`
and `.github/` are untouched. No paid API call was made and no CI was started.

## The correctness pass (`[4A-6]`), after the review of `566708c`

| Found | Done |
|---|---|
| The agreement to "left out" was to the recipe only, so a line that came to be left out later (a "not eaten" or "count it" taken back, a table that reads a line another way) inherited an approval nobody gave | The agreement is to the exact list: `RecipeIdentity.omittedHash` over the recipe, the food table's version, and each left-out line with its reason. Any other list is not agreed, the whole of it is asked again, and nothing is settled meanwhile. A stale agreement from the screen is refused and said. Backup and restore carry a valid one; one that could not be a hash is refused |
| The agreement sat above the lines it was about | It is under them |
| The headline printed "0 kcal" / "0 g protein" where only traces were known | "a trace of energy", "a trace of protein"; spoken the same |
| With neither energy nor protein known, the card said "Not worked out yet" and hid known fat, carbohydrate and fibre | "Partial estimate: energy not known · protein not known", and Details show what is known |
| A weighed seasoning skipped the reader's doubts and "A or B", and one that was ambiguous or could not be weighed safely was dropped as "left out" | A seasoning the recipe weighs goes on like any other line: asked where anything else would be, counted with its caveats (amount guessed, edible part). Unweighed tiny seasonings are still left out and listed |

Also three names ("chillies", "red chillies", "green chillies"), found by the tests above; each an existing row.

**Coverage did not change**: the fifteen recipes are still 78 counted, 41 left out, 10 nothing in it, 57 asked. None
of them weighs a doubtful seasoning.

New cases (`NutritionCalculatorTest`, `NutritionTextTest`, `NutritionCardTest`, `NutritionJourneyTest`,
`NutritionStoreTest`):

| Case | Expected |
|---|---|
| Cheddar, cumin, optional parmesan, potatoes; parmesan "not eaten"; the one-line list agreed | settled; holds when the potatoes are weighed (complete) |
| …"not eaten" taken back | two left out, **not agreed**, both listed again; the token is the unaided one |
| Both agreed, then parmesan "count it" | not agreed |
| The recipe edited (150 g cheddar) | not agreed |
| The same table under another version | not agreed, another token |
| Nothing left out | no token; a kept agreement is not one |
| `omittedHash` | the same in any order; different for a line fewer, another reason, another occurrence, another table, another recipe |
| Kept text | 32 hex or refused ("", "yes", upper case, a path); the earlier draft's `omitted` key is ignored and the rest kept |
| "10g paprika or cayenne pepper"; "15g fresh coriander or parsley" | asked: one of two |
| "10g mustard" | asked: which one? (mustard, wholegrain) |
| "1 tsp mustard"; "salt and pepper, to taste"; "2 garlic cloves or 1 tsp garlic granules" | left out, listed |
| "20g fresh ginger", amount guessed by the reader; "2 garlic cloves", guessed | counted, marked amount guessed (and typical weight) |
| "1 red chilli (about 15g)"; "2 x 15g red chillies" | 13.05 g eaten (0.87); 6.786 kcal |
| "5g chilli flakes" (no figures in the table) | counted; every nutrient unknown; nothing shown as 0 |
| Made-up table: energy "Tr", protein "N", fat 5 | "Partial estimate: a trace of energy · protein not known"; fat "About 1.3 g" |
| …energy and protein "N", fat 5, fibre 2 | "Partial estimate: energy not known · protein not known"; fat and fibre shown |
| …no figure at all | "Not worked out yet"; no figures |
| "100g olive oil" (real table: protein "Tr") | "About 225 kcal · a trace of protein"; no "0 g protein" |
| The review screen | the agreement's top is at or below the last left-out row's bottom; the tap sends the shown list's token |
| An agreement kept for another list | card "Estimated so far", "2 left out", no Undo; the button offers the list of two |
| Through the app | potatoes weighed → "Estimated so far: 537 kcal · 39 g protein", "1 left out" → agreed → "About 537 kcal · 39 g protein" |
| View model, a token that is not the list now | nothing kept; "What is left out has changed. Look again." |
| …then the recipe edited (2 tsp cumin) | the agreement is kept and does not apply: one left out, not agreed |

## What the review asked for, and what was done

| Asked | Done |
|---|---|
| "At least" is not a lower bound when ranges and midpoints are in it | Gone. `Coverage`: "About" (complete), "Estimated so far" (lines left out, not agreed), "Partial estimate" (a gap), "not known" (no figure). `NutritionText.summary` |
| 0 shown when every counted line lacks the nutrient | "energy not known"; never 0. Details already said "Not known"; the headline now does too |
| Traces separately | `NutrientTotal.traces` and `known`; a nutrient with only traces reads "A trace" |
| Don't call it complete with optional, garnish or seasoning lines unconfirmed | Those are "left out, not settled": the estimate is `SO_FAR` until agreed |
| Distinguish explicit exclusions and true zero from omitted or unknown | `Skip.settled`: not eaten, and salt/water (all noughts), are settled and listed apart from what the app left out |
| A weighed seasoning with no CoFID value stays unknown, not a skip | Counted; its missing figure is `Share.Unknown` and the nutrient is partial ("10g paprika") |
| No confirming spices one by one; a visible list and one opt-in | "N left out" on the card; a "Left out" section in the review; "These are fine to leave out", once, tied to the recipe as it is |
| CoFID carbohydrate (monosaccharide) and label carbohydrate (weight) not added as-is | Converted first: starch ÷ 1.10, the rest ÷ 1.05 (user guide p. 16). Source cells kept (`carbohydrate_monosaccharide_g`, `starch_…`, `total_sugars_…`). No starch figure: unknown |
| NSP fibre separate from AOAC and label fibre | Fibre is AOAC only. An NSP-only food has no fibre figure (nought by NSP stays nought) |
| Remove FAO densities; use CC0 FoodData Central portions, by FDC id, exact food/state/portion/size | Done: 102 portions of 53 foods, by FDC id and wording, generated and verified. FAO rows deleted |
| Edible already: no double deduction | A portion weight is never multiplied by CoFID's edible proportion (tested on onion 0.90, carrot 0.71) |
| Sizes where supported; nothing invented for chicken cuts | A size on the line matches that size only; no portion for chicken, fish fillets, potatoes |
| Explicit gram measure wins | Unchanged order, now tested against portions ("1 onion (about 200g)", "2 tbsp (30g) butter", "1 cup (120g) flour") |
| UK and US volumes | An American cup is USDA's cup; a metric cup or spoon goes by millilitres. US egg grades for American recipes only |
| Remember a correction for a repeated food/measure/size, if feasible | **Deferred.** It needs its own table, a place to see and reset what is remembered, and backup. Designed in `docs/design/nutrition.md`; the largest remaining saving for UK eggs and chicken |
| Aliases and data for fixture staples, verified CoFID entries only | 12 more CoFID rows, 25 more names. Vegetable stock, curry pastes, fish sauce have no equivalent row and stay asked |
| Re-run the unchanged audit | Below |

## The audit, before and after

The same fifteen recipes (`testdata/eval/basket-2026.json`), unaided, 186 lines. Full tables: `stage-4a-coverage.md`.

| | At `7e46f38` | Now |
|---|---|---|
| Counted | 36 | **78** (27 by a weight in the recipe, 49 by a USDA portion, 2 by CoFID's specific gravity) |
| Left out by the app, listed | 53 | 41 |
| Nothing in it (salt, water) | 10 | 10 |
| Asked about | 87 | **57** |
| Recipes with nothing asked | 0 | 0 |

Asked, by kind:

| | Before | Now | What is left |
|---|---|---|---|
| Needs a weight | 40 | 15 | chicken breasts; eggs in UK recipes; a cup of chopped onion, shredded cabbage, spinach, apple; brown sugar and grated parmesan by the spoon; jasmine rice by the cup; tortillas; half a lemon |
| Not a food in the table | 20 | 16 | vegetable stock (twice), curry pastes, fish and oyster sauce, salsa, strawberry jam by "half a jar", vodka and brandy, heavy cream, avocado oil |
| One of two | 10 | 10 | "semolina or breadcrumbs", "sour cream or Greek yogurt", "cod or other white fish" |
| No amount | 7 | 7 | "olive oil", "red wine vinegar", "avocado", "flour tortillas" |
| Which one? | 5 | 6 | "milk" (three of them), "bacon", "pepper", plum tomatoes, chana dal |
| Flagged by the reader | 4 | 2 | a heaped tablespoon; a 1-inch piece |
| Weight without waste | 1 | 1 | eggs "in shell" |

Friction saved, for example: "1 red onion" (197 g), "4 medium onions" (440 g), "1 red pepper" (119 g), "4 tomatoes"
(492 g), "2 oranges", "1/2 onion", "1 small carrot" (50 g), every garlic clove (3 g each), every spoon of olive or
vegetable oil, "3 tablespoons unsalted butter" (42.6 g), "2 cups flour" (250 g), "1 1/4 cups white sugar" (235 g),
"400ml can coconut milk" (382 g), "2 cups cooked white rice" (316 g), "juice of 2 limes" (88 g), "2 tablespoons tomato
paste" (32 g).

It is not forced further. No recipe of the fifteen has nothing asked: every one has at least one line that is
genuinely the cook's to answer, or a food with no verified row. A typical recipe now asks 2 to 5 things, not 5 to 14.

## Where the figures come from

- CoFID 2021 workbook, SHA-256 `436e9445…e97d`; Open Government Licence v3.0.
- USDA FoodData Central, Foundation Foods (December 2025, SHA-256 `3850de85…d52b`) and SR Legacy (April 2018,
  `b8081729…6fd0`); public domain, CC0 1.0.
- `tools/nutrition/build_reference.py` wrote `reference.tsv` (version `cofid2021-819969d7bbfb`).
- `tools/nutrition/verify_reference.py`: **211 foods, 2,110 figures, each the same as its cell in the workbook; 102
  portion weights, each the same as its row in FoodData Central** (`stage-4a-reference.md` lists every one).
- `NutritionReferenceTest` holds 28 foods' figures typed from the workbook and a dozen portion weights by FDC id.

## The cases, with their numbers

In `NutritionCalculatorTest` (`:core`) unless said. Lines go through the app's own `RuleParser`. Arithmetic is exact.

**The worked recipe**, serves 4: 500 g chicken breast (106 kcal, 24.0 P), 300 g basmati rice (351, 8.1), 2 tbsp olive
oil (30 ml at USDA's 90.7 g per 100 ml = 27.21 g, at 899), a 400 g tin of chopped tomatoes (19, 1.1).

| | Energy kcal | Protein g | Fat g | Carbohydrate g (by weight) | Fibre g (AOAC) |
|---|---|---|---|---|---|
| Batch | 530 + 1053 + 244.6179 + 76 = **1903.6179** | **148.7** (+1 trace) | **34.58279** | rice (83.6 ÷ 1.10 + 0.1 ÷ 1.05) × 3 + tomatoes 3.8 ÷ 1.05 × 4 = **5098⁄21 = 242.76** (not 266.3) | **6.5** |
| Per portion (÷4) | **475.904475** → 476 | **37.175** → 37 | 8.6456975 → 8.6 | 60.69 → 61 | 1.625 → 1.6 |
| ½ and ¼ portion | 237.9522375; 118.97611875 | 18.5875; 9.29375 | | | |
| Cooked for 6 (×6⁄4) | 2855.42685, the portion unchanged | | | | |
| You make 6; 4.5 | 317.26965; 1903.6179 ÷ 4.5 | | | | |

| Case | Input | Expected |
|---|---|---|
| Repeated lines | "100g cheddar" once under one heading, twice under another | 1248 kcal; keys (0 of 1), (0 of 2), (1 of 2) |
| Missing ingredient | chicken + "1 jar tikka masala sauce" | 530 kcal counted, 1 to review, `PARTIAL`; alone: `NONE`, not 0 |
| Unknown, not zero | "200g tofu" | 146 kcal complete; fibre unknown ("N") |
| | "10g chicken stock cube" | energy and carbohydrate unknown; protein 1.54 g |
| | "10g paprika" alone | energy `NONE`; protein 1.41 g; with cheddar: energy `PARTIAL`, protein `COMPLETE` |
| Trace | "100g soy sauce" | fat: 0 known, 1 trace, complete |
| Carbohydrate basis | white sugar | 105.0 ÷ 1.05 = 100 g per 100 g |
| | 100 g sugar + 300 g basmati + a label's 8 g per 100 g on 350 g | 100 + 228 2⁄7 + 28 = 356 2⁄7 g |
| | "20g curry powder" (no starch figure) | carbohydrate unknown, total partial; its 46.6 kcal counted |
| Fibre basis | "200g spaghetti" (NSP 3.7, no AOAC) + wholewheat (AOAC 11.7) | 11.7 g known, 1 unknown, `PARTIAL`; spaghetti alone: `NONE` |
| Alternative measure | "2 cups (500ml) semi-skimmed milk" | 515 g by CoFID's 1.03 → 236.9 kcal, once |
| Range | "100-200g cheddar" | 150 g → 624 kcal, marked; the list buys 200 g |
| Units | "1 lb beef mince"; "8 oz cheddar"; "50ml rapeseed oil" | 1020.6; 943.488; 45.45 g → 408.5955 kcal |
| Raw and cooked | basmati 200 g dry / cooked; chicken 300 g raw / cooked | 702 / 234; 324 / 531 kcal; cooked thighs asked |
| Pulses | "200g chickpeas" | asked, three candidates; dried 640, cooked 258 kcal |
| Drained tins | "1 x 400g tin chickpeas, drained" | 248 g → 319.92 kcal; "(240g drained weight)" → 240 g; no size → asked |
| **Typical count** | "2 onions" | 2 × 143 g = 286 g → 100.1 kcal, FDC 790646, marked |
| | "2 large onions"; "1 small onion"; "1 red onion"; "1/2 onion" | 300; 70; 197; 71.5 g |
| | "2 carrots"; "2 large carrots"; "1 red pepper"; "2 sticks celery" | 122 (medium); 144; 119; 80 g |
| | "2-3 garlic cloves" | 2.5 × 3 = 7.5 g, range and typical weight |
| | "juice of 1 lemon"; "1 lime juiced" | lemon juice 48 g; lime juice 44 g |
| | "1 small tomato" | asked: the source has no small one |
| | "3 eggs", "2 large eggs" | UK: asked. US: 150.9 g; 100 g; "2 extra large" 112 g |
| | chicken breasts, thighs, potatoes, salmon fillets, a tin with no size, a lemon | asked |
| **Typical volume, UK and US** | "1 cup plain flour" | US: 125 g → 440 kcal. Metric: 250 × 125 ÷ 236.5882 = 132.1 g |
| | "2 tbsp butter"; "1 tsp sugar" (US) | US 28.4 g, metric 28.81 g; 4 g |
| | "1 tbsp vegetable oil" | 13.635 g in either |
| | "100ml double cream" | CoFID's 0.94 first |
| | coconut oil, tahini, basmati by the cup, brown sugar, grated cheddar | asked |
| **Explicit weight first** | "1 onion (about 200g)" | 200 × 0.90 = 180 g, not 143 |
| | "2 tbsp (30g) butter"; "1 cup (120g) plain flour" | 30 g; 120 g |
| | your 310 g for "2 onions" | 310 g, yours |
| **No double deduction** | "2 onions" (CoFID edible 0.90); "2 carrots" (0.71) | 286; 122 g exactly |
| | "1 avocado"; "2 bananas" | flesh rows, 136 g; 236 g; the recipe's own "(150g each)" still uses the with-skin row |
| **Left out** | 12 lines: seasonings, optional parmesan, "to serve", salt, water, garlic cloves, cheddar | 423.35 kcal; 8 left out, 2 settled; `SO_FAR`; agreed → `COMPLETE`, same sum; recipe changed → `SO_FAR` again; with a gap → `PARTIAL` whatever was agreed |
| | parmesan "count it"; cumin "count it" | +207.5 kcal; needs a weight |
| | optional line left out by you | settled without the agreement |
| Flags, variants, yield, corrections, bad values | as before | unchanged: "butter or margarine" asked → butter 1488 kcal; lean mince asked; no servings → no portion; corrections 1604.9 kcal; duplicates never guessed across; impossible values refused |

Persistence (`NutritionStoreTest`, `:data`, real Room under Robolectric):

| Case | Expected |
|---|---|
| Potatoes weighed 300 g, 5 portions, left-out lines agreed | 2149.6179 kcal batch, 429.92358 a portion; list tables and `listRev` identical |
| On the list; servings doubled; ticked; unticked; trip finished; on the list twice; taken off | the estimate equal at every step |
| "Add to list" (new copy); rice edited; potatoes edited; put back | applies; applies, portions and agreement fall back; not applied, kept; applies again |
| Delete and Undo; gone for good | back; gone with the note |
| Schema 20 → 21 | every note as it was |
| Backup | carried, agreement included; older file restores with nothing said; eight bad payloads refused |

The app (`NutritionCardTest`, `NutritionJourneyTest`, `:app`, Compose under Robolectric):

| Case | Expected |
|---|---|
| Complete | "About 476 kcal · 37 g protein"; details 8.6 g, 61 g, 1.6 g; source line names CoFID and FoodData Central |
| A gap | "Partial estimate: 476 kcal · 37 g protein", "Review 2 ingredients", "1 left out"; no "At least", no "About" |
| Lines left out | "Estimated so far: …", "2 left out", no review button; review lists them apart from salt; one tap agrees; then "About …" and "Left out: 1 seasoning, 1 optional (agreed)" |
| No figure | "Partial estimate: energy not known · 0.4 g protein"; no "0 kcal" |
| Nothing counted | "Not worked out yet" |
| Typical weight | "Onions, raw · 286 g · 100 kcal · typical weight"; the line's page shows "USDA FoodData Central 790646: Onions, yellow, raw, Onion Edible, 143 g" |
| No portions; your portions | whole recipe "About 1,904 kcal · 149 g protein", "Set portions"; "About 317 kcal · 25 g protein" |
| Screen reader | one node: "Estimated nutrition per portion: partial estimate, 476 kilocalories, 37 grams of protein. 2 ingredients to review. 1 left out." |
| 320 dp wide, text at 200% | all reachable, every control at least 48 dp |
| **Through the app** | Recipes → the recipe → "Partial estimate: 476 kcal · 37 g protein", "Review 1 ingredient" → potatoes 300 g → "About 537 kcal · 39 g protein" → 5 portions → "About 430 kcal · 31 g protein"; the list, its ticks, revs and the week's plan identical at the end |

## What was run

On this container, on the final tree, `HYPERSHOP_SKIP_WATCH=1 tools/verify.sh`: **all checks passed**.

| Step | Result |
|---|---|
| `ktlintCheck --rerun-tasks` | pass |
| `:core:test` | 439 tests, 0 failed (52 of them Stage 4A's) |
| `:extract:test` | 69, 0 failed |
| `:claude:test` | 50, 0 failed, 3 skipped (the live-API tests: no key, no call made) |
| `:data:testDebugUnitTest` | 212, 0 failed (8 Stage 4A's) |
| `:app:testDebugUnitTest` | 735, 0 failed (21 Stage 4A's) |
| `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease` | built (release unsigned, R8) |
| Release promotion guards | 7 tests OK |
| Catalogue | 543 rows, fresh |
| Nutrition reference | `cofid2021-819969d7bbfb`: 224 foods, 102 portions, 428 names, fresh |
| Merged manifest, debug and release | OK: no permission added |
| Secrets scan, golden checksum, collectors on main | OK |
| Protocol parity | OK, 30 shared constants: unchanged |
| Sync model | 0 violations |
| Watch app | argument limits OK; **compile skipped**: no Connect IQ SDK on this container. `garmin/` has no change |

1,505 tests in all, on the tree of `[4A-6]`, in one run with no failure.

**One failure on the way, said plainly.** At `[4A-5]`, the first full run failed one test of 729 in `:app`:
`DiscoveryTest.theSortPickedIsKeptForNextTime`, with `FileNotFoundException …/settings.preferences_pb`. It is an
older test of the Recipes tab's sort order; it reads a DataStore setting straight after writing it. It passed three
times of three run on its own, in the second full run of `[4A-5]`, and in the full run of `[4A-6]` reported above.
Nothing it touches was changed. It is not fixed: KNOWN_ISSUES 75.

The first four commits were each built and tested on their own. `[4A-5]` is one commit: its three changes meet in the
same files. `[4A-6]` is one commit.

Maven Central refused this container (HTTP 429) for Robolectric's runtime; a Gradle init script outside the repository
points it at Google's mirror of Maven Central. Nothing about the build in the repository changed.

No GitHub Actions run was started: every commit says `[skip ci]`.

## What was not verified

- **No phone.** Everything ran on the JVM under Robolectric. Not seen: TalkBack reading the card, a real keyboard over
  the correction screen, dark theme and rotation on a device.
- **No watch compile** here (no Connect IQ SDK). The watch app is unchanged, and the parity check passed.
- **CI** did not run, as asked. Instrumented tests were built, not run.
- Whether an estimate is *close* for a real cooked dish. The tests show the arithmetic and the tables are right, and
  that a typical weight is the source's; not that your onion weighs 143 g.

## Limits, by kind

- **Typical weights are typical**, and American-measured: an onion is 143 g, a medium carrot 61 g. Marked, sourced
  and overruled by yours. A US cup of flour is exact for a US recipe; a metric one is converted by volume.
- **Still asked on purpose**: chicken and fish by the piece, potatoes, UK eggs, anything by the cup that depends on
  how it was cut, brown sugar by the spoon.
- **Not in the table**: vegetable stock, pastes and bottled sauces, tortillas by the each, alcohol.
- **The recipe's to answer**: "A or B", no amount, "milk".
- **Judgements in the mapping** (KNOWN_ISSUES 74): vegetable oil as canola, caster sugar as granulated, which FDC row
  for whole milk and for an unsized onion.
- **Partial by nature**: fibre for 30 foods with no AOAC figure; carbohydrate by weight approximate (sugars up to 5%
  under); seasonings with no weight left out, a small underestimate even once agreed.
- **Not modelled**: cooking losses, fat left in the pan.
- **A correction is of one recipe.** Nothing is remembered for the next.

## Next slice

Before any logging: **remember a weight you give** for a food, size and measure ("my eggs are 58 g", "a chicken breast
is 170 g"), shown wherever it is used and reset in one place. That is what would let a UK recipe with eggs or chicken
come out with nothing asked. Then 4B as designed.
