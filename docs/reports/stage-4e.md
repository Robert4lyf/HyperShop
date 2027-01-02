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

1. **A wider table.** 450 CoFID rows chosen for what recipes say (211 before) under 939 names (428); 53 foods of
   USDA FoodData Central, each only because CoFID has no such food or no energy figure for it; the other 2,406 rows of
   CoFID to be searched and chosen by hand; 205 FoodData Central portion weights (102); 15 weights measured in the UK.
2. **Source-aware figures.** A FoodData Central food's carbohydrate is by difference with its own fibre taken out and
   no CoFID factor; its energy and fibre are its own; what it does not give is missing, not nought.
3. **One of two.** An "A or B" line is read into its sides, each with its own amount. Unchosen, neither is counted.
   Chosen in one tap, it is that side alone.
4. **Tins, spoons, pieces.** A stated drained weight is not drained again; a can with no sourced proportion asks for
   the label's drained weight; a spoon of a dried herb or spice is weighed as the source weighed it, or not at all.
5. **The review.** The choice; "Drained weight, g"; "(USDA)" on a food that is not CoFID's, and on its page the row.

Not built: anything of 4D. No schema change, no migration, no permission, no dependency, no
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
`cofid2021-cc7822209268` (as of `[4E-3]`):

- 450 CoFID foods, 4,500 figures, each the same as its cell in the workbook (parsed from its XML).
- 53 FoodData Central foods, 265 figures, each the same as its row in the download, found by the nutrient's name.
- 205 portion weights, each looked up by the portion row's own id.
- 15 UK weights, each quoted line found once in its report (read with pypdf; the build reads it with pdftotext), with
  the proportion eaten after it.
- 2,406 more CoFID rows, 24,060 figures, each the same as its cell.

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
  0.87. Wired in at `[4E-3]`. "2 eggs" with no size is still asked. (At `[4E-2]` this report said some 240 test assertions
  stood in the way. That was a guess and far too high: five tests used a medium egg as the thing that is asked.)
- **A tin's drained weight.** CoFID's own proportion is used where it has one. The 2017 report shows it was measured
  cold, about 3% generous against labels (248 g for a 400 g tin of chickpeas that says 240 g). Left as CoFID has it.

## Limits, said plainly

- **Two sources, two energy conventions.** CoFID gives fibre no energy; FoodData Central takes it as carbohydrate.
  Neither is reworked. A high-fibre FoodData Central food reads a few kcal per 100 g above what a CoFID row would: of
  the order of 30 to 60 kcal on 240 g of drained black beans, so 8 to 15 kcal a portion of that chilli.
- **Passata** is FoodData Central's American "tomato puree", and not a UK passata's figures: 34.8 kcal in 100 g, where
  the UK labels seen gave 21 to 36. (An earlier draft said 10 to 25% high; against the leanest label it is two thirds
  high.) No official UK figure was found. The line says "(USDA)" and its page that a UK product may differ.
- **Chipotle** in adobo and chipotle paste are in no table used. After the choice the line still asks for a label or
  to be left out.
- **A tin of black or pinto beans** asks for its drained weight; remembered if you tick it, it is offered for the same tin
  on another recipe, one tap and Save, and never used by itself.
- **Ground cumin and ground coriander by the spoon** are still left out and listed: the source weighed the seeds.
- **130 of the 450 CoFID foods** have no AOAC fibre figure, so fibre is more often partial than energy is.
- **Every recipe's agreement** to what is left out is asked once more, as after any new table.
- **Not run on a phone.** Robolectric only, at 360 dp and at 320 dp with text at 200%.

## The second pass (`[4E-3]`)

An independent review of `a055065` found one fault, and looking at it found five more of the same kind. They
were written as failing tests first (`NutritionChoiceTest`: seven of its first eight failed on `a055065`).

- **A label on a chosen side went by the first side's weight.** "200g zorb paste or 50g quix paste", the second chosen, a
  label of 300 kcal per 100 g: counted as 600 kcal, not 150. The editor dropped the choice when a label was typed, the
  calculator read the label against the whole line, and a correction with both was refused. Now the two go together.
- **A choice the line no longer has** left its weight, food or label to be applied to the line as a whole. Now none of it
  is used and the line is asked again.
- **Choosing the first side of an optional line counted it**, though the line is optional. Now it stays left out.
- **Choosing a side answered every other doubt about it** ("1 heaped tbsp honey"). Now only which side it was.
- **A label kept with no side chosen** went by the first side's weight. Now it is asked, unless a weight was typed, the
  label is per portion, or both sides weigh the same.

- **"500ml chicken or vegetable stock" offered 500 ml of chicken**, since chicken is a food by itself (found last, reading
  lines against the fix). Now the first side is completed where the line itself was read that way: chicken stock.

Also in this pass: UK medium and large eggs; a tin's drained weight remembered and offered; six names and two rules from
what the reports showed to be common ("celery sticks" are sticks of celery; plum tomatoes in a tin are the tinned ones);
"Coffee, Irish" taken out of the rows to search (alcoholic drinks are per 100 ml in CoFID); and "US figures: a UK product
may differ" on a line counted by one.

| | Lines | Counted | Left out and listed | Nothing in it | Asked |
|---|---|---|---|---|---|
| Stage 4A's fifteen, at `[4E-2]` | 186 | 100 | 28 | 10 | 48 |
| The same, at `[4E-3]` (`stage-4e-coverage.md`) | 186 | 102 | 28 | 10 | 46 |
| The eighteen, last time they were held out (`[4E-2]`, `stage-4e-held-out.md`) | 203 | 104 | 39 | 0 | 60 |
| The same, at `[4E-3]`, **no longer held out** (`stage-4e-held-out-after.md`) | 203 | 108 | 40 | 0 | 55 |

The eighteen's gain in the last row is from names added after reading them, so it says nothing about recipes nobody has
looked at: for that, the figure is still 104 of 203. None of it is from eggs. The egg weights answer one line in both sets
together, because most recipes here don't give a size.

Seen and not added: "kidney beans in water" (the line was "240g can … drained", and 240 g is more likely what is in the
tin than its size, so reading the name would have drained it twice); tuna "in olive oil" (CoFID's row is sunflower oil);
"waxy potatoes"; a brand of tinned tomatoes.

## The third pass (`[4E-4]`)

The second pass left one thing as a limit that was a fault: a label per 100 g on "400g can black beans drained but not
rinsed" went by 400 g, the whole tin, and the page saying "400 g in the recipe" was not enough. 120 kcal per 100 g counted
as 480 kcal where the 240 g in the tin is 288. Six tests were written first (`NutritionTinLabelTest`); five failed on
`2d14bdb`.

- The drained weight is asked for ("Drained weight, g · From the tin's label") and Save waits for it. A weight remembered
  for that tin is offered there too. Nothing is assumed: no ratio, CoFID's included, is applied to a pack's own figures.
- A drained weight the recipe gives is used as it is, now also written "(240g drained)".
- A tin of chopped tomatoes or baked beans, eaten with all that is in it, still goes by its own weight. A tin of a food the
  table doesn't know asks for a weight.
- "400g can chopped tomatoes or black beans", with a label and no side chosen, is asked: the same tin is not the same
  weight eaten.
- **A fault of `[4E-1]`, found by these tests:** "400g black beans, 240g drained" took the 400 g for the drained weight. Only
  the amount the word is said of is drained now.

A label kept earlier with no weight for such a line is asked again, its figures still in the fields. A meal already logged
keeps what it was logged with (`aMealLoggedByTheWholeTinIsNotWorkedOutAgain`). The coverage counts did not move.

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
  model. Run on each of the four commits' trees. The last run is on the exact head, from a clean tree, and its test
  counts are in the pull request: a commit can't hold the result of a run on itself.
- Two whole-gate runs on `[4E-4]` failed, each on one test that this branch doesn't touch, and were not hidden: no test was
  changed, skipped or retried inside a run. `WidgetSaysTest` (KNOWN_ISSUES 92) fails the same way on untouched `main`, three
  runs of six. `MealLogJourneyTest`'s freezer journey, the one that timed out in a release job, failed once (KNOWN_ISSUES 82,
  where the cause of this one is). Both runs had three Gradle workers, to be quicker; the gate's own one passed.
- `tools/nutrition/build_reference.py` from the pinned sources, and `verify_reference.py` against them (above).
- Not run: anything on a phone; the watch compile; any CI; any paid API. The Claude parser was not called, so every
  figure here is of lines as the rule parser reads them. A line Claude read differently (a "400g can" read as 400 g
  with no tin) was not examined.
- Maven Central answered this container with HTTP 429 for Robolectric's runtime, as in KNOWN_ISSUES 85; the build went
  through Google's mirror of it by a Gradle init script in the container's home. Nothing in the repository changed for
  that.
