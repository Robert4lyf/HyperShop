# Stage 4A: recipe nutrition, the foundation

31 December 2026. Branch `claude/trusting-archimedes-tt94gv`, from `main` at `719a535`. Design:
`docs/design/nutrition.md`. Sources and licence: `nutrition/SOURCES.md`.

## What was built

1. `[4A-1]` A food table of 199 CoFID 2021 foods (and 13 seasoning names with no row), separate from the shopping
   catalogue, with a script that writes it from the published workbook and a second script that checks it another way.
2. `[4A-2]` A pure Kotlin calculator in `:core`: a saved recipe as written, and what you said about it, in; an exact
   estimate out, with every line counted, left out for a stated reason, or asked about.
3. `[4A-3]` Your corrections kept with the recipe's library entry (`RecipeNote.nutrition`, schema v21), through a
   migration and a backup.
4. `[4A-4]` A small card on a saved recipe's page and a review behind it.

Not built, on purpose: anything of 4B to 4D (portions eaten, snapshots, Health Connect, BangGym, the watch). No
permission, notification, log, network call, dependency, server or API model was added. `garmin/`, `WatchProtocol.kt`
and `.github/` are untouched.

## Where the figures come from

- CoFID 2021 workbook, SHA-256 `436e9445…e97d`, fetched from gov.uk on 31 December 2026; Open Government Licence v3.0.
- `tools/nutrition/build_reference.py --workbook` wrote `reference.tsv` (version `cofid2021-fd88fb60286a`).
- `tools/nutrition/verify_reference.py` parsed the workbook's XML independently and compared: **199 foods, 1,592
  figures, each the same as its cell**. Every food and figure compared is listed in `stage-4a-reference.md`.
- `NutritionReferenceTest.theFiguresAreTheWorkbooks` holds 27 foods typed from the workbook by code and name.
- Two densities are from the FAO/INFOODS density database, not CoFID, and its licence is not open: KNOWN_ISSUES 71.

## The cases, with their numbers

All in `NutritionCalculatorTest` (`:core`) unless said. Lines go through the app's own `RuleParser`. Figures per 100 g
are CoFID's; the arithmetic is exact, so expectations are exact.

**The worked recipe**, serves 4: 500 g chicken breast (106 kcal, 24.0 P), 300 g basmati rice (351, 8.1), 2 tbsp olive
oil (30 ml × 0.92 = 27.6 g at 899, protein a trace), a 400 g tin of chopped tomatoes (19, 1.1).

| | Energy kcal | Protein g | Fat g | Carbohydrate g | Fibre g |
|---|---|---|---|---|---|
| Batch | 530 + 1053 + 248.124 + 76 = **1907.124** | 120 + 24.3 + 4.4 = **148.7** (+1 trace) | **34.9724** | **266.3** | **6.5** |
| Per portion (÷4) | **476.781** → shown 477 | **37.175** → 37 | 8.7431 | 66.575 | 1.625 |
| ½ portion | 238.3905 | 18.5875 | | | |
| ¼ portion | 119.19525 | 9.29375 | | | |
| Cooked for 6 (×6⁄4) | 2860.686, and the portion is unchanged | | | | |
| You make 6 portions | 317.854 | | | | |
| You make 4.5 | 1907.124 ÷ 4.5 | | | | |

| Case | Input | Expected |
|---|---|---|
| Repeated lines | "100g cheddar" under one heading, and twice under another | 3 × 416 = 1248 kcal; keys (0 of 1), (0 of 2), (1 of 2) |
| Missing ingredient | chicken + "1 jar tikka masala sauce" | 530 kcal counted, 1 to review, no nutrient complete; alone: nothing counted, not 0 |
| Missing macro | "200g tofu" | 146 kcal complete; fibre unknown (CoFID "N"), not 0 |
| "N" energy | "10g chicken stock cube" | energy and carbohydrate unknown; protein 1.54 g |
| Trace | "100g soy sauce" | fat: amount 0, 1 trace, complete |
| Fibre by NSP | "200g spaghetti" | 7.4 g, marked "at least" |
| Alternative measure | "2 cups (500ml) semi-skimmed milk" | 500 ml × 1.03 = 515 g → 236.9 kcal, once |
| | "2 tbsp (30g) butter" | 30 g → 223.2 kcal |
| Range | "100-200g cheddar" | 150 g → 624 kcal, marked; the list would buy 200 g |
| Units | "1 lb beef mince" | 453.6 g → 1020.6 kcal |
| | "8 oz cheddar" | 226.8 g → 943.488 kcal |
| | "50ml rapeseed oil" | 46 g → 413.54 kcal |
| | "1 cup semi-skimmed milk" | US 240 ml → 113.712 kcal; metric 250 ml → 118.45 |
| Raw and cooked | "200g basmati rice" / "200g cooked basmati rice" | 702 / 234 kcal |
| | "300g chicken" / "300g cooked chicken" | 324 / 531 kcal |
| | "300g cooked chicken thighs" | asked: no cooked row |
| Pulses | "200g chickpeas" | asked, three candidates; dried 640, cooked 258 kcal |
| Drained tins | "1 x 400g tin chickpeas, drained" | 400 × 0.62 = 248 g → 319.92 kcal, 20.832 g protein, marked |
| | "2 x 400g tins kidney beans" | 800 × 0.66 = 528 g → 528 kcal |
| | "240g chickpeas (drained weight)" | 240 g, no fraction |
| | "1 x 160g can tuna in brine, drained" | 99.2 g → 108.128 kcal |
| | "1 tin chickpeas, drained", "2 tins chopped tomatoes" | needs a weight: no tin size assumed |
| | "2 x 400g tins chopped tomatoes" | 800 g whole contents → 152 kcal |
| Oils | "2 tbsp olive oil" / "20g olive oil" | 248.124 / 179.8 kcal |
| | "oil, for frying" | no amount: asked |
| | "1 tbsp coconut oil", "1 tbsp honey", "1 cup basmati rice" | needs a weight: no measured density |
| Counts | "2 chicken breasts", "1 onion", "3 eggs", "2 onions" | needs a weight; the catalogue's `gramsEach` for onion is not read |
| Edible grams | "1 butternut squash (about 800g), peeled" | 800 × 0.82 = 656 g → 236.16 kcal, marked |
| | "2 bananas (about 150g each)" | 300 g against "weighed with skin" → 153 kcal |
| | "2 chicken breasts (about 300g)" | asked: each or both? "(150g each)" and "2 x 150g" → 318 kcal |
| | "1.5kg whole chicken" | weighed with bone → 1965 kcal |
| | "1kg chicken thighs, bone in" | asked; with 650 g of meat given → 708.5 kcal |
| Juice and fruit | "2 tbsp lemon juice" | lemon juice, not lemon; needs a weight; 30 g given → 2.1 kcal |
| Left out | salt and pepper to taste, 1 tsp cumin, garlic cloves, a pinch of salt, 500 ml water, optional parmesan, coriander to serve | none a gap; 100 g cheddar beside them is complete at 416 kcal |
| | optional parmesan, "count it" | 50 g → +207.5 kcal |
| Flags | "200g butter or margarine" | asked (one of two); butter chosen → 1488 kcal |
| | "2 heaped tbsp plain flour", "500kg plain flour" | asked |
| | an amount the reader guessed | counted, and counted among the estimated |
| Variants | "500g lean beef mince (5% fat)" | asked; plain 1125, extra lean 650 kcal |
| | "300ml milk", tuna "in spring water", "200g prawns", "light olive oil", "smoked salmon" | asked |
| | "400g Heinz baked beans" | not a food in the table |
| Unknown yield | servings null, 0 or −2 | a batch and no portion |
| Corrections | prawns → cooked; chicken 340 g; a label per 100 g on 350 g (95 kcal, 1.5 P, 6 F, 8 C, 1.2 fibre); a label per portion × 2 (180 kcal, 3 P) | 136 + 360.4 + 332.5 + 360 + 416 = 1604.9 kcal; 150.65 g protein; fat short by the label that gave none |
| | exclude the cheddar | 1188.9 kcal, still complete |
| Corrections and edits | "2 chicken breasts" weighed, then: same lines again; another line changed; lines reordered | still applies |
| | "3 chicken breasts", "2 chicken thighs", "2 cooked…", "…, skin on", "2 large…"; US locale; under a heading | does not apply; kept unused |
| | two identical lines, one corrected, one removed | neither keeps it |
| Bad values | −5, NaN, Infinity, 1e3, "12,5", empty; 950 kcal/100 g; 110 g of macros in 100 g; 20 kcal with 50 g fat; 800 kcal with 10 P 5 F 10 C; portions 0 or 101; grams 0, −1, 100001 | each refused with its reason; a bad correction in storage is ignored and the sum is unchanged |

Persistence, in `NutritionStoreTest` (`:data`, Robolectric, real Room):

| Case | Expected |
|---|---|
| Onions weighed 300 g, 5 portions made | 2012.124 kcal batch, 402.4248 a portion; the list's tables and `listRev` identical before and after |
| On the list; servings doubled; ticked; unticked; trip finished; on the list twice; taken off | the estimate equal at every step |
| "Add to list" (a new copy, new ids) | corrections apply; rice edited: onions' still applies, portions fall back; onions edited to 3: not applied, kept; put back: applies again |
| "Set servings" 4 → 6 | same batch, ÷ 6; a recipe with no servings: no portion |
| Delete recipe, Undo | corrections back; deleted for good: gone with the note after the keep period |
| Impossible corrections, an unsaved recipe | not kept; a damaged row reads as nothing said |
| Schema 20 → 21 | every note as it was, `nutrition` null |
| Backup | carried; restored on "another phone" with the same estimate; a file without the key restores with nothing said; seven bad payloads refused, nothing changed |

The app, in `NutritionCardTest` and `NutritionJourneyTest` (`:app`, Robolectric, Compose):

| Case | Expected |
|---|---|
| The card | "About 477 kcal · 37 g protein"; no review button; details hidden until tapped: 8.7 g, 67 g, 1.6 g, "The recipe serves 4", the source line |
| Gaps | "At least 477 kcal · 37 g protein", "Review 2 ingredients", no "About" anywhere |
| Nothing counted | "Not worked out yet"; no "0 kcal" |
| No portions | "Nutrition for the whole recipe", "About 1,907 kcal · 149 g protein", "Set portions" |
| Confirmed portions | "About 318 kcal · 25 g protein", "You make 6 portions" |
| Review | a weight, a food chosen of three, a line left out, a label typed (and 950 kcal refused, a minus sign not typed) |
| Screen reader | one node: "Estimated nutrition per portion: about 477 kilocalories, about 37 grams of protein." and what is still to do |
| 320 dp wide, text at 200% | card, review and editor all reachable; every control at least 48 dp |
| **Through the app** | Recipes tab → the recipe → "At least 477 kcal · 37 g protein", "Review 1 ingredient" → 300 g → "About 503 kcal · 38 g protein" → 5 portions → "About 402 kcal · 30 g protein"; with the recipe on the list and one item bought, the list, its ticks, revs and the week's plan identical at the end; the recipe's lines and "serves 4" unchanged |

## Coverage on real recipes

`stage-4a-coverage.md`: the fifteen recipes of `testdata/eval/basket-2026.json`, unaided.

- 186 lines: **36 counted, 63 left out on purpose, 87 asked about. No recipe complete without a correction.**
- Asked: 40 need a weight (counts, spoons of butter or sugar, cups), 20 are foods the table doesn't have, 10 are "A or
  B", 7 have no amount, 5 are "which one?", 4 the reader flagged, 1 is eggs "in shell".
- Left out: 42 seasonings, 10 salt or water, 5 optional, 5 to serve, 1 pinch.

This is the honest state of the slice. The table is not the limit; what an onion weighs is. KNOWN_ISSUES 72.

## What was run

On this container, on the final tree, `HYPERSHOP_SKIP_WATCH=1 tools/verify.sh`: **all checks passed**.

| Step | Result |
|---|---|
| `ktlintCheck --rerun-tasks` | pass |
| `:core:test` | 429 tests, 0 failed (42 of them new) |
| `:extract:test` | 69, 0 failed |
| `:claude:test` | 50, 0 failed, 3 skipped (the live-API tests: no key, no call made) |
| `:data:testDebugUnitTest` | 212, 0 failed (8 new) |
| `:app:testDebugUnitTest` | 726, 0 failed (12 new) |
| `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease` | built (release unsigned, R8) |
| Release promotion guards | 7 tests OK |
| Catalogue | 543 rows, fresh |
| Nutrition reference | `cofid2021-fd88fb60286a`: 212 foods, 400 names, fresh |
| Merged manifest, debug and release | OK: no permission added |
| Secrets scan, golden checksum, collectors on main | OK |
| Protocol parity | OK, 30 shared constants: unchanged |
| Sync model | 0 violations |
| Watch app | argument limits OK; **compile skipped**: no Connect IQ SDK on this container. `garmin/` has no change |

Only the final tree had the whole gate. The four commits were each tested at their own modules as they were written.

Maven Central refused this container (HTTP 429) for Robolectric's runtime; a Gradle init script outside the repository
pointed it at Google's mirror of Maven Central. Nothing about the build in the repository changed.

No GitHub Actions run was started: every commit says `[skip ci]`.

## What was not verified

- **No phone.** Everything ran on the JVM under Robolectric. Not seen: TalkBack reading the card, a real keyboard over
  the correction screen, dark theme and rotation on a device, the bottom sheet's drag with the card inside it.
- **No watch compile** here. The watch app is unchanged, and the parity check passed.
- **CI** did not run, as asked.
- The instrumented tests (`androidTest`) were built, not run.
- Whether an estimate is *close* for a real cooked dish was not measured, and cannot be from here: the tests show the
  arithmetic and the table are right, not that a table of typical foods describes your chicken.

## Limits, plainly

- Most recipes need a few answers first, mainly weights for things given by count (above).
- A correction is of one recipe; nothing is learned for the next.
- Seasonings are not counted unless weighed: a small, stated underestimate.
- Cooking is not modelled. Wine and spirits are not in the table.
- Carbohydrate is CoFID's "available, as monosaccharide", a few per cent above a UK label's.
- Two densities rest on a source without an open licence (KNOWN_ISSUES 71).

## Next slice

The choice that most changes how useful this is comes before 4B: **where typical weights come from** ("an onion", "an
egg", "a chicken breast"). Options: a published table of portion weights with a licence that allows it; weights you
give once per food and the app remembers; or leave it as it is. Then 4B as designed: a portion eaten in one tap, from an
immutable batch snapshot.
