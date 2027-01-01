// Made-up demo data. No real person's meals, lists or recipes.
// Figures are per portion: [kcal, protein, carbohydrate, fat, fibre]; null is "not known", never 0.
const AISLES = {
  PRODUCE: ['Produce', 128, .6, 'spa'], MEAT_FISH: ['Meat & Fish', 356, .65, 'set_meal'],
  DAIRY_EGGS: ['Dairy & Eggs', 46, .8, 'egg'], TINS_JARS: ['Tins & Jars', 18, .65, 'inventory_2'],
  PASTA_RICE_GRAINS: ['Pasta, Rice & Grains', 40, .6, 'rice_bowl'], SPICES: ['Spices & Condiments', 10, .75, 'whatshot'],
  BAKERY: ['Bakery', 34, .75, 'bakery_dining'], OTHER: ['Other', 120, .06, 'category'],
};
// Words "Add item" knows, so a typed item lands in its aisle as it does in the app.
const KNOWN = { milk: 'DAIRY_EGGS', eggs: 'DAIRY_EGGS', butter: 'DAIRY_EGGS', bread: 'BAKERY', bananas: 'PRODUCE', onions: 'PRODUCE', apples: 'PRODUCE', rice: 'PASTA_RICE_GRAINS' };
const USUAL = ['Milk', 'Bananas', 'Bread'];

const DAYS = ['Tue 12 Jan', 'Wed 13 Jan', 'Thu 14 Jan', 'Fri 15 Jan', 'Sat 16 Jan'];
const PAST = ['Mon 11 Jan', 'Sun 10 Jan'];

function demo() {
  return {
    day: 0, time: '18:40', uid: 100,
    recipes: [
      { id: 'chilli', title: 'Weeknight chilli', serves: 4, site: 'example.com', stars: 5, fig: [530, 34, 48, 20, 11], note: 'Better the next day. Half the chipotle for guests.',
        ing: [['500 g beef mince', 'MEAT_FISH', 500, 'g', 'beef mince'], ['2 onions, chopped', 'PRODUCE', 2, '', 'onions'], ['2 x 400 g tins chopped tomatoes', 'TINS_JARS', 2, 'tin', 'chopped tomatoes'], ['400 g tin kidney beans', 'TINS_JARS', 1, 'tin', 'kidney beans'], ['1 tbsp chipotle paste', 'SPICES', 1, 'tbsp', 'chipotle paste'], ['300 g basmati rice', 'PASTA_RICE_GRAINS', 300, 'g', 'basmati rice']],
        meth: ['Brown the mince in a large pan over a high heat.', 'Add the onions and cook until soft, about 10 minutes.', 'Stir in the chipotle paste, tomatoes and beans.', 'Simmer for 40 minutes. Serve with the rice.'] },
      { id: 'pie', title: 'Fish pie', serves: 4, site: 'example.com', stars: 4, fig: [460, 33, 44, 16, 5], ready: true,
        ing: [['600 g white fish', 'MEAT_FISH', 600, 'g', 'white fish'], ['1 kg potatoes', 'PRODUCE', 1, 'kg', 'potatoes'], ['400 ml milk', 'DAIRY_EGGS', 400, 'ml', 'milk'], ['40 g butter', 'DAIRY_EGGS', 40, 'g', 'butter'], ['200 g frozen peas', 'OTHER', 200, 'g', 'frozen peas']],
        meth: ['Boil the potatoes for 15 minutes, then mash with half the butter.', 'Poach the fish in the milk for 8 minutes. Keep the milk.', 'Make a sauce with the rest of the butter and the milk. Fold in the fish and peas.', 'Top with the mash. Bake at 200°C for 30 minutes.'] },
      { id: 'traybake', title: 'Chicken traybake', serves: 4, site: 'example.org', stars: 0, onList: 4, fig: null,
        ing: [['8 chicken thighs', 'MEAT_FISH', 8, '', 'chicken thighs'], ['750 g potatoes', 'PRODUCE', 750, 'g', 'potatoes'], ['400 g tin chickpeas or butter beans', 'TINS_JARS', 1, 'tin', 'chickpeas'], ['1 lemon', 'PRODUCE', 1, '', 'lemon'], ['2 tbsp olive oil', 'OTHER', 0], ['Salt and pepper, to serve', 'SPICES', 0]],
        meth: ['Heat the oven to 200°C.', 'Toss the potatoes, chickpeas and oil in a large tray.', 'Sit the chicken on top. Roast for 45 minutes.', 'Squeeze over the lemon.'],
        // What the nutrition page knows line by line: [state, food, grams, kcal and protein of a portion]
        nut: [
          { st: 'check', why: 'Needs a weight', food: 'Chicken, dark meat, raw', g: null, ask: 'weight', guess: 640, per: [194, 31, 0, 8, 0] },
          { st: 'ok', food: 'Potatoes, old, raw, flesh only', g: 750, per: [140, 4, 31, 0, 3] },
          { st: 'check', why: 'Which one?', food: null, g: 240, ask: 'which', opts: ['Chickpeas', 'Butter beans'], per: [70, 4, 9, 2, 4] },
          { st: 'ok', food: 'Lemons, whole, without pips', g: 100, per: [4, 0, 1, 0, 0] },
          { st: 'ok', food: 'Oil, olive', g: 27, per: [61, 0, 0, 7, 0], src: 'typical weight' },
          { st: 'out', why: 'To serve' },
        ] },
      { id: 'dal', title: 'Red lentil dal', serves: 4, site: null, stars: 4, fig: [320, 14, 38, 11, 7],
        ing: [['200 g red lentils', 'PASTA_RICE_GRAINS', 200, 'g', 'red lentils'], ['1 onion, finely chopped', 'PRODUCE', 1, '', 'onions'], ['2 garlic cloves', 'PRODUCE', 2, 'clove', 'garlic'], ['1 tsp turmeric', 'SPICES', 1, 'tsp', 'turmeric'], ['400 ml tin coconut milk', 'TINS_JARS', 1, 'tin', 'coconut milk']],
        meth: ['Soften the onion and garlic.', 'Add the turmeric, lentils, coconut milk and 400 ml water.', 'Simmer for 25 minutes.'] },
      { id: 'pesto', title: 'Pesto pasta', serves: 2, site: null, stars: 3, fig: [640, 19, 78, 27, 5],
        ing: [['200 g penne', 'PASTA_RICE_GRAINS', 200, 'g', 'penne'], ['90 g green pesto', 'TINS_JARS', 90, 'g', 'green pesto'], ['Handful of spinach', 'PRODUCE', 1, 'bag', 'spinach']],
        meth: ['Cook the pasta. Keep a little of the water.', 'Stir through the pesto and spinach.'] },
      { id: 'curry', title: 'Chickpea curry', serves: 4, site: 'example.com', stars: 4, fig: [390, 15, 52, 12, 13],
        ing: [['2 x 400 g tins chickpeas', 'TINS_JARS', 2, 'tin', 'chickpeas'], ['1 onion', 'PRODUCE', 1, '', 'onions'], ['400 g tin chopped tomatoes', 'TINS_JARS', 1, 'tin', 'chopped tomatoes'], ['2 tbsp curry paste', 'SPICES', 2, 'tbsp', 'curry paste']],
        meth: ['Fry the onion, then the paste.', 'Add the tomatoes and chickpeas. Simmer for 20 minutes.'] },
      { id: 'risotto', title: 'Mushroom risotto', serves: null, site: null, stars: 0, fig: null,
        ing: [['300 g risotto rice', 'PASTA_RICE_GRAINS', 300, 'g', 'risotto rice'], ['250 g chestnut mushrooms', 'PRODUCE', 250, 'g', 'chestnut mushrooms'], ['1 onion', 'PRODUCE', 1, '', 'onions']],
        meth: ['Fry the onion and mushrooms.', 'Add the rice, then stock a ladle at a time.'] },
      { id: 'soup', title: 'Chicken noodle soup', serves: 3, site: 'example.org', stars: 0, fig: [280, 24, 31, 6, 2],
        ing: [['2 chicken breasts', 'MEAT_FISH', 2, '', 'chicken breasts'], ['150 g egg noodles', 'PASTA_RICE_GRAINS', 150, 'g', 'egg noodles'], ['2 carrots', 'PRODUCE', 2, '', 'carrots']],
        meth: ['Poach the chicken in stock for 15 minutes, then shred it.', 'Add the noodles and carrots for the last 5 minutes.'] },
      { id: 'stew', title: 'Beef and barley stew', serves: 6, site: 'example.com', stars: 5, fig: [470, 36, 41, 16, 8],
        ing: [['900 g stewing beef', 'MEAT_FISH', 900, 'g', 'stewing beef'], ['4 carrots', 'PRODUCE', 4, '', 'carrots'], ['150 g pearl barley', 'PASTA_RICE_GRAINS', 150, 'g', 'pearl barley']],
        meth: ['Brown the beef in batches.', 'Add everything else and 1 litre of stock. Cook gently for 2 hours 30 minutes.'] },
      { id: 'pancakes', title: 'Banana pancakes', serves: 2, site: null, stars: 3, fig: [350, 13, 49, 11, 4],
        ing: [['2 bananas', 'PRODUCE', 2, '', 'bananas'], ['2 eggs', 'DAIRY_EGGS', 2, '', 'eggs'], ['100 g oats', 'PASTA_RICE_GRAINS', 100, 'g', 'oats']],
        meth: ['Blend everything until smooth.', 'Fry in small rounds, 2 minutes a side.'] },
    ],
    // made = left + eaten + frozen, always. day -1 is yesterday.
    batches: [{ id: 1, rid: 'chilli', made: 4, eaten: 1, frozen: 0, day: -1 }],
    freezer: [
      { id: 11, name: 'Chicken stock', rid: null, n: 2, on: '20 Nov', ago: '7 weeks ago', fig: null },
      { id: 12, name: 'Red lentil dal', rid: 'dal', n: 3, on: '4 Dec', ago: '5 weeks ago', fig: [320, 14, 38, 11, 7] },
    ],
    log: [
      { id: 21, day: -1, time: '08:05', name: 'Porridge', n: 1, fig: [290, 9, 45, 7, 5], from: 'typed' },
      { id: 22, day: -1, time: '19:10', name: 'Weeknight chilli', rid: 'chilli', n: 1, fig: [530, 34, 48, 20, 11], from: 'batch', batch: 1 },
      { id: 23, day: 0, time: '08:10', name: 'Porridge', n: 1, fig: [290, 9, 45, 7, 5], from: 'typed' },
      { id: 24, day: 0, time: '15:45', name: 'Flapjack', n: 1, fig: [250, null, null, null, null], from: 'typed' },
    ],
    // parts: what each recipe, or you by hand (null), asked for. An item's amount is their sum.
    items: [
      { id: 31, aisle: 'PRODUCE', name: 'potatoes', unit: 'g', parts: [['traybake', 750]], pack: '1 x 1 kg bag' },
      { id: 32, aisle: 'PRODUCE', name: 'lemon', unit: '', parts: [['traybake', 1]] },
      { id: 33, aisle: 'MEAT_FISH', name: 'chicken thighs', unit: '', parts: [['traybake', 8]], pack: '1 x 1 kg pack' },
      { id: 34, aisle: 'DAIRY_EGGS', name: 'eggs', unit: '', parts: [[null, 1]], pack: '1 x 6 pack' },
      { id: 35, aisle: 'TINS_JARS', name: 'chickpeas', unit: 'tin', parts: [['traybake', 1]] },
      { id: 36, aisle: 'BAKERY', name: 'bread', unit: '', parts: [[null, 1]], done: true },
      { id: 37, aisle: 'PRODUCE', name: 'bananas', unit: '', parts: [[null, 6]], done: true },
    ],
  };
}
