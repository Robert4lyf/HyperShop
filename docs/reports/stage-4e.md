# Stage 4E: a wider food table, and one of two

1 January 2027. Branch `claude/sharp-keller-uk5hkw`, from `main` at `546885f`. Design: `docs/design/nutrition.md`,
"Stage 4E". Sources and licences: `nutrition/SOURCES.md`.

## Why

A saved recipe, a four-portion pulled chicken and black bean chilli, had four of its seventeen lines counted. The
chicken, the beans and the passata, which are most of what is in it, were all asked about. Ten of its lines were
visible on the review and are the regression test here; the other seven were not seen and are not guessed at.

| Line | Before | Now |
|---|---|---|
| 4 boneless, skinless chicken thighs | needs a weight | needs a weight: one field, and "Remember for other recipes" |
| 3 tbsp chipotle in adobo or 1 tsp chipotle paste | not a food | "Which one?", two sides, one tap; then still not a food in any table used |
| 350g passata | not a food | counted: 350 g, 122 kcal (USDA) |
| ½ chicken stock shot or cube | one of two, with nothing to choose from | "Which one?"; the cube is then a seasoning, left out and listed |
| 400g can black beans drained but not rinsed | not a food | black beans (USDA); asks the drained weight from the tin's label |
| 2 tbsp sunflower oil | counted | counted |
| 2 onions sliced | counted | counted |
| 3 garlic cloves finely chopped | counted | counted |
| ½ lime juiced | counted | counted |
| 1 tbsp oregano | left out | counted: 3.04 g, 8 kcal |

Six counted where there were four. Each of the four still asked takes one answer, and with them answered (400 g of
thighs, 240 g of beans drained, the paste from its pack, the cube agreed to be left out) the card says "About 303 kcal
· 27 g protein" a portion. `NutritionChilliJourneyTest` does exactly that through the app.

## What was built

1. **A wider table.** 450 CoFID rows chosen for what recipes say (211 before) under 933 names (428); 53 foods of
   USDA FoodData Central, each only because CoFID has no such food or no energy figure for it; the other 2,407 rows of
   CoFID to be searched and chosen by hand; 205 FoodData Central portion weights (102); 13 weights measured in UK shops.
2. **Source-aware figures.** A FoodData Central food's carbohydrate is by difference with its own fibre taken out and
   no CoFID factor; its energy and fibre are its own; what it does not give is missing, not nought.
3. **One of two.** An "A or B" line is read into its sides, each with its own amount. Unchosen, neither is counted.
   Chosen in one tap, it is that side alone.
4. **Tins, spoons, pieces.** A stated drained weight is not drained again; a can with no sourced proportion asks for
   the label's drained weight; a spoon of a dried herb or spice is weighed as the source weighed it, or not at all.
5. **The review.** The choice; "Drained weight, g"; "(USDA)" on a food that is not CoFID's, and on its page the row.

Not built: UK eggs by size (below), anything of 4D. No schema change, no migration, no permission, no dependency, no
network call. `garmin/`, `WatchProtocol.kt`, `.github/`, the meal log, Health Connect and the contract are untouched. No
paid API call was made and no CI run was started.

## Coverage, before and after

Lines, read by the rule parser, with no correction and nothing remembered. It counts what is counted, left out and
asked; it says nothing of whether a figure is right, which the other tests do.

| | Lines | Counted | Left out and listed | Nothing in it | Asked | Recipes with nothing asked |
|---|---|---|---|---|---|---|
| The chilli's ten visible lines, before | 10 | 4 | 1 | 0 | 5 | |
| The same, now | 10 | 6 | 0 | 0 | 4 | |
| Stage 4A's fifteen recipes, before (`stage-4a-coverage.md`) | 186 | 78 | 41 | 10 | 57 | 0 of 15 |
| The same, now (`stage-4e-coverage.md`) | 186 | 100 | 28 | 10 | 48 | 0 of 15 |
| Eighteen held-out UK recipes, before (`stage-4e-held-out-before.md`) | 203 | 87 | 45 | 0 | 71 | 0 of 18 |
| The same, at `[4E-1]` | 203 | 105 | 39 | 0 | 59 | 0 of 18 |
| The same, now (`stage-4e-held-out.md`), one wrong reading put right | 203 | 104 | 39 | 0 | 60 | 0 of 18 |

On the held-out recipes that is 43% of lines counted before and 51% now, and 35% asked before and 30% now. It is an
improvement and it is not a transformation: no recipe of the thirty-three is yet answered without a question. Where
the gain is and is not:

- Names no table had (`UNKNOWN_FOOD`): 29 to 16 on the held-out set, 16 to 9 on the fifteen.
- Seasonings left out: 33 to 27 and 30 to 17. The rest have no spoon weight for the form they are in, or no amount.
- Needs a weight: 15 to 16 and 15 to 15. This is the bucket that did not move, and it is mostly chicken pieces, eggs,
  and things measured by the cup once chopped. It is a want of sources, not of effort (below).
- One of two: 8 to 7 and 10 to 8. These are still questions, by the rule that a choice is never made for you; what
  changed is that each is now one tap with its sides shown, where before the line had to be worked out by hand.

The held-out set is `testdata/eval/nutrition-held-out-2026.json`: eighteen UK recipes already in the repository for the
ingredient parser, chosen by title alone and frozen before any food or name was added, and never used for nutrition
before. How it was chosen and in what order things were done: `nutrition-held-out-2026-SOURCES.md`. It is small, and
three of the eighteen are the same dish.

## What is still asked on the held-out recipes

Read after `[4E-1]` was committed with its counts pinned, and not before. The two runs were compared line by line:

- 17 lines are counted that were not: braising steak, a baguette, dried marjoram, beef stock (twice), onion granules,
  two aubergines, passata, and nine seasonings by the spoon (paprika, oregano, chilli powder, cinnamon, cayenne,
  Worcestershire sauce).
- 3 moved from asked to left out and listed: mustard powder, a stock cube, "2 beef stock cubes or stock pots".
- **No line that was counted before is asked or left out now.**
- **One line was counted wrongly at `[4E-1]`, and is asked again.** "500g pearl onions or small shallots, peeled" read
  as 500 g of shallots: the side the table does not know had been completed with the other side's words. That is a
  choice made for you, which the rule forbids. A side now borrows from the other only where its own words are still
  what is named. It is the one change made because of this set, and it took a counted line away.

The 60 still asked, by what would answer them:

| Kind | Lines | Examples |
|---|---|---|
| A piece of chicken, a lemon or lime, an egg yolk: no UK weight for one | 8 | "8 boneless, skinless chicken breasts", "6 boneless chicken thighs", "1 lemon", "2 egg yolks" |
| A size the measured weight does not have | 2 | "2 large aubergines" (the report has no sizes) |
| A spoon or a millilitre of something with no weight for it | 5 | "2-3 tbsp mango chutney", "2 tablespoons ground almonds", "220ml light coconut milk" |
| A name the table does not have | 16 | "300g bacon lardons", "12 beef meatballs", "2 tbsp chipotle chilli paste", "125ml of white wine", "400g can Mutti chopped tomatoes" (a brand), "750g waxy potatoes" |
| One of several, and the line does not say which | 8 | "500g lean minced beef", "3 tbsp milk", "150ml natural yogurt", "1 x 400g tin of plum tomatoes" |
| One of two | 7 | "3 large or 6 normal carrots", "2 red or yellow peppers", "groundnut or vegetable oil" |
| No amount | 5 | "olive oil", "small knob butter" |
| The reader was not sure of the line | 7 | "2 bottles cheap red wine", "1 small handful of flaked almonds", "1 large egg, plus 1 egg yolk" |
| A tin with no sourced drained proportion | 1 | "2 x 400g cans black beans drained and rinsed" |
| A celery stick named, not counted by the stick | 2 | "1 celery stick, finely chopped" |

Some of these would be cheap to answer and were **not** answered, because a name added for a line of this set would
make it no longer held out. They are the next step, to be done against another set: "celery stick" as a stalk of
celery; "chicken tikka masala paste" beside "tikka masala paste"; kidney beans "in water" and tuna "in olive oil" as
the rows CoFID has under those very words; a tin of plum tomatoes as tinned tomatoes; a weight for a millilitre of
light coconut milk.

## Every new cell and weight, against its source

`tools/nutrition/verify_reference.py`, a second reading that shares no code with the build
(`docs/reports/stage-4e-reference.md`; the rows to search in `stage-4e-reference-search.md`), reference
`cofid2021-e7088bac0781`:

- 450 CoFID foods, 4,500 figures, each the same as its cell in the workbook (parsed from its XML).
- 53 FoodData Central foods, 265 figures, each the same as its row in the download, found by the nutrient's name.
- 205 portion weights, each looked up by the portion row's own id.
- 13 UK weights, each quoted line found once in its report (read with pypdf; the build reads it with pdftotext), with
  the proportion eaten after it.
- 2,407 more CoFID rows, 24,070 figures, each the same as its cell.

Writing it found a fault in the verifier itself: it had been skipping the first two data rows of CoFID's sheet 1.2, which
no food used until now. Fixed.

## Looked for, and what was found

- **A raw boneless, skinless chicken thigh or breast, UK.** Nothing verifiable. The FSA's "Food Portion Sizes" is a
  priced book with no open release; the PHE catering guides, the NDNS appendices and the school food pages give no
  weight of a piece. FoodData Central's (149 g a thigh, 272 g a breast) are American birds' and are used for a recipe
  read as American only. So the gap is kept and made cheap: one weight typed once, ticked to be remembered.
- **A stock cube.** 7 g is what one CoFID row assumes and 6 g what a withdrawn PHE recipe book uses. Neither is a
  measurement. A cube is treated as a seasoning: left out, listed, agreed to once.
- **Produce, each, in UK shops.** Two government sampling reports (2013, 2017, Open Government Licence) give the
  average weight as bought and the proportion eaten. Thirteen foods that had no weight now have one.
- **UK eggs by size.** A Department of Health report (2012) has them: medium 59.2 g and 0.87 eaten, large 66.3 g and
  0.87. **Verified and not wired in.** It would change how every UK recipe with eggs reads, and some 240 assertions of
  the remembered-weights tests use an egg as the thing that is asked until you say; it is a step of its own.
- **A tin's drained weight.** CoFID's own proportion is used where it has one. The 2017 report shows it was measured
  cold, about 3% generous against labels (248 g for a 400 g tin of chickpeas that says 240 g). Left as CoFID has it.

## Limits, said plainly

- **Two sources, two energy conventions.** CoFID gives fibre no energy; FoodData Central takes it as carbohydrate.
  Neither is reworked. A high-fibre FoodData Central food reads a few kcal per 100 g above what a CoFID row would: of
  the order of 30 to 60 kcal on 240 g of drained black beans, so 8 to 15 kcal a portion of that chilli.
- **Passata** is FoodData Central's American "tomato puree": the same kind of thing, typically a little thicker. It
  probably reads 10 to 25% high against a UK jar (about 10 kcal a portion here). A label can be typed instead.
- **Chipotle** in adobo and chipotle paste are in no table used. After the choice the line still asks for a label or
  to be left out.
- **A tin of black or pinto beans** asks for its drained weight in every recipe that has one; it is not remembered.
- **Ground cumin and ground coriander by the spoon** are still left out and listed: the source weighed the seeds.
- **130 of the 450 CoFID foods** have no AOAC fibre figure, so fibre is more often partial than energy is.
- **Every recipe's agreement** to what is left out is asked once more, as after any new table.
- **Not run on a phone.** Robolectric only, at 360 dp and at 320 dp with text at 200%.

## What does not change

A logged meal's figures are its snapshot, and its Health Connect record is made from that
(`HealthUnchangedByTheTableTest`): a snapshot kept under the old table reads back as it was kept and maps to the record
it always did, though the same recipe reads differently today. Nothing is logged, shared or migrated by upgrading. A
weight or food you gave, and what you asked to be remembered, come before every new default
(`whatYouSaidComesBeforeAnyNewTypicalWeight`); every old food id is still the food it was
(`everyFoodOfTheOldTableIsStillTheFoodItWas`).

## What was run

- `tools/verify.sh` with `HYPERSHOP_SKIP_WATCH=1` (nothing of the watch is touched): ktlint, every unit test of
  `:core`, `:extract`, `:claude`, `:data` and `:app`, the debug, test and release builds, the catalogue, the nutrition
  reference's freshness, both merged manifests, the secrets scan, the golden checksum, protocol parity and the sync
  model. Green on the tree of `[4E-1]` and again on the final head.
- `MealLogJourneyTest`, whose freezer journey timed out once in a release job elsewhere, ran and passed here both
  times. It was not touched, skipped or retried.
- `tools/nutrition/build_reference.py` from the pinned sources, and `verify_reference.py` against them (above).
- Not run: anything on a phone; the watch compile; any CI; any paid API. The Claude parser was not called, so every
  figure here is of lines as the rule parser reads them. A line Claude read differently (a "400g can" read as 400 g
  with no tin) was not examined.
- Maven Central answered this container with HTTP 429 for Robolectric's runtime, as in KNOWN_ISSUES 85; the build went
  through Google's mirror of it by a Gradle init script in the container's home. Nothing in the repository changed for
  that.
