# Recipe nutrition (Stage 4)

An honest, low-effort estimate of what is in a portion of a saved recipe, for UK home batch cooking. Later stages let
you say what you ate and pass that to Health Connect, where BangGym can read it. It is not a calorie diary yet, and
Stage 4A logs nothing.

This note is the design of Stage 4A, which is built, and the seams it leaves for 4B to 4D, which are not.

## Stage 4A: what is built

| Part | Where |
|---|---|
| The food table: 211 CoFID 2021 foods, 428 names for them, 102 USDA portion weights, provenance | `nutrition/`, `tools/nutrition/`, `nutrition/SOURCES.md` |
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
7. Otherwise it is not weighed: "2 chicken breasts", "2 potatoes", "1 cup chopped onion", "3 eggs" in a UK recipe.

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
  waste, one of two, or a line the reader flagged. ("Juice of 1 lemon" is flagged for the shopping list's sake; read as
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

### Limits of 4A

- The estimate is of the ingredients. Cooking losses, fat left in the pan, water boiled off and what is left on a plate
  are not modelled. Raw and cooked foods are different rows, chosen by what the line says.
- Still asked, by kind (`docs/reports/stage-4a-coverage.md`, 57 of 186 lines on fifteen real recipes, none of the
  fifteen with nothing asked):
  - *No typical weight on purpose*: chicken breasts and other cuts, potatoes, eggs in a UK recipe, a cup of something
    chopped or shredded, brown sugar by the spoon.
  - *Not in the table*: vegetable stock, curry pastes, fish and oyster sauce, salsa, tortillas by the each, spirits.
  - *The recipe doesn't say*: "olive oil" with no amount, "milk" (which?), "A or B".
- A typical weight is typical. An onion is 143 g here whatever yours weighed, until you say.
- Thirty foods have no AOAC fibre in CoFID (dried pulses, dried pasta, spinach, kale): a recipe with one has a partial
  fibre figure. Carbohydrate by weight is approximate (sugars up to 5% under).
- What is remembered matches exactly or not at all. "4 eggs, beaten" and "2 eggs" are the same thing; "2 large eggs",
  "2 free-range eggs" and "2 eggs, hard-boiled" are each another, and are asked once each. On the fifteen audit
  recipes no two lines asked about say the same thing, so nothing there is saved by it
  (`docs/reports/stage-4a-remembered-coverage.md`): it saves the question the next time a recipe says it.
- A word in a note that makes it another food and is on the short list of words that say nothing would be missed.
  The list is cuts, packing, temperatures and joining words (`LineReader.SAYS_NOTHING`); it has no food words in it.
- A metric recipe and a British imperial one are one region; an Australian 20 ml tablespoon is not told apart from 15.
- A food choice cannot be edited, only forgotten and chosen again on a recipe. A label is never remembered, so a food
  outside the table is still typed per recipe: there is no library of your own foods yet.
- 211 foods. A food outside them is typed from its label, per recipe.
- Wine and spirits are not in the table (CoFID gives them per 100 ml, and what is left after cooking is unknown).
- The review has no Undo snackbar; "Undo my changes" on a line puts it back to automatic.

## Later stages: the seams

Not built. Written down so that 4A does not have to be undone.

### 4B: what you ate

- One tap for a portion (and ½, 1½, 2) from the cooking view, from this week's meals and from the freezer.
- A **batch snapshot**, immutable: when a recipe is cooked, the estimate as it stood is frozen into a row
  (`recipe` hash, reference version, batch totals per nutrient with their unknown and trace counts, portions made, the
  date). Portions eaten point at a snapshot, never at the live recipe, so a later edit or a new food table cannot
  rewrite a day already eaten. `RecipeNutrition` already carries everything a snapshot needs; `Exact` values are
  stored as text.
- A frozen portion carries its snapshot's id (`FreezerEntry` gains a nullable column), so a portion eaten in March is
  the batch cooked in January.
- Extras and favourites: things eaten that are no recipe (a label's figures kept by name).
- A partial estimate may be logged, and stays marked partial for good. It is never rounded up to complete.
- Seam in 4A: `Totals * Exact` and `/ Exact` are exact; `PortionsFrom` and `complete(nutrient)` travel with the totals.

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
