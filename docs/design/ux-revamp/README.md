# HyperShop: a clearer way round

A design to look at and try. Nothing in the app has changed.

![Three tabs: Shop, Meals, Recipes](images/sheets/overview-three-tabs.png)

## What I recommend

**Three tabs: Shop, Meals, Recipes.** Food you have cooked, frozen or are ready to cook gets a tab of its own, with a
**Log meal** button on it. Today those things sit behind two unnamed icons at the top of Recipes, and the app never
says how many portions are left.

- **Shop** works as it does now. Adding, ticking and finishing take the same taps.
- **Meals** is new. It shows portions left, the freezer, what is ready to cook and today's log.
- **Recipes** loses its row of icons. Each recipe says where it stands: on your list, ready to cook, 3 portions left.

## Try it

Download [`prototype/index.html`](prototype/index.html) and open it in any browser. It is one file and works offline.
On a phone it fills the screen; **Demo** has the shortcuts, text size and dark theme. The data is made up and nothing
is saved.

## Look at it

| Sheet | Shows |
| --- | --- |
| [Recipe to cooked](images/sheets/overview-flow-1.png), [cooked to eaten](images/sheets/overview-flow-2.png) | The whole loop with one dish |
| [Where is the food I cooked?](images/sheets/before-after-1-find-food.png) | Today and proposed |
| [A recipe](images/sheets/before-after-2-recipe.png), [logging](images/sheets/before-after-3-log.png), [small screen, large text](images/sheets/before-after-4-small.png) | Today and proposed |
| [All sheets](images/sheets), [single screens](images/screens), [today's app](images/today) | Full size |

## Decisions for you

1. **Three tabs?** You removed a Meals tab before, in Step Z. That one was a week planner. This one plans nothing: it
   shows food that exists. If you would rather keep two tabs, [the smaller option](AUDIT.md#the-smaller-option) fixes
   the worst of it.
2. **Should logging from the freezer take the portion out by itself?** The pictures show that tick already on. Today it
   starts off each time. I would turn it on, only when you start from the freezer.
3. **Should "Mark as cooked" ask how many portions it made?** It adds two taps, and it is what lets the app count down
   4, 3, 2, 1, none. I would.
4. **Settings in a menu?** It moves from a gear icon to a named row in each tab's menu: two taps, not one.

## What it depends on

The portion count needs the cooked-batch change being made separately. That branch was not on GitHub when I looked, so
the pictures of it are my proposal, not a description of it. The rest can go ahead without it.

More: [the audit](AUDIT.md), with what was measured and what was only read in the code, and [the plan](PLAN.md).
