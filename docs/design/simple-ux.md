# Simpler everyday use: structure, words and what each action changes

Step Q wrote the first version of this page. Step Z ("fewer concepts") replaced it: the app has fewer screens,
fewer modes and one word per idea. The data model is unchanged; every action calls an existing operation.

## Structure

| Destination | Answers | Main action |
|---|---|---|
| **Shopping list** | What is there to buy, in store order? | Type to add. Tick. **Finish shopping** once something is bought. |
| **Recipes** | What is saved? | **Add to list** on a recipe. Add a recipe (link, typed, photo). |

- Settings is a gear at the top of each; its first row is Walking order (Step AD). Its own screens (Ingredient library, Walking order, Debug, Voice test) have
  a back arrow.
- The freezer is a snowflake in the Recipes title row, with a back arrow of its own.
- A share opens the review; the widget and the launcher shortcut open the list.
- There is no Meals tab, no shopping mode and no food-at-home check. Planned meals are still written for the current
  week (an import plans itself, an edit relinks), so backups and the data rules hold; they have no screen of their own.

## One word per idea

| Idea | The word | Not |
|---|---|---|
| Put a saved recipe's ingredients on the list | **Add to list** | Add meal, Plan, Save and add meal, Make shopping list |
| How many unbought items | **N to buy** | N left, still needed, to add (on the list) |
| An item or a recipe's items all bought | **bought** ("2 bought", "Bought ✓", "All bought") | done, Done ✓ |
| Nothing to buy, but not because it was bought (all of it set aside) | **Nothing left to buy**; a card says "2 set aside" | All bought |
| Take a recipe's items off the list | **Remove from list** (only what is unbought goes) | Remove meal, ✕ |
| Delete a saved recipe | **Delete recipe** | Remove from your recipes |
| The order of saved recipes | **Most used** (the default: added to the list most often, then most lately, then newest saved); **Recently saved**, **Highest rated**, **A–Z**. The sort control shows from 10 recipes | Your usual, Recently added |
| A saved recipe's card (Step AD) | one compact card: a square thumbnail (its photo cropped, or its art), the title, one status line that never wraps (the site, else "Serves 4"), then **Add to list**, or **✓ On your list** ("twice" when it is there twice) with "− Serves 4 +", or **Set servings** when the recipe doesn't say. Every card is as tall. "last added 3 days ago" and the stars are on the recipe's page | added today, 12 ingredients, planned 3 times, cooked once, a photo band |
| Saved recipes that share a shop | **Goes well with**, and why: "1 pot of double cream does both · shares coriander" | Pairs with, similar recipes, suggested, recommended |
| Cooked food put away | **Freezer**, **portions** ("4 portions", "Frozen 4 Dec · 3 weeks ago") | Leftovers, stock, use by, best before |
| A named group of saved recipes | **Collection** ("Batch cooking", "Summer", "Chicken") | Folder, tag, category, cookbook |
| Something is already at home | **At home** (an unticked review row; staples in Settings start unticked) | Have it, Have some, I have some |
| Can't get it on this trip | **Can't find it** → *Set aside for this trip*; **Found it** takes it back | Unavailable, Not available today |
| End the trip | **Finish shopping** | Done |
| Leave a review for now (it waits on the "N recipes ready to review" card) | **Review later** | Later |
| Keep a reviewed recipe without adding it | **Save recipe only** (review ⋮ menu) | Save recipe, Save for later |
| Correct the words a recipe line was read from | **Fix the recipe's text** (review row sheet) | Edit the line |
| Say the app read something wrong | **Report a wrong reading** (review row sheet, item sheet) | This is wrong |
| A line offering "A or B", or a range written backwards ("3–2 cloves") | its **readings** as chips, the one in use selected with a check (TalkBack: "Selected" / "Not selected"), the same for both | Check: has 'or', Use B instead, swap |
| How much a review row adds | the amount alone ("200 ml"); with the item on the list already, "200 ml · 700 ml with what's on your list" | +200 ml, → 700 ml on the shopping list |
| The row sheet's amount field | **Amount in the recipe** (it sets the line's own amount, which servings then scale) | Amount, Amount to buy |

On the review, lines still to go on the list are counted as **N to add** ("4 to add · 1 at home") and the button reads
**Add to list · N items**: they become "to buy" once they are on the list.

## Actions and what they change

| Words | Where | Changes |
|---|---|---|
| **Add to list** | Recipes card and sheet | `Planner.addToList` → `ListRepository.addSavedRecipe(plan = true)`: the review's own `apply`, planned for this week and linked in its transaction. Undo: `Planner.takeBack` (`unplan`: only unbought shares). Adds made while the last add's message is up join it: "3 recipes added · 12 to buy", one Undo for all, latest first |
| **Add to list · N items** | Review | review `apply` (plans itself; an edit relinks) |
| **Save recipe only** | Review ⋮ | review `saveForLater` |
| **Checkbox** (ticked = add; unticked rows are greyed and say **At home**) | Review row | the row's decision (in stock); staples from Settings › Always at home start unticked; TalkBack reads the row as one node (name, amount, "Will be added" or "At home, not added") and toggles it with "Mark at home" / "Add to list" |
| **✓ On your list** | A recipe on the list: its Recipes card (beside the servings) and sheet | says it is on the list (one TalkBack node), until **Finish shopping** even once all of it is ticked; a recipe not on it shows **Add to list** and its servings as plain text instead |
| **− Serves N +** | A recipe on the list: its Recipes card and sheet (in place of Add to list), and its card on the list (Group by recipe, ⋮) | `Planner.setUseServings` on each press (the meal and the use rescaled together; what was bought stays bought). On the list twice, the latest is changed and the card says "on the list twice" |
| **Set servings** | In place of "− Serves N +" on a recipe that doesn't say how many it serves (its Recipes card and sheet), and on its **Edit** screen, which shows "Serves N" once there is one, to correct | how many it serves *as written*: `setRecipeServings`, or the edit's own save. No amount changes, on the recipe or on the list: what is on the list went on as written, so it is for that many. The review's "Serves ?" does the same for a new recipe. Never the stepper on Edit: that one changes what is bought |
| **Goes well with** (up to two recipes under the card of the one just put on the list from Recipes, each with **Add to list**; ✕ puts it away; up to three on any recipe's page, those on the list first) | Recipes; a recipe's page | nothing stored: `GoesWell.matches` over what each saved recipe takes. A pack that does both comes first, counted as the list counts packs; then fresh things in common. Nothing everyday, nothing always at home, never meat alone. **Add to list** is the card's own; the panel stays with the first recipe until ✕, Undo, or leaving the tab. The recipes named stay put while it is open: one added from it says "On your list" where its button was. No match, no panel |
| **Remove from list** | A recipe on the list: its Recipes card's ⋮, its card on the list (⋮), its ingredients sheet | `ListRepository.removeFromList` for each time it is on the list (the use goes only when nothing of it is bought; otherwise unbought shares are withdrawn); one Undo |
| A **collection's chip** (tap it again for every recipe) | Recipes, under Search, once there is a collection | nothing stored: narrows Saved, and with it search, "4★ & up" and Pick for me. The title row says "3 in Batch cooking" |
| **New collection** | The end of the collections' row (before the first, beside the sort, from 10 recipes); any recipe's page, which starts it with that recipe | `ListRepository.saveCollection`: its name (Batch cooking and the seasons offered), **Add every recipe with** (ingredients that fill it, recipes saved later too) and a tick per recipe. A tick changed by hand stands over the ingredients |
| **Edit** (pencil in the title row) › **Delete collection** | Recipes, while one is shown | `saveCollection`; `deleteCollection` (its recipes stay saved; Undo `restoreCollection`) |
| A chip under **Collections** | A recipe's page, under its rating | `setInCollection`: in or out |
| **− Cooking for N +** | The cooking view of a recipe that says what it serves | nothing stored: the amounts shown, in the recipe's own words (`LineScaler`). Opens at the size last put on the list, for two weeks after. "As written, for 4" on what isn't changed, the steps included. Never the word "Serves", which changes the list |
| **Put in the freezer** | A saved recipe's page, and the end of its cooking view | `putInFreezer`: portions and the day; the same thing on the same day is one line. Undo takes back what it added. The shopping list is untouched |
| **Mark ready to cook** | A recipe's ⋮ on Recipes, and its page | `markReady`: at the top of Recipes, under **Ready to cook**, the longest first. **Finish shopping** does it for every saved recipe it bought for that has nothing left to buy, and says how many; so does taking off what that shop left, or, between shops, the last thing a recipe still waited for (swiped off, deleted, "Clear all"). Their Undo takes the marks back too. **Delete recipe** clears the mark |
| **Mark as cooked** | A recipe that is ready to cook: its card (Add to list is in ⋮ meanwhile), its page, and the end of the cooking view, which says "✓ Cooked" with Undo | `markCooked`: back among the other recipes. Nothing else changes: not the list, not the freezer, not "Most used" |
| **− N portions +** | The freezer (the snowflake on Recipes) | `setPortions` on each press; the last one out removes the line, with Undo |
| **Can't find it** / **Found it** | The item's sheet | `markUnavailable` / `markAvailable` |
| Swipe a row away (either way; "Remove" shows under it as it moves), or TalkBack's **Remove** | The list, a row still to buy | `removeUnbought`: only its unbought share comes off; "Removed Carrot", or for a partly bought row "Onion: the rest taken off, what's bought stays"; Undo puts the share back. The way to say "I have this already" after Add to list (Step AD) |
| **Change store** | List ⋮, only with two or more stores | `ShopStart.change` → active store |
| A store tab's ✎ › **Rename store** › **Save** | Settings › Aisles (Walking order), on each of the two store tabs | `renameStore(store, name)` for that tab's store (Step AD; the "Store name" field and "Save store name" above the aisles went) |
| **Store order / Group by recipe**, **Arrange items** | List ⋮ | `Settings.listView`; `arrangeWith` |
| **Walking order** (Settings' first row): drag an aisle by its handle (≡, at the row's end); its ⌄, beside the name, opens its groups, each dragged the same way within its aisle (**Everything else** for things in no group). Held near the screen's edge, the page scrolls. TalkBack: **Move up / down / to top / to bottom** on each row; a keyboard: Ctrl or Alt + ↑ ↓ on a handle | Settings › Aisles | aisles: `moveAisleTo`; groups: `arrangeWith(store)` (the same stored group order as Arrange items), for the store being edited, written once on release; bumps listRev, so the list, the shared text, the widget and the watch follow |
| **Finish shopping** | List, once something is ticked | `ListRepository.finish` (Undo) |
| **Add recipes** | The empty list, once you have shopped before (the first run keeps Try a sample list and Paste a link) | the Recipes tab (Step AD) |
| **Add item** (typed, a suggestion, a chip, a paste) | The list, pinned under its top row | `ListRepository.addByHand` (`manualAdd` that says the item, its contribution and aisle). One message per add: **"Added to Dairy & Eggs"**, or **"Added 3 items"** for a paste, with Undo (`takeBackHandAdds`: only what is unbought). The row is lit for a moment where it is; the list is not scrolled. Already on the list: **"Milk is already on your list"** with **Add 1 more** (or the typed amount), then **"Milk: now 2 on your list"** with Undo. A link (typed or pasted, alone or among other lines) is never an item: it is imported, and its review opens, as **Paste a link** does (Step AD) |
| **Change amount** (item sheet) | Item sheet | one small form: the name, the amount (with its unit chips) and **Aisle: …** (a menu), then **Save changes**. An item in two kinds of unit opens on the one it is bought by (a count, else a weight, else a volume) and says "Also 200 g on the list, kept as it is"; saving leaves that part as it was. Another aisle leaves its category alone. **More details › Category and usual pack** is the second small form |
| Move an item to another aisle (its sheet) | Item sheet | Added only by hand: remembered without asking (`editItem` with always), **"Moved to Household. HyperShop will remember."**, Undo `undoRememberedMove` (the move and the override, as it was). From a recipe: "Always put X in Y" as before |
| A staple's chip › **Add to list once** / **Remove** | Settings › List › Always at home | one chip per staple, its name only; a tap opens the two: `ranOut` (on the list this once, still a staple) and `removeStaple` |
| **Usual items** (chips under the focused, empty **Add item** field: the regulars not on the list, eight at most) | Add item field | a chip: `BuyAgain.add` (its usual amount, never doubled), Undo `BuyAgain.undo` (only unbought); long press or TalkBack action **Don't suggest**: `BuyAgain.hide` (Undo: the pin or the plain rules back). Typing hands over to the typed suggestions; no history, no chips |

## On the list

- What is bought goes to one **"Bought"** section below everything still to buy (shut until tapped); an aisle with nothing
  left to buy goes from the list. A row just ticked stays in place for 2.5 s, so a second tap undoes it. While arranging,
  everything is in its aisle. The screen stays awake while anything is ticked.
- Once the list has items, its top is one row: **"N to buy · M bought"** ("N to buy" before anything is ticked, "All
  bought" at the end), the progress bar under it, the gear and ⋮; "1 set aside" and "Watch not connected" in small text when
  there are any (Step AD: "Watch synced" and "Watch updating…" are only in Settings › Watch). The **Add item** field is pinned under that row.
- Every screen's top is one plain bar (Step AC): back arrow where there is one, the title, an optional one-line
  subtitle, actions on the right. No mosaic, gradient or hero card anywhere. The review's top: **Review later** (the
  recipe waits on the "ready to review" card), the recipe's
  title with its pencil, then "4 to add · 1 at home" with the servings beside it (Step AD); when Claude failed or was skipped, one line with the
  reason, **Retry** and ✕. "N recipes ready to review" is a plain card. Every recipe card shows a small square beside its
  title: its photo cropped, or its art (Step AD; no photo band on cards).
- In store order a row is its amount and name (Step AD); a second line only when it adds something: the usual pack
  when it differs from the amount ("700 ml milk" over "4 pint bottle"; "500 g beef mince" has none), "2 already
  bought", "150 ml needed", "200 g at home". The recipe it is for shows in Group by recipe and on its sheet; TalkBack
  reads it in store order too ("700 ml milk, for Weeknight chilli").
- An amount in several kinds is added up where the pack's size allows: "1 + 350g + 500ml passata" is **"3 cartons passata"**
  over "1 carton + 880g needed". A count that may not be its packs ("6 lasagne sheets", a jar of what is sold in cartons)
  stays as written.
- What is ready to cook is one group at the top of Recipes, open until it is shut, and the rest is under "Other recipes". Searching,
  there is one list, best match first, and the card says "Ready to cook · uses …". Pick for me offers none of them.
- On Recipes, a card keeps its place when it is put on the list; the order settles when the tab is next opened or another
  sort is picked.
- An aisle's heading is one slim row (Step AC): its small icon, its name, "N to buy" and the collapse arrow, in the
  card's own colour. The review uses the same row (Step AD), counting **N to add** ("All at home", "Nothing to add"). Group labels (Vegetables, Salad…) show only in an aisle with six or more items, and always while
  arranging; the group order from Walking order applies either way.
- No instructions on screens: a control that needed a paragraph was relabelled or removed.

## Review warnings (Step AC)

A flagged line is marked by the warning icon alone; the row says in plain words what was assumed, in the normal
grey, never red, and offers the way to change it. The recipe's own text is quoted only where it helps choose.

| Raised by | Reason (stored) | What the row says | Way to change it |
|---|---|---|---|
| Rule parser, Claude post-processing | a range that goes down | "3 cloves · recipe says 3–2" | a chip for each reading ("3 cloves", "2 cloves"), the one in use selected; the other sets the line's amount |
| Uncertainty, Claude post-processing, rule parser | an amount it couldn't read / an amount that made no sense / a zero amount | "No amount found" | **Set amount** opens the row's sheet, its amount field first |
| Rule parser | "A or B": one of two | (no warning: the two options as buttons, Step AA) | the other option |
| Rule parser | "X and Y": may be two items | "Read as one item; it may be two. Fix the recipe's text to split it" (quoted) | Fix the recipe's text |
| Rule parser, Claude post-processing | an unknown unit | "A measure the app doesn't know: the amount may be off" | Amount in the recipe |
| Rule parser | a number after a name the catalogue does not know | "A number after the name was read as the amount" (quoted) | Amount in the recipe / Fix the recipe's text |
| Rule parser | made from another recipe | "Made from another recipe: buy what that recipe needs" | Remove from recipe, or Fix the recipe's text |
| Rule parser | a count times a count | "Two amounts multiplied (like 2 × 400 g) into one total" (quoted) | Amount in the recipe |
| Rule parser | Extra amount uses a different measure | "A second amount in another measure was left out" (quoted) | Amount in the recipe |
| Rule parser | several items on one line | "Several items on one line, read as one" (quoted) | Fix the recipe's text |
| Rule parser | an amount left in the name | "A number stayed in the name" (quoted) | Fix the recipe's text |
| Rule parser | "zest of" / "juice of": the fruit is listed | "The whole fruit is listed for its zest" | Amount in the recipe |
| Rule parser | "plus" an amount of something else | "\"Plus\" another amount, added in" (quoted) | Amount in the recipe |
| Rule parser, Uncertainty | no ingredient name | "No ingredient name found" | Fix the recipe's text |
| Uncertainty | a name that reads like a sentence | "The name reads like a sentence" | Fix the recipe's text |
| Meaning | an ingredient part beside the whole amount | "Counted as one more to buy for the part asked for (like a yolk)" | Amount in the recipe |
| Meaning | a heaped measure | "A heaped measure: the level amount is shown" | Amount in the recipe |
| Claude alignment | the amount was read two ways | "The amount was read two ways; the one shown is a guess" | Amount in the recipe |
| Your edits (LineIdentity) | Claude's reading didn't line up with your edits | "Your correction is kept; Claude read the line differently" | the row's sheet |

