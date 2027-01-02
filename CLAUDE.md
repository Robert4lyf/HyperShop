# HyperShop

Personal Android shopping-list app (Kotlin/Compose/Room) with a Forerunner 245
companion (Monkey C, Run 2). Share a recipe; Claude parses the ingredients;
review, tick what is in stock, merge into an aisle-sorted list. Local-first:
no backend. The only network calls are fetching recipe pages (and a saved
recipe's own photo, through the same `SafeFetcher` checks) and calling Claude
with your own key. The meals you log can be written to the phone's Health
Connect, once you turn that on (`docs/design/health-connect.md`); it is not a
network call, and nothing is read there but what HyperShop wrote.

Design: `PLAN.md`. Where the build is: `PROGRESS.md`. Conventions copied from
`robert4lyf/BangGym` (see `docs/decisions/000-template.md`).

## Layout

| Path        | What |
| ----------- | ---- |
| `android/`  | Gradle build. `:core` (pure JVM model, catalogue, rule parser, merge, sync codec), `:data` (Room), `:extract` (safe fetch + extractors), `:claude` (Claude client), `:app` |
| `garmin/`   | Connect IQ watch app (Run 2) |
| `catalog/`  | Ingredient catalogue CSVs + sources |
| `nutrition/` | Food table for recipe nutrition: which CoFID 2021 rows, their names, sources (`SOURCES.md`). Not the catalogue |
| `testdata/` | Golden data (frozen), page fixtures, sync vectors, Claude responses |
| `tools/`    | `verify.sh` (the gate) and helpers |
| `docs/`     | ADRs, specs, hand-off. `docs/health-connect-contract.md` is what BangGym's reader goes by |

## Commands

```bash
tools/verify.sh                          # the gate; must be green before every commit
cd android && ./gradlew test             # unit tests (all modules)
cd android && ./gradlew :app:assembleDebug
python3 tools/check_protocol_parity.py   # once garmin/source/Protocol.mc exists
python3 tools/nutrition/build_reference.py --check   # the food table is fresh and unedited
```

Maven Central rate-limits this container (HTTP 429). Use `--max-workers=1`
and retry; `verify.sh` already does.

## Agent rules (PLAN.md §6)

- Resume from `PROGRESS.md` at the first unchecked item of the current run.
  Never redo checked items, never start the next run.
- One commit per sub-step, titled `[<step id>] …`, with `PROGRESS.md` updated
  in the same commit.
- Versions are frozen (`android/gradle/libs.versions.toml`). Problems go in
  `docs/KNOWN_ISSUES.md`, not in a bump.
- **Golden data is never edited to make a test pass.** A real fix is its own
  `golden-fix:` commit touching nothing under `android/`, with `CHECKSUM` and
  `testdata/ingredients/CHANGES.md` updated. At most 3 per run.
- Never print `HYPERSHOP_ANTHROPIC_API_KEY`. `verify.sh` scans for `sk-ant-`.

## Rules that are easy to get wrong

- **Every write goes through the repository** in `:data`. ViewModels never
  touch a DAO.
- **Nothing touches the list before start-up is `Ready`** (`AppContainer.startup`).
  A restore the process died in is finished first, then the watch epoch and
  the catalogue re-key. The UI shows `StartupScreen`, the watch coordinator
  holds its inbox, and shares and import workers `awaitReady()`. New
  background entry points must wait the same way.
- **A planned meal is not a recipe use.** `PlannedMeal` is the plan; its
  shopping is the use it is linked to (`useId`). Since Step Z the plan has no
  screen of its own, but it is still written: "Add to list" on a saved recipe
  goes through `Planner.addToList`, the review's own `apply` with `plan`,
  planning and linking it in the same transaction. A finished trip leaves the
  plan alone. Recipes' "Most used" order counts these meals (Step AA). An import plans itself for this week, and an edit relinks: keep
  `apply`'s `plan` and `replacing` paths doing that.
- **Nothing undoes a purchase.** Remove from list, Undo of Add to list
  (`Planner.takeBack`), a recipe's servings and Buy again's Undo take back only
  unbought shares (`ShoppingList.withdraw`). Never call `removeUse` on a use
  with a covered contribution to "remove a recipe".
- **A review line is known by its occurrence, never its text.** A recipe can say
  "100 g sugar" twice. Corrections and removals are filed by `LineOrigin`
  (source text + occurrence) and laid over Claude by `LineIdentity.reconcile`,
  which never moves a correction it cannot line up. `rawLines` is what Claude
  reads and stays as the recipe wrote it. To show a recipe's lines use `LineIdentity.written`: several
  ingredients can share one line, so a line per ingredient repeats it.
- **A saved recipe's rating, notes, photo and method belong to its library entry**
  (`RecipeNote`, by `LibraryRecipe.key`), not to a copy: Edit and Add again
  make new copies. The method is the page's own text as imported (a step a
  line), shown as plain text only and never sent to Claude. A photo is a bare file name in `RecipePhotos`' folder,
  re-encoded by the app, never a path and never the bytes as fetched.
- **A collection's hand-made ticks stand over its ingredients.** `RecipeCollection.ingredients` fills it when read
  (`CollectionRule`; nothing is stored for a match); `CollectionRecipe` holds only what was put in or kept out by hand,
  by `LibraryRecipe.key`. Never write the matches down, or a recipe corrected later stays where it no longer belongs.
- **What a recipe serves is a label, never a factor.** "Set servings", Edit's "Serves N" and the review where the recipe
  gives none say how many it serves as written (`servingsOriginal`): no amount moves, and its uses on the list are
  relabelled (`relabelUse`), not rescaled. Only "− Serves N +" on something already known scales (`rescaleUse`).
- **Juice is rounded to whole fruit after the servings, never before.** `Merger.juiceAsFruit` takes the scale, and a
  change of servings on the list goes through `ListRepository.rescaled`, not `ShoppingList.rescaleUse` alone.
  Lemon and lime juice are always the fresh fruit, never a bottle, even where the recipe says bottled: the catalogue has no such
  ingredients (`Retired` turns what older lists, edits and backups say of one into the fruit).
- **A review's "at home" choices are kept by line as well as by row** (`ImportResult.atHomeLines`): Claude's reading gives a
  row another key, and a new row of its starts as an import's would.
- **"Goes well with" claims only what the list would say.** `GoesWell` says "1 pot does both" from `Display.whole`, the list's
  own pack count, never from a guess: an amount or a pack size that isn't known is only "shares". Nothing of it is stored.
- **The cooking view's amounts are for show.** "Cooking for N" (`LineScaler`) never writes: not the list, not the
  recipe. A line whose rewrite doesn't read back as exactly the old amount times the factor stays "As written".
- **"Ready to cook" is a mark on the library entry** (`RecipeNote.readySince`), not a state of the list: finishing a shop, or taking the
  last unbought thing off after one, sets it on the saved recipes bought for with nothing left to buy, or it is set by hand; only
  "Mark as cooked", deleting the recipe or an Undo clears it. It adds
  nothing to the list, the plan or "Most used".
- **A recipe's nutrition is worked out, never kept, and never reads the list** (`docs/design/nutrition.md`).
  `NutritionCalculator` takes the saved recipe as written (`RecipeLine.parsedJson`, `servingsOriginal`) and what you said
  about it (`RecipeNote.nutrition`, corrections only), and nothing of contributions, ticks, home deductions, trips or
  planned meals; nor the shopping catalogue, its `gramsEach`, `gramsPerCup` or pack sizes. A correction is known by what
  its line says (`LineKey`), not by a row id: "Add to list" and Edit make new copies.
- **No figure in the food table is typed.** `reference.tsv` is the CoFID 2021 workbook's own cells, USDA FoodData
  Central's own figures and portion weights, and the numbers of quoted lines of three UK sampling reports, generated by
  `tools/nutrition/build_reference.py`; "Tr", "N", an empty cell and a figure a download does not give are never a zero
  (`Figure`). A food is a code and its name in `nutrition/foods.csv`, or, only where CoFID has no such food or no energy
  for it, a FoodData Central dataset, id and description in `foods_fdc.csv`; a weight is an FDC id and a portion's wording
  in `portions.csv`, for the same food in the same state, or a report's own lines in `weights_uk.csv`; never a number.
  **An id is never given to another row**: corrections and what is remembered name foods by id. A weight in the recipe always wins, a size on
  the line is matched to that size only, and what nothing says (a chicken breast, a tin's size) is asked, not assumed.
- **A food's figures are read by its own source's rules** (`Food.source`). FoodData Central's carbohydrate is "by
  difference" and has the fibre in it: the food's own fibre is taken out and CoFID's 1.05 and 1.10 are never applied to
  it; with no fibre figure it is not known. Energy is each source's own kcal and is not reworked. No name in `names.csv`
  points at a row nobody chose (`Food.curated` false): those are found by searching and picked by hand.
- **"A or B" is chosen, never added up and never guessed** (`LineOptions.kt`, `LineEdit.option`). Unchosen, the line is a
  question and neither side is in the sum; chosen, it is that side alone, with its own amount and food, and the choice
  stands only while the line still has exactly that side. What is said with it (a food, a weight, a label) is of that side
  too, and is not used for the other or for the whole line once the choice is gone (`choiceGone`). A spoon of a spice is weighed as the source weighed it
  (`PortionForm`) or not at all; a weight with "drained" after it is not drained again; a can with no sourced proportion
  asks for its label's drained weight, and another food's proportion is never borrowed; remembered (`UsualEntry.tin`), it is
  offered for the same food and size of tin and never used by itself. A label per 100 g never goes by a tin that is drained,
  nor by one of a food the table doesn't know (`writtenGrams`).
- **An estimate says how much of it there is** (`Coverage`): "About" only when every line is counted, settled (not eaten;
  salt, water) or left out with your agreement. Lines the app leaves out (optional, to serve, seasonings with no weight)
  make it "Estimated so far"; a gap makes it "Partial estimate"; a figure nobody has is "not known", never 0, and never
  "at least"; only traces is "a trace". The agreement is to that exact list (`RecipeIdentity.omittedHash`: lines, reasons,
  recipe, table) and to no line that joins it later. A seasoning the recipe weighs is read like any other line. Carbohydrate is by weight (CoFID's monosaccharide figure converted, `Food.carbohydrate`); fibre is AOAC only.
- **Nothing about nutrition is remembered for other recipes unless it was ticked.** A correction is of one recipe.
  "Remember for other recipes" (off each time) keeps a `UsualEntry`: which food a name means, or what *one* of something
  weighs, never a total. It applies only to a line that says exactly the same (`Said`: the name, every word not known to
  say nothing, the region; for a weight also the food, unit, size and cut), after a weight in the recipe and after what
  you said about that recipe. Never learnt from or applied to optional, pinch or "A or B" lines, labels, left-out lines,
  tins and packets (but for a tin's drained weight, which is only offered), anything with its bone or shell, seasonings, a count of parts ("(halves)"). A line in doubt is
  offered it, never given it. Add a word to `LineReader.SAYS_NOTHING` only if it cannot make a line another food or
  another weight. Every change to what is kept about a recipe's nutrition goes through `ListRepository.changeNutrition`
  (read, decide, write in one transaction) with what the page showed (`LineSaid`, `UsualChange.was`): never read in
  the view model and written later, and never a remembered value written over unseen.
- **Only "Log" logs a meal** (`docs/design/meal-log.md`). `MealLog.log` is the one insert into `MealLog`, asked for by the
  review's own button with an id the screen made once (the same id again writes nothing). Buying, planning, "ready to
  cook", "Mark as cooked", freezing and taking a portion out of the freezer never log one, and logging one never touches
  the list, the plan, a rev or the freezer, unless the review's "Take N out of the freezer" was ticked (one transaction).
  In `log` and `undo` every check comes before the first write, so a refusal changes nothing; a meal is of the very thing
  its review showed (`MealPreview.isWhatWasShown`: name, recipe, figures, freezer line and batch), eaten at a time that
  has come; portions leave the freezer only as the whole portions eaten; an Undo is whole or does nothing and says why.
- **A logged meal's figures are a snapshot, never worked out again.** `MealSnapshot` is one portion as it stood when
  logged (or, for a freezer batch, when frozen: `FreezerEntry.batch`); what was eaten is that times the portions,
  exactly. An edit changes portions and time only (and what was typed, for something typed). Nothing known is never 0:
  a recipe with no portions set, or a batch frozen before v23, is logged as not known, and today's recipe is never
  passed off as an old batch's figures. A day's figures are "Logged", never a total, and never say the day is complete.
- **A portion of a saved recipe is a portion of a batch** (`CookedBatch`, `docs/design/meal-log.md`, "Batches"), and never more than
  is left of it: checked in the transaction that writes, in `MealLog.log`, `edit` and `restore`. Only asking begins one (the review's
  "Portions made" or "Start new batch" with "Log", or "Start" on the recipe's page): never opening, buying, planning, cooking or
  freezing, and no date, edit or count ends or refills one. What is left is worked out (`made` − `gone` − its live meals), never
  stored; `made` and its snapshot never change. What it serves is offered, never assumed: not known, it is asked. Meals from
  before batches (`batchId` null) are never given one. Portions moved from a batch to the freezer (`CookedBatches.freeze`) are a
  line of their own (`FreezerEntry.batchId`), never joined with any other, never told by their figures or their time; and an Undo
  that moves one goes by its `FreezerReceipt` (line, batch row, epoch just as they were) or does nothing and says why.
- **Sharing with Health Connect is off until its switch is tapped** (`docs/design/health-connect.md`), and that tap is
  the only thing that asks for the permission (`WRITE_NUTRITION`, the only health permission: `check_manifest.py`).
  Only the meal log is shared, a record per logged meal, made from its snapshot and portions by `HealthMapper` and from
  nothing else: a figure that is not `Coverage.COMPLETE`, or is a trace, is absent, never 0; nothing is clipped; no
  name, recipe or device. A record's id is `hypershop.meal.1.` and the meal's UUID (`HealthContract.isMealId`), and
  nothing else is one. A change to what is shared or how is a change to `docs/health-connect-contract.md` and a new
  `HealthContract.VERSION`.
- **A meal is marked for Health Connect in its own transaction** (`HealthShare.changed` in `MealLog.log`, `edit`,
  `delete`, `restore`, `undo`): a new write to `MealLog` must mark too. The sync (`HealthShare.sync`) works from the
  meal as it is, never a queued operation; runs one pass at a time, in the foreground only (a committed mark, coming
  back to the app, "Sync now"), with no worker or timer; and leaves a failure until its `retryAt`. **Every call that
  changes Health Connect goes through `admit` first**, singly: foreground, permission, then in one transaction the
  switch, the log's `generation` and each meal still exactly the row that was read, with the attempt noted there. A new
  outbound call must too. Only `HealthConnectStore` knows the SDK.
- **A record is written over or deleted only when it is this install's own last write** (`HealthLedger.mine`,
  `HealthPlanner`). Any other record under a meal's id is left and counted (`CONFLICT`), never gone above, whatever
  its version; a write found not to have been taken is never called done. A meal that was here before (not `owned`:
  restored, or logged while sharing was off) is written only after a look over everything shows nothing there, and is
  held back where that cannot be seen (`UNVERIFIED`); "not there" is believed only once a look has shown a record of
  ours. Do not add a path that raises a version above a record the ledger did not write.
- **Health Connect is never made to match a backup, and never emptied by date.** A restore turns sharing off, sends
  nothing, makes it another log (`generation`) and ends `owned` (`HealthShare.restored`, in the restore's transaction);
  neither table is in a backup file; a database that turns up on another install has its ledger emptied (`checkEpoch`).
  A record removed in Health Connect is not written again. Deletes are by a meal record's `clientRecordId` only, and
  "Remove from Health Connect" forgets only what it saw go and is `complete` only on a look it can believe; each of
  its calls, the single ones after a refused batch and the last look included, goes through `admitRemoval` first.
- **The freezer is not stock.** `FreezerEntry` never touches the list or a review, moves no rev, and outlives its recipe.
- **Room enums are stored by name**, never ordinal.
- **An item's amount is the sum of its contributions.** Never store a total.
  A row marked in stock on review adds nothing.
- **Ticks never create stock.** A tick covers exactly the contributions that
  existed at that moment; later ones start uncovered.
- **`Item.rev` is bumped in the same transaction** as any change to the
  item's contributions, ticks, aisle, the units setting, or the catalogue.
- **The wire protocol is declared twice** — `WatchProtocol.kt` (in `:core`)
  and `garmin/source/Protocol.mc`. Change both. The watch app id lives in
  `WatchProtocol.WATCH_APP_ID` and `garmin/manifest.xml`.
- **Do not bump the protocol version for an additive key or message type**
  (BangGym's rule). Both sides drop a payload whose `v` differs.
- **Watch input is untrusted:** check types and ranges, cap sizes, and never
  put it into SQL strings or paths.
- **Claude is only called while the review screen is in the foreground.** A
  share intent on its own never spends money.
- **No `CAMERA` permission**, and only the launcher and share activities are
  exported. `verify.sh` checks the merged manifest. The one alias Android 14 requires for a health permission
  (`ViewPermissionUsageActivity`) is held to the system's `START_VIEW_PERMISSION_USAGE`, and the Health Connect
  library's own exported service is removed in the manifest: keep both so.
- **No Bluetooth permissions.** The Connect IQ SDK binds to Garmin Connect.
- **`RECORD_AUDIO` is for voice only** (Settings › Advanced › Voice test in
  debug builds, voice mode later): a non-exported `microphone` foreground
  service, started from the screen, never storing audio.
