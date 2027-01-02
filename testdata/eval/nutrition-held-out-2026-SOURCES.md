# nutrition-held-out-2026.json — sources

Eighteen UK recipes for things cooked in a batch (stews, chillies, curries, bakes, a ragù), to measure what the
nutrition estimate can say unaided about recipes it was not written against (`NutritionHeldOutTest`,
`docs/reports/stage-4e-held-out.md`).

No page was fetched for it. Every line is already in this repository, gathered in October 2026 for the ingredient
parser's own held-out sets (`final-2026.json`, `release-c-2026.json`, `t-2026.json`: the JSON-LD `recipeIngredient` of
each page, as those files' SOURCES notes say) and never used for nutrition: Stage 4A's audit used the fifteen of
`basket-2026.json` and no other.

**How it was chosen, so that it is held out.** On 1 January 2027, before any food, name or rule of Stage 4E was
written: every recipe in those three files whose group is `uk` and whose title is a dish cooked in a batch, chosen by
the title in its URL alone. Left out by the same rule: baking and puddings (chocolate cake, Eton mess, pancakes,
brownies, banana loaf) and every page that is not from the UK. Nobody read a line of them to choose, and none was
dropped afterwards. The file was written by grouping the lines by their `source` key, in the order they are in.

**Order of work.** The file was frozen and the estimate run on it with the table as it was (`cofid2021-819969d7bbfb`:
87 of 203 lines counted, 45 left out, 71 asked; `docs/reports/stage-4e-held-out-before.md`, the headline figures only
were looked at). The foods, names and rules of Stage 4E were then written from CoFID's own list of rows, from the
recipe that prompted the work and from the fifteen recipes of Stage 4A's audit, and committed with this file's new
figures pinned (`[4E-1]`, `07873ef`: 105 counted, 39 left out, 59 asked). Only after that commit were the lines read, to
report them. No food and no name was added for a line of this file, before or after. One rule was changed because of
it, afterwards, and is said here because it is the exception: "500g pearl onions or small shallots" was being counted
as shallots, a side the table does not know having been completed with the other side's words. That is a wrong
reading, not a missing one; it was put right in `[4E-2]` and the line is asked again, so the figures are 104 counted,
39 left out and 60 asked. Several cheaper gains the reading showed were not taken, so that the set stays held out
(`docs/reports/stage-4e.md`, "What is still asked").

**Since `[4E-3]` it is not held out.** A few common names seen to be asked about here were then added on purpose (celery
sticks, a tin of plum tomatoes, fresh egg lasagne sheets, lardons, chicken tikka masala paste, a cinnamon stick, mixed
peppers). `docs/reports/stage-4e-held-out.md` is the last run while it was, and is left as it is;
`stage-4e-held-out-after.md` is a count to catch a regression by. A new measure needs new recipes.

What it is not: large, or a sample of anyone's cooking. Three of the eighteen are chicken tikka masala, because that is
what the parser's sets happened to hold. Servings are not in the source files, so nothing here is per portion.

| id | from | key | site | URL | lines |
|---|---|---|---|---|---|
| nh-01 | final-2026.json | bbcgf-b1 | BBC Good Food | https://www.bbcgoodfood.com/recipes/beef-bourguignon | 14 |
| nh-02 | final-2026.json | bbcgf-b2 | BBC Good Food | https://www.bbcgoodfood.com/recipes/best-ever-macaroni-cheese-recipe | 9 |
| nh-03 | final-2026.json | bbcgf-b4 | BBC Good Food | https://www.bbcgoodfood.com/recipes/chilli-con-carne-recipe | 16 |
| nh-04 | final-2026.json | bbcgf-b5 | BBC Good Food | https://www.bbcgoodfood.com/recipes/shepherds-pie | 10 |
| nh-05 | release-c-2026.json | bbcgf-1 | BBC Good Food | https://www.bbcgoodfood.com/recipes/chicken-tikka-masala | 10 |
| nh-06 | release-c-2026.json | bbcgf-2 | BBC Good Food | https://www.bbcgoodfood.com/recipes/classic-lasagne | 11 |
| nh-07 | release-c-2026.json | bbcgf-5 | BBC Good Food | https://www.bbcgoodfood.com/recipes/slow-cooker-beef-stew | 9 |
| nh-08 | release-c-2026.json | bbcgf-6 | BBC Good Food | https://www.bbcgoodfood.com/recipes/ratatouille | 7 |
| nh-09 | release-c-2026.json | bbcfood-1 | BBC Food | https://www.bbc.co.uk/food/recipes/easy_spaghetti_bolognese_93639 | 7 |
| nh-10 | release-c-2026.json | bbcfood-5 | BBC Food | https://www.bbc.co.uk/food/recipes/chipotle_chicken_with_18023 | 12 |
| nh-11 | release-c-2026.json | jamie-1 | Jamie Oliver | https://www.jamieoliver.com/recipes/chicken/chicken-tikka-masala/ | 16 (one a section header) |
| nh-12 | release-c-2026.json | jamie-2 | Jamie Oliver | https://www.jamieoliver.com/recipes/vegetables/aubergine-parmigiana/ | 7 |
| nh-13 | release-c-2026.json | gbc-1 | Great British Chefs | https://www.greatbritishchefs.com/recipes/shepherds-pie-recipe | 8 |
| nh-14 | release-c-2026.json | sains-1 | Sainsbury's Magazine | https://www.sainsburysmagazine.co.uk/recipes/mains/chicken-tikka-masala | 18 |
| nh-15 | t-2026.json | bbcgf-t2 | BBC Good Food | https://www.bbcgoodfood.com/recipes/meatball-black-bean-chilli | 12 |
| nh-16 | t-2026.json | bbcgf-t3 | BBC Good Food | https://www.bbcgoodfood.com/recipes/speedy-lentil-coconut-curry | 13 |
| nh-17 | t-2026.json | jamie-t1 | Jamie Oliver | https://www.jamieoliver.com/recipes/beef/one-pan-moussaka/ | 16 |
| nh-18 | t-2026.json | olive-t1 | olive magazine | https://www.olivemagazine.com/recipes/family/tuna-pasta-bake/ | 9 |
