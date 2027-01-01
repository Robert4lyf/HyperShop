# Recipe nutrition (Stage 4)

An honest, low-effort estimate of what is in a portion of a saved recipe, for UK home batch cooking. Later stages let
you say what you ate and pass that to Health Connect, where BangGym can read it. It is not a calorie diary yet, and
Stage 4A logs nothing.

This note is the design of Stage 4A, which is built, what Stage 4E changed in it (a wider table, "A or B" lines; its own
section below), and the seams it leaves for 4D, which is not. Stage 4B, the meal log, and 4C, Health Connect, are built
and have their own notes: `docs/design/meal-log.md`, `docs/design/health-connect.md`.

## Stage 4A: what is built

| Part | Where |
|---|---|
| The food table (as of 4E): 450 CoFID 2021 foods and 53 of USDA FoodData Central where CoFID has none, 939 names for them, 205 USDA portion weights, 15 UK measured weights, the other 2,406 CoFID rows to search, provenance | `nutrition/`, `tools/nutrition/`, `nutrition/SOURCES.md` |
| The calculator: pure Kotlin, exact arithmetic, no Android | `android/core/.../core/nutrition/` |
| What you said about a recipe, kept | `RecipeNote.nutrition` (schema v21), `ListRepository.nutritionSource` / `setNutritionEdits` |
| What you asked to be remembered for every recipe | `core/nutrition/Usual.kt`, table `NutritionUsual` (schema v22), `ListRepository.rememberUsual` and friends |
| The card and the review | `android/app/.../ui/recipes/Nutrition.kt`, `NutritionText.kt` |
| Settings › Ingredients › Your usual foods | `android/app/.../ui/recipes/UsualFoods.kt` |

### What it reads, and what it never reads

In: the saved recipe's latest copy, as written. That is its `RecipeLine.parsedJson` (the `ParsedIngredient`s), the
locale they were read in, and `Recipe.servingsOriginal`; and what you said about it (`RecipeNote.nutrition`).

Never: a `Contribution`'s quantity, a tick, what was at home, a trip, how many the recipe is on the list for, a planned
meal, the freezer, "ready to cook". `NutritionCalculator.estimate` has no parameter any of them could arrive by, and
`NutritionStoreTest.nothingOnTheShoppingListChangesARecipesNutrition` holds it to that through a whole shop.

Never the shopping catalogue either. It merges what is bought together (lemon juice is lemons) and carries pack sizes,
`gramsEach` and `gramsPerCup` that are for buying. None of that says what was eaten.

### One line

`LineReader` reads a line for its food and for how much the recipe itself says.

**The food.** The line's name, without accents, case or plurals, looked up in `names.csv`. A food has a *state* its
figures are for: raw, cooked, dried, tinned and drained, tinned whole, weighed with its waste. The line says which
("cooked", "tinned", "dried", "drained", a tin for its unit) or the food has a default (raw meat and vegetables, dry
rice and pasta); otherwise it is a question. Words that make it another food ("lean", "smoked", "reduced fat", "in
brine", "5% fat") must be part of a name the table has, or it is a question: nothing is rounded to the nearest food.
A brand is not a food in the table.

**The amount.** In this order, and nothing after it:

1. A weight: grams, kg, oz, lb.
2. The recipe's own metric figure beside a cup or spoon ("2 cups (500ml)", "2 tbsp (30g)"), used once, not as well.
3. A tin, jar or packet whose size the line gives ("2 x 400g tins"). A tin with no size is not 400 g.
4. So many of something with their weight said ("2 x 150g chicken breasts", "(150g each)", "(about 800g)" of one
   thing). "2 chicken breasts (about 300g)" is each or both, and is asked.
5. A volume, by CoFID's specific gravity *of that food*.
6. A volume or a count, by a **USDA FoodData Central portion of the same food in the same state**: what a cup of
   flour, 100 ml of olive oil, a medium carrot or a garlic clove weighs (`nutrition/portions.csv`, each by its FDC
   id). A size on the line is matched to that size and no other; with none, the source's unsized or medium one. An
   American cup is the cup USDA weighed; a metric cup or spoon goes by its millilitres. Egg sizes are US grades and
   are used for American recipes only. Marked "typical weight", shown with its source, and yours to overrule.
7. Since 4E, for a recipe not read as American: a weight measured in UK shops for one of that food as bought, with
   the proportion of it the same report found is eaten (a potato: 161.2 g, 0.85). Marked "typical weight" like 6.
8. Otherwise it is not weighed: "2 chicken breasts", "1 cup chopped onion", "3 eggs" in a UK recipe, "1 tsp ground
   cumin" (the source weighed the seed).

A range ("2-3 tbsp") is counted half way, and marked; the list buys its top. A weight of whole things *given by the
recipe* is turned into what is eaten by CoFID's edible proportion for that food, or counted against its "weighed with
skin" row where there is one. A USDA portion weight is the edible part already, and nothing is taken off it again. A
tin's weight, for a food whose figures are for it drained, is drained by CoFID's edible proportion for that tinned
food; "drained weight" on the line is taken as it is. A weight on its own is what goes in the pan: "500g potatoes,
peeled" is 500 g of potato.

**What becomes of it** (`Outcome`):

- *Counted*, with caveats that say how (`Caveat`): range, CoFID density, typical weight, drained, edible part, weighed
  whole, amount guessed by the reader, corrected by you, from a label. A counted food with no figure for a nutrient
  ("N", an empty cell, carbohydrate with no starch figure, fibre with only NSP) leaves that nutrient short, and unknown.
- *Not in the sum, and settled* (`Skip.settled`): you said it isn't eaten; or every figure of it is a measured nought
  (salt, water, bicarbonate of soda).
- *Left out by the app, and not settled*: optional; "to serve" with no amount; a seasoning (herbs, spices, garlic,
  ginger, chilli, mustard, raising agents) with nothing to say what it weighs; a pinch or a dash. Listed under "Left
  out", and the estimate is "so far", not complete, until you agree to them: once, for all of them, under the list
  ("These are fine to leave out"). A seasoning the recipe *weighs* is never here: it goes on like any other line, so
  "10g paprika or cayenne" and "10g mustard" are asked, and what is counted carries its caveats. A doubt about a
  seasoning with no weight is not worth a question, and it is left out and listed.
- *Unresolved*, a gap (`Gap`): unknown food, which food, no amount, needs a weight, needs the weight without its
  waste (for a tin: its drained weight), one of two, or a line the reader flagged. ("Juice of 1 lemon" is flagged for the shopping list's sake; read as
  juice, it is not a doubt here.)

### The sum

Exact fractions (`Exact`, on `BigInteger`) from the table's cell to the portion. Nothing is rounded until it is shown.
Per nutrient, a total is the sum of what is known, and the numbers of counted lines with a figure, with a trace, and
with none. A trace, CoFID's "N" and an empty cell are never zero (`Figure`).

Two figures are converted before they are added, so that the table and a label are added like with like
(`nutrition/SOURCES.md`): **carbohydrate** from CoFID's monosaccharide equivalents to weight (starch ÷ 1.10, the rest
÷ 1.05, per the CoFID user guide), and **fibre** is AOAC only, never CoFID's NSP.

A portion is the batch divided by the portions: the number you confirmed for this recipe as it is, else what the recipe
says it serves, else nothing. There is no default. Without portions the card shows the whole recipe and "Set portions".

### What the card says

What a nutrient's figure can speak for is its `Coverage`:

| Coverage | When | The card |
|---|---|---|
| `COMPLETE` | every line counted, settled, or left out with your agreement | "About 476 kcal · 37 g protein" |
| `SO_FAR` | nothing to review; lines left out by the app, not agreed | "Estimated so far: …" and "N left out" |
| `PARTIAL` | a line to review, or a counted food with no figure | "Partial estimate: …" and "Review N ingredients" |
| `NONE` | no counted line has a figure | "energy not known"; with nothing at all, "Not worked out yet". Never 0 |

It never says "at least": a range counted half way or a typical weight is not a floor. Fat, carbohydrate and fibre
are behind "Details", each "About 8.6 g", "8.6 g so far", "8.6 g, partial", "A trace" or "Not known"; then where the
portions came from, what was left out (and whether agreed), what is not eaten or has nothing in it, how many amounts
were estimated, and the source line, which names CoFID and FoodData Central and says it is an estimate.

Energy is CoFID's own kcal. Nothing is recomputed from macros.

### Corrections

For nutrition only. A correction changes no recipe line, no list row and no rev.

- Which food it is (search the table), what the eaten part weighs, "not eaten", "count it" for something left out.
- A pack's label: per 100 g (with the line's weight or yours) or per portion (and how many went in). Checked for
  slips: a number, not negative, at most 900 kcal and 100 g in 100 g, and energy that fits the protein, fat and
  carbohydrate (`LabelEdit.problem`).
- Portions made.
- "These are fine to leave out": the lines the app left out, agreed to once (`NutritionEdits.agreed`). What is kept is
  `RecipeIdentity.omittedHash`: a hash of the recipe, the food table's version, and every line left out with the reason
  it was (`LineKey` and `Skip`). The calculator works out the same hash from what it leaves out now
  (`RecipeNutrition.omittedToken`) and the agreement stands only while the two are equal.

They are kept as JSON in `RecipeNote.nutrition`, with the library entry, so they go wherever its stars go: through
Edit and Add again, into a backup, out with the note when the recipe is gone for good, back with its Undo.

**Which line.** A correction names a line by a hash of what the line says (text, name, amount, range, unit, metric
alternative, note, section, optional, and the locale), which of the lines saying exactly that, and how many of them
there were (`LineKey`). So:

- "Add to list" and Edit store new copies with new row ids. Lines that say the same keep their corrections.
- A line whose amount, name, state or note changed has another hash. Its correction is not used. It is kept, unused,
  so that putting the line back finds it again.
- Of two identical lines, with one removed, neither keeps a correction: nobody can say which is left.
- Portions made are tied to a hash of all the lines. Any change to the recipe and the portions fall back to what it
  says.
- The agreement to what was left out is to that list and no other. One more line left out (a "not eaten" or a "count it"
  taken back), one fewer, another reason, an edited recipe, a new food table: the whole list is shown to be agreed
  again, and no line is ever settled by an agreement it was not in. The stale agreement is kept, unused, and stands
  again if the list comes back to exactly what it was. The screen sends the list it was showing; if that is not the
  list now, nothing is kept and it says "What is left out has changed. Look again."
- A correction naming a food a later table no longer has makes the line a question again.

Nothing derived is stored, so a new food table changes the estimate without a migration.

### Remembered for other recipes

A correction is of one recipe, and stays so by default. Two kinds of correction can also be remembered, each only
because "Remember for other recipes" was ticked on it (off every time the page opens), and each shown for exactly
what it is before it is kept:

- **Which food a name means**: "“milk” is Milk, whole, pasteurised, average". Only for a line whose name the table
  does not settle by itself (unknown, or one of several).
- **What one of something weighs**: "1 medium egg = 58 g", "1 chicken breast = 150 g", "1 cup chopped green onion =
  50 g". The edible part, of one; typed or looked at in a field of its own ("One weighs, g", the weight above shared
  among as many as the line says). Never the recipe's total.

They are `UsualEntry`s, in a table of their own (`NutritionUsual`, at most 500). They hold no result, name no recipe
and touch nothing of the list. Every saved recipe's estimate is worked out with them the next time it is read, the
ones saved long before included: that is what "Used in every saved recipe that says this, now and later" says.

**What a line has to say** for an entry to apply (`Said`, `LineReader.said`): the same name, word for word after
case, accents and plurals (its size aside); the same *marks*, which are every other word on the line not known to
say nothing about the food (its amount, its unit, how it was cut, "the", "of"); and the same region (an American
recipe, or any other). The list of words that say nothing is the short one; a word the reader has never seen
("mini", "oat", "smoked", "skin", "duck", "organic") is part of what the line says, and a line with it is another
line. For a weight, also the same food (its id, CoFID row and state, so raw is not cooked), the same unit as written
("each", "fillet", "cup"), the same size ("large" is not "medium", and neither is no size), and for a cup or a spoon
the same cut and packing ("chopped" is not "finely sliced"). Nothing is matched nearly; there are no aliases.

**Order.** A weight in the recipe; then what you said about this recipe's line; then what is remembered; then the
table's own reading and its typical weights. So what is remembered fills in where the reader has no answer or only a
typical one ("an onion is 143 g until you say"), and never overrules the recipe or a correction of yours.

**Never learnt from, never applied to**: a line that is optional, a pinch, or "A or B"; one left out by the app or
"not eaten"; a label (per 100 g or per portion); portions; the agreement to what is left out; a tin, jar or packet
(what a pack holds is the shop's); anything weighed with its bone, skin, shell or peel; a seasoning, salt or water;
and a count of parts, not whole things ("2 chicken breasts (halves)", "4 pieces": nobody can say how many whole
ones; `LineReader.countsParts`). A real fraction is a count ("½ lemon", "1 1/2 chicken breasts", "half a dozen eggs"),
whole things cut up afterwards are still whole ("halved", "cut into 8 wedges"), and a part in the food's own name
("chicken breast halves") is another thing by name.
**Applied but not learnt from**: a range ("1-2 eggs", counted half way and marked) and an amount the reader guessed.
**Offered, never applied**: a line the reader flagged, one where the recipe gives a weight of its own that could not
be used ("2 chicken breasts (about 300g)"), and one with another amount on it ("2 onions (3 if small)"). The line
is still asked; one tap puts the remembered figure in, for that recipe, to be looked at and saved. What is offered is
one food's: with another food chosen on the page it is not offered, and a weight it put in goes with the food it was
for.

**Said to be yours.** A line counted this way says "your usual weight" or "your usual food", its page says "Your
usual weight: 1 medium egg = 58 g. Not weighed for this recipe.", and it counts among the amounts "estimated from the
recipe". From that page it is changed "for every recipe" (the entry) or for this one (a weight typed there).

**Changed, forgotten, reset** in Settings › Ingredients › Your usual foods, and from a line it was used on. Every
change is of the entry as the screen showed it when its page was opened: one changed or forgotten meanwhile is left
alone and it says "That has changed since. Look again." Forgetting one, or all, puts lines back to the table's own rules; what was said about
any one recipe stays with that recipe. Both have an Undo.

**Stale.** An entry names its food by id, CoFID row and state. A later table without that food, or with another food
under that id, does not use it: the line is a question again. A later table that has learnt the name reads it itself.
**A save is of what its page showed.** Every change to what is kept about a recipe's nutrition is read, decided and
written in one transaction (`ListRepository.changeNutrition`), so two changes made close together are both kept. A
line's page says what it showed when it was opened (`LineSaid`): the recipe, what was then kept about the line, and
for each thing ticked what was then remembered for the same thing, or that nothing was. In the transaction the
line is worked out again from the recipe as saved. If something else was said about the line meanwhile, the recipe
is not the one shown, the line no longer allows exactly that entry, or what is remembered for the same thing is not
what the page saw, nothing is written, the correction included, and it says "That has changed since. Look again."
Where ticking would replace something remembered, the page says so first ("In place of 1 medium egg = 61 g"). The page
for one remembered thing, and "Forget all", hold the entry and the list they were opened on in the same way: whatever
is kept under the same key by the time Save is tapped is not what they showed, and is left alone.

**The agreement to what is left out** is untouched in its logic. What is remembered can move a line into or out of
what is left out ("pepper" remembered as black pepper is a seasoning with no weight): that is another list, with
another token, and it is asked again.

**Backup.** `BackupData.nutritionUsual`. A file is refused whole, before a row is written, if any entry does not read
back, says something impossible, sits under a key that is not its own, is there twice, or there are more than 500.
An older file has none, and restores with nothing remembered (a restore replaces what this phone had, as it does
everything else). An older app reading a newer file ignores them.

### Stage 4E: a wider table, and one of two

Done for one recipe, a four-portion chicken and black bean chilli of which four of seventeen lines were counted, and
for the kind of recipe it is. What changed, and the rule each change is held to (`NutritionWiderTableTest`,
`NutritionChilliJourneyTest`; what it did to the counts: `docs/reports/stage-4e.md`).

**More foods, and whose they are.** 450 CoFID rows chosen for what recipes say (211 before). Where CoFID has no such
food, or has the row and no energy figure for it, the food is USDA FoodData Central's: 53 of them, each named by its
dataset, id and description (`nutrition/foods_fdc.csv`). A `Food` says which (`source`), and its figures are read by
its own source's rules, never the other's:

- CoFID: carbohydrate from monosaccharide equivalents to weight (as before), fibre AOAC only.
- FoodData Central: carbohydrate is "by difference", which has the fibre in it; the food's own total dietary fibre
  is taken out of it and no CoFID factor is applied. With no fibre figure the carbohydrate is not known. Energy is the
  source's own kcal. A figure the download does not give is missing, not nought.

The two sources do not work energy out the same way (CoFID gives fibre no energy; FoodData Central's factors take it
as carbohydrate). The app says so (`nutrition/SOURCES.md`) and reworks neither.

**Ids are for good.** A correction and something remembered name a food by its id. Every id of the old table is still
the food it was (`testdata/nutrition/stage-4a-foods.tsv`, `everyFoodOfTheOldTableIsStillTheFoodItWas`). Where a name
now reads as another row (dried oregano: CoFID's has no energy, FoodData Central's has), the old row keeps its id and
is found by searching; nothing kept about any recipe changes what it means. Something remembered names its row as
`fdc:` and the id for a FoodData Central food (`Food.row`).

**The rest of CoFID, to search.** The other 2,406 rows (alcoholic drinks aside) are in the table as foods nobody chose
a name for (`Food.curated` false, id `cofid_` and the code). No line is ever read as one. They are found on a line's
page by their own name, after the chosen foods, and a food picked there is a correction like any other.

**A spoon of a spice.** Dried herbs and spices have FoodData Central's own spoon weights, so a seasoning the recipe
measures is counted, not left out. A spoon is a spoon of it as the source weighed it (`PortionForm`): "1 tsp dried
oregano" is the leaves' 1 g; "1 tsp cumin seeds" is 2.1 g; "1 tsp ground cumin" has no weight, because only the seed
was weighed, and is left out and listed as before. Nothing is hidden: what is not weighed is still in "Left out".

**One of two** (`LineOptions.kt`, `LineEdit.option`). A line that gives a choice ("3 tbsp chipotle in adobo or 1 tsp
chipotle paste", "½ chicken stock shot or cube") is read from its own words as its sides, each with its own amount. A
side with no amount has the other's; a side that leaves out what both are has it from the other, and only where that
makes a name the table has ("shot or cube" of chicken stock, "vegetable or sunflower oil"). Then:

- Nobody has chosen: the line is a question (`Gap.ALTERNATIVE`, with the sides). Neither side is in the sum. The
  amounts are never added and the first is never taken for being first.
- Chosen (one tap on the line's page): the line is that side read by itself, its own amount and its own food, marked
  as yours. What is kept is the side's own words; if the line no longer has exactly that side, it is asked again.
- Not a choice, and not asked: how it was cut ("sliced or diced"), a range ("1 or 2"), "or to taste", "or another like
  it" (the one thing named is what it is), and two sides that come to the same food and weight ("fresh or frozen
  peas"). Two seasonings with nothing weighed are left out and listed, as they always were.
- **Whatever is said of a chosen side is of that side** (`[4E-3]`): a food, a weight, "count it", and the figures off a
  pack. A label per 100 g goes by that side's own weight, and the page says which weight that is ("50 g in the
  recipe") or that one is needed. Choosing the other side starts again with nothing said.
- **A choice the line no longer has takes nothing with it** (`LineNutrition.choiceGone`): after another reading or another
  table, the weight, food or label said with it is not used for the other side or for the line as a whole. It is kept,
  shown to nobody as an answer, and the line is asked again.
- Said before there was a choice to make, a food, weight or label stands where it doesn't turn on which side was meant:
  the weight is given, or is the same either way, or the label is per portion. Where the weight would have been the
  first side's for being first, it is asked.
- Choosing settles which side, and no other doubt ("1 heaped tbsp …" is still to check). An optional line is still
  optional once a side is chosen, until "Count it". Two seasonings nobody chose between are "One of two seasonings:
  left out", and never counted as the first.
- Nothing is remembered from or applied to such a line: it is a decision about one recipe.

**A tin.** A weight with "drained" straight after it ("240g drained black beans") is what was drained and is not
drained again. A can's weight is the can's: drained once by CoFID's own proportion for that food, and where there is
none (a FoodData Central food) the line asks for the drained weight from the label. Another bean's proportion is not
borrowed. **A pack's figures per 100 g are never multiplied by a drained tin** (`[4E-4]`): where the line says "drained", or
the food's figures are for it drained, the weight on the line is the tin's and the drained weight is asked for, by that
name. A drained weight the recipe gives is used as it is ("240g drained …", "400g can … (240g drained)"). A tin keeps its
own weight only where the table knows the food as one eaten with all that is in it (chopped tomatoes, baked beans); of a
food it doesn't know, a weight is asked. No ratio is applied to a label, CoFID's included: it is that pack's, not a
typical one's. What the label said can be remembered, if that is ticked (`UsualEntry.tin`, `[4E-3]`): for that food and that
size of tin, no more than the tin holds. It is then **offered** on another recipe with the same tin, one tap to put in
and Save to keep, and never used by itself: another brand's tin may hold another weight. It is not offered for another
size, another food, a line that gives its drained weight, or a food whose proportion the table has. It is an entry like
any other remembered one, in the same table and the same place in a backup: no schema change. (An app older than this
one refuses a backup that has one, as it does any entry it can't read.)

**A stock cube** is a seasoning: left out and listed unless the recipe weighs it. Nothing measured says what one
weighs, and CoFID has no energy figure for one.

**Chicken pieces.** No weight measured in the UK was found for a thigh or a breast (`nutrition/SOURCES.md`). The line
is asked; a weight typed once with "Remember for other recipes" answers every later line that says the same.
FoodData Central's are American birds' and are used for a recipe read as American only.

**What it does not change.** No table of the database, no migration, nothing of the meal log or Health Connect. A
logged meal's figures are its snapshot, taken when it was logged: the wider table changes what a recipe reads as
today and nothing already logged or shared (`HealthUnchangedByTheTableTest`). An agreement to what was left out is to a
list under a table's version, so every recipe's is asked once more, as after any new table.

### Limits of 4A

- The estimate is of the ingredients. Cooking losses, fat left in the pan, water boiled off and what is left on a plate
  are not modelled. Raw and cooked foods are different rows, chosen by what the line says.
- Still asked, by kind (as of 4E: 46 of 186 lines on the fifteen recipes of `docs/reports/stage-4a-coverage.md`, where
  it was 57; 60 of 203 on eighteen held-out UK recipes, where it was 71; `docs/reports/stage-4e.md`):
  - *No typical weight*: chicken breasts and other cuts, eggs of no stated size in a UK recipe, a cup of something chopped or shredded,
    brown sugar by the spoon, tortillas by the each, a tin of a food with no sourced drained proportion.
  - *Not in the table*: chipotle, Thai curry pastes, salsa, wine and spirits.
  - *The recipe doesn't say*: "olive oil" with no amount, "milk" (which?), "A or B" until a side is chosen.
- A typical weight is typical. An onion is 143 g here whatever yours weighed, until you say.
- 130 of the 450 CoFID foods have no AOAC fibre figure (dried pulses, dried pasta, spinach, kale, many vegetables,
  fruits and nuts): a recipe with one has a partial fibre figure. Carbohydrate by weight is approximate (sugars up to
  5% under).
- What is remembered matches exactly or not at all. "4 eggs, beaten" and "2 eggs" are the same thing; "2 large eggs",
  "2 free-range eggs" and "2 eggs, hard-boiled" are each another, and are asked once each. On the fifteen audit
  recipes no two lines asked about say the same thing, so nothing there is saved by it
  (`docs/reports/stage-4a-remembered-coverage.md`): it saves the question the next time a recipe says it.
- A word in a note that makes it another food and is on the short list of words that say nothing would be missed.
  The list is cuts, packing, temperatures and joining words (`LineReader.SAYS_NOTHING`); it has no food words in it.
- A metric recipe and a British imperial one are one region; an Australian 20 ml tablespoon is not told apart from 15.
- A food choice cannot be edited, only forgotten and chosen again on a recipe. A label is never remembered, so a food
  outside the table is still typed per recipe: there is no library of your own foods yet.
- A food outside the table is typed from its label, per recipe.
- Wine and spirits are not in the table (CoFID gives them per 100 ml, and what is left after cooking is unknown).
- The review has no Undo snackbar; "Undo my changes" on a line puts it back to automatic.

## Later stages: the seams

Not built. Written down so that 4A does not have to be undone.

### 4B: what you ate

Built: `docs/design/meal-log.md`. What differs from the sketch that stood here: a logged meal keeps its own snapshot
of one portion (taken from the recipe when it is logged, or from the freezer batch, which takes one when it is frozen)
rather than pointing at a shared batch row; nothing is snapshotted by "Mark as cooked", which is not eating; and there
are no favourites for things that are no recipe yet.

### 4C: Health Connect

- Opt-in. A `NutritionRecord` per portion eaten, with a stable `clientRecordId` (the portion's own id) and
  `clientRecordVersion` (bumped on an edit), so a retry or a restore upserts and never doubles.
- An edit rewrites the record; a delete deletes it; a restore from backup reconciles by id.
- A nutrient that is not complete is left out of the record, not written as 0. Health Connect has no "at least".
- BangGym reads only records whose origin is HyperShop, shows which days were logged, and makes no claim about
  adequacy. It changes no training plan.
- New permissions arrive here and not before. 4A adds none (`tools/check_manifest.py`).

### 4D: the watch (optional)

- A Meals screen on the Forerunner: today's cooked recipes, a portion in steps of 0.5.
- The existing op/ack channel: each "ate" is an op with an install id and sequence, acknowledged durably, and applied
  once however often it is sent. An additive message type, so no protocol version bump.
- Nothing of 4A touches `WatchProtocol.kt` or `garmin/`.
