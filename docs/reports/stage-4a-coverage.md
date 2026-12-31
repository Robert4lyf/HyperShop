# Nutrition coverage on real recipes (Stage 4A)

Written by `NutritionCoverageTest`. 15 recipes, 186 lines, read by the rule parser, no corrections; reference `cofid2021-fd88fb60286a`.

- Counted: 36 lines
- Left out on purpose (not gaps): 63 lines
- Asked about ("Review N ingredients"): 87 lines
- Recipes whose energy is complete with nothing asked: 0 of 15

| Left out | Lines |
|---|---|
| OPTIONAL | 5 |
| TO_SERVE | 5 |
| SEASONING | 42 |
| NOTHING_IN_IT | 10 |
| A_PINCH | 1 |

| Asked | Lines |
|---|---|
| UNKNOWN_FOOD | 20 |
| WHICH_FOOD | 5 |
| NO_AMOUNT | 7 |
| NEEDS_WEIGHT | 40 |
| NEEDS_EDIBLE_WEIGHT | 1 |
| ALTERNATIVE | 10 |
| CHECK | 4 |

| Recipe | Source | Lines | Counted | Left out | Asked |
|---|---|---|---|---|---|
| bk-01 | bbcgf-chicken-fajitas | 14 | 1 | 6 | 7 |
| bk-02 | bbcgf-carrot-lentil-soup | 8 | 3 | 3 | 2 |
| bk-03 | bbcgf-thai-green-chicken-curry | 12 | 3 | 3 | 6 |
| bk-04 | bbcgf-victoria-sandwich | 11 | 5 | 3 | 3 |
| bk-05 | happyfoodie-burmese-dal | 9 | 1 | 6 | 2 |
| bk-06 | mob-one-pot-tomato-orzo | 10 | 3 | 4 | 3 |
| bk-07 | nigella-meatballs | 19 | 4 | 8 | 7 |
| bk-08 | jamie-sticky-orange-chicken | 13 | 5 | 2 | 6 |
| bk-09 | recipetin-chicken-fried-rice | 16 | 2 | 3 | 11 |
| bk-10 | recipetin-easy-apple-cake | 11 | 1 | 4 | 6 |
| bk-11 | onceuponachef-penne-alla-vodka | 13 | 1 | 5 | 7 |
| bk-12 | bonappetit-chickpea-saag | 13 | 2 | 5 | 6 |
| bk-13 | epicurious-caramelized-onion-pasta | 9 | 2 | 3 | 4 |
| bk-14 | pinchofyum-best-easy-fish-tacos | 18 | 1 | 6 | 11 |
| bk-15 | pinchofyum-chickpea-curry | 10 | 2 | 2 | 6 |

## Every line asked about

| Recipe | Line | Why |
|---|---|---|
| bk-01 | 2 chicken breasts finely sliced | NEEDS_WEIGHT |
| bk-01 | 1 red onion finely sliced | NEEDS_WEIGHT |
| bk-01 | 1 red pepper sliced | NEEDS_WEIGHT |
| bk-01 | 1 lime juiced | NEEDS_WEIGHT |
| bk-01 | 8 tortillas | NEEDS_WEIGHT |
| bk-01 | mixed salad | UNKNOWN_FOOD |
| bk-01 | 230g fresh salsa | UNKNOWN_FOOD |
| bk-02 | 1l hot vegetable stock (from a cube is fine) | UNKNOWN_FOOD |
| bk-02 | 125ml milk (to make it dairy-free, see 'try' below) | WHICH_FOOD |
| bk-03 | 1 tbsp vegetable or sunflower oil | ALTERNATIVE |
| bk-03 | 1 rounded tbsp or 4 tsp Thai green curry paste (you can't fit the tablespoon into some of the jars) | ALTERNATIVE |
| bk-03 | 400ml can coconut milk | NEEDS_WEIGHT |
| bk-03 | 2 tsp Thai fish sauce | UNKNOWN_FOOD |
| bk-03 | 1 tsp caster sugar | NEEDS_WEIGHT |
| bk-03 | 2 lime leaves finely shredded, or 3 wide strips lime zest, plus extra to garnish | UNKNOWN_FOOD |
| bk-04 | 4 eggs beaten | NEEDS_WEIGHT |
| bk-04 | 2 tbsp milk | WHICH_FOOD |
| bk-04 | half a 340g jar good-quality strawberry jam | UNKNOWN_FOOD |
| bk-05 | 250g chana dal (yellow split peas), soaked overnight or for at least 4 hours | UNKNOWN_FOOD |
| bk-05 | 4 medium onions, finely sliced | NEEDS_WEIGHT |
| bk-06 | 4 Tomato | NEEDS_WEIGHT |
| bk-06 | 800ml Vegetable Stock | UNKNOWN_FOOD |
| bk-06 | Olive Oil | NO_AMOUNT |
| bk-07 | 1 large egg | NEEDS_WEIGHT |
| bk-07 | 2 tablespoons freshly grated Parmesan | NEEDS_WEIGHT |
| bk-07 | 3 tablespoons semolina or breadcrumbs | ALTERNATIVE |
| bk-07 | 1 onion | NEEDS_WEIGHT |
| bk-07 | 1 tablespoon unsalted butter | NEEDS_WEIGHT |
| bk-07 | 700 grams tomato passata or chopped tomatoes whizzed to a puree | ALTERNATIVE |
| bk-07 | pepper | WHICH_FOOD |
| bk-08 | 2 oranges | NEEDS_WEIGHT |
| bk-08 | red wine vinegar | NO_AMOUNT |
| bk-08 | extra virgin olive oil | NO_AMOUNT |
| bk-08 | olive oil | NO_AMOUNT |
| bk-08 | 1 heaped tablespoon orange marmalade | CHECK |
| bk-08 | 50ml brandy | UNKNOWN_FOOD |
| bk-09 | 2  eggs (, lightly whisked) | NEEDS_WEIGHT |
| bk-09 | 1/2  onion (, finely chopped) | NEEDS_WEIGHT |
| bk-09 | 120g (4oz)  bacon (, excess fat trimmed, chopped (Note 1)) | WHICH_FOOD |
| bk-09 | 1  small carrot* (, peeled and diced 0.75cm / 1/3") | NEEDS_WEIGHT |
| bk-09 | 1/2 cup frozen corn* ((or can or fresh)) | UNKNOWN_FOOD |
| bk-09 | 1/2 cup frozen peas* | NEEDS_WEIGHT |
| bk-09 | 2 cups (packed) cooked white rice (, day old (Note 2)) | NEEDS_WEIGHT |
| bk-09 | 3/4 cup green onions (, finely sliced) | NEEDS_WEIGHT |
| bk-09 | 2.5 tbsp Chinese cooking wine or Mirin ((Note 3)) | ALTERNATIVE |
| bk-09 | 1 tbsp oyster sauce ((Note 4)) | UNKNOWN_FOOD |
| bk-09 | 3 tbsp light soy sauce ((Note 5)) | NEEDS_WEIGHT |
| bk-10 | 2 cups flour (, plain / all purpose (Note 1)) | NEEDS_WEIGHT |
| bk-10 | 1 1/4 cups white sugar ((Note 2)) | NEEDS_WEIGHT |
| bk-10 | 2  large eggs (, at room temperature (~50-55g/2oz each in shell)) | NEEDS_EDIBLE_WEIGHT |
| bk-10 | 2 cups apple | NEEDS_WEIGHT |
| bk-10 | 1/2 cup flaked raw almonds | UNKNOWN_FOOD |
| bk-10 | Icing sugar . confectioners sugar, for dusting | UNKNOWN_FOOD |
| bk-11 | 3 tablespoons unsalted butter | NEEDS_WEIGHT |
| bk-11 | ¾ cup finely chopped yellow onion, (from 1 small yellow onion) | NEEDS_WEIGHT |
| bk-11 | 1 (28-oz) can whole peeled plum tomatoes, chopped, with their juices (see note) | WHICH_FOOD |
| bk-11 | 2 tablespoons tomato paste | NEEDS_WEIGHT |
| bk-11 | ½ teaspoon sugar | NEEDS_WEIGHT |
| bk-11 | ⅓ cup vodka | UNKNOWN_FOOD |
| bk-11 | ⅔ cup heavy cream | UNKNOWN_FOOD |
| bk-12 | 2 Tbsp. unsalted butter | NEEDS_WEIGHT |
| bk-12 | 1 large white onion, thinly sliced | NEEDS_WEIGHT |
| bk-12 | 1 1" piece ginger, peeled, coarsely chopped | CHECK |
| bk-12 | 2 tsp. Diamond Crystal or 1¼ tsp. Morton kosher salt, plus more | ALTERNATIVE |
| bk-12 | ¼ cup plain whole-milk Greek yogurt, plus more for serving | UNKNOWN_FOOD |
| bk-12 | ½–1 serrano chile | UNKNOWN_FOOD |
| bk-13 | 2 Tbsp. unsalted butter | NEEDS_WEIGHT |
| bk-13 | 2 lb. sweet or yellow onions (about 4 large), thinly sliced | ALTERNATIVE |
| bk-13 | 8 oz. linguine or other long strand pasta | ALTERNATIVE |
| bk-13 | ½ lemon | NEEDS_WEIGHT |
| bk-14 | 3 tablespoons salted butter, melted | NEEDS_WEIGHT |
| bk-14 | juice of 1 lime | CHECK |
| bk-14 | 10-15 oz. cod or other white fish, thawed | ALTERNATIVE |
| bk-14 | 1/2 cup chopped green onions | NEEDS_WEIGHT |
| bk-14 | juice of 2 limes | CHECK |
| bk-14 | 1/2 cup sour cream or Greek yogurt | ALTERNATIVE |
| bk-14 | 2-3 cups shredded cabbage | NEEDS_WEIGHT |
| bk-14 | Flour tortillas | NO_AMOUNT |
| bk-14 | Avocado | NO_AMOUNT |
| bk-14 | Red Onion | NO_AMOUNT |
| bk-14 | Mango Salsa | UNKNOWN_FOOD |
| bk-15 | 1 tablespoon avocado oil | UNKNOWN_FOOD |
| bk-15 | 1 tablespoon brown sugar (more to taste) | NEEDS_WEIGHT |
| bk-15 | 1 1/2 tablespoons red curry paste (currently loving Maesri or Thai Kitchen brand) | UNKNOWN_FOOD |
| bk-15 | 1 1/2 tablespoons soy sauce | NEEDS_WEIGHT |
| bk-15 | 2-3 cups fresh spinach, chopped | NEEDS_WEIGHT |
| bk-15 | 1 1/2 cups jasmine rice, uncooked | NEEDS_WEIGHT |
