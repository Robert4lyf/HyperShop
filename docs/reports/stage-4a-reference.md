# The nutrition reference against the CoFID 2021 workbook

Written by `tools/nutrition/verify_reference.py`. Workbook SHA-256 `436e9445ef2adb2a75f3d7edd51302de3adad25385f9795fc94ba58bd030e97d`.

cofid2021-fd88fb60286a: 199 foods, 1592 figures, each the same as its cell in the workbook; 13 names with no CoFID row and no figures.

Figures are per 100 g of the edible part, as the workbook has them: `Tr` is a trace, `N` is present in an amount nobody measured, and (empty) is an empty cell. None is a zero.

| id | CoFID code | CoFID food name | kcal | protein_g | fat_g | carbohydrate_g | fibre_aoac_g | fibre_nsp_g | edible_proportion | specific_gravity |
|---|---|---|---|---|---|---|---|---|---|---|
| chicken_breast_raw | 18-290 | Chicken, light meat, raw | 106 | 24.0 | 1.1 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| chicken_breast_grilled | 18-323 | Chicken, breast, grilled without skin, meat only | 148 | 32.0 | 2.2 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| chicken_thigh_raw | 18-289 | Chicken, dark meat, raw | 109 | 20.9 | 2.8 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| chicken_raw | 18-488 | Chicken, meat, average, raw | 108 | 22.3 | 2.1 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| chicken_roasted | 18-331 | Chicken, meat, average, roasted | 177 | 27.3 | 7.5 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| chicken_whole_raw_with_bone | 18-298 | Chicken, whole, raw, meat and skin, weighed with bone | 131 | 12.4 | 9.0 | 0.0 | (empty) | 0.0 | 0.65 | (empty) |
| chicken_whole_raw | 18-297 | Chicken, whole, raw, meat and skin | 201 | 19.1 | 13.8 | 0.0 | (empty) | 0.0 | 1.00 | (empty) |
| turkey_breast_raw | 18-349 | Turkey, light meat, raw | 105 | 24.4 | 0.8 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| turkey_raw | 18-350 | Turkey, meat, average, raw | 105 | 22.6 | 1.6 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| beef_mince_raw | 18-469 | Beef, mince, raw | 225 | 19.7 | 16.2 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| beef_mince_extra_lean_raw | 18-508 | Beef, mince, raw, extra lean | 130 | 21.9 | 4.2 | 0.0 | (empty) | 0.0 | 1.00 | (empty) |
| lamb_mince_raw | 18-481 | Lamb, mince, raw | 196 | 19.1 | 13.3 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| pork_mince_raw | 18-606 | Pork, mince, raw | 164 | 19.2 | 9.7 | 0.0 | (empty) | 0.0 | 1.00 | (empty) |
| stewing_beef_raw | 18-077 | Beef, stewing steak, raw, lean and fat | 146 | 22.1 | 6.4 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| back_bacon_raw | 19-497 | Bacon rashers, back, raw | 215 | 16.5 | 16.5 | 0.0 | 0.0 | 0.0 | 0.97 | (empty) |
| streaky_bacon_raw | 19-016 | Bacon rashers, streaky, raw | 276 | 15.8 | 23.6 | 0.0 | (empty) | 0.0 | 0.91 | (empty) |
| pork_sausage_raw | 19-510 | Sausages, pork, raw | 309 | 11.9 | 25.0 | 9.6 | 2.8 | 1.6 | 1.00 | (empty) |
| chorizo | 19-516 | Chorizo | 395 | 24.0 | 32.2 | 2.4 | 1.0 | N | 1.00 | (empty) |
| salmon_raw | 16-356 | Salmon, farmed, flesh only, raw | 217 | 20.4 | 15.0 | 0.0 | 0.2 | Tr | 0.93 | (empty) |
| cod_raw | 16-372 | Cod, flesh only, raw | 75 | 17.5 | 0.6 | 0.0 | 0.0 | 0.0 | 0.90 | (empty) |
| haddock_raw | 16-375 | Haddock, flesh only, raw | 75 | 17.8 | 0.4 | 0.0 | 0.0 | 0.0 | 0.88 | (empty) |
| smoked_haddock_raw | 16-492 | Haddock, flesh only, smoked, raw | 83 | 19.7 | 0.5 | 0.0 | 0.0 | 0.0 | 0.89 | (empty) |
| prawns_raw | 16-387 | Prawns, king, raw | 77 | 17.6 | 0.7 | 0.0 | 0.0 | 0.0 | 0.54 | (empty) |
| prawns_cooked | 16-389 | Prawns, king, purchased cooked | 68 | 16.2 | 0.4 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| tuna_in_brine_drained | 16-416 | Tuna, canned in brine, drained | 109 | 24.9 | 1.0 | 0.0 | 0.0 | 0.0 | 0.62 | (empty) |
| tuna_in_oil_drained | 16-417 | Tuna, canned in sunflower oil, drained | 159 | 25.4 | 6.4 | 0.0 | 0.0 | 0.0 | 0.62 | (empty) |
| red_lentils_dried | 13-657 | Lentils, red, split, dried, raw | 311 | 25.6 | 1.8 | 51.2 | 17.4 | 4.9 | 1 | (empty) |
| red_lentils_boiled | 13-658 | Lentils, red, split, dried, boiled in unsalted water | 102 | 8.1 | 0.7 | 16.9 | 6.3 | 1.9 | 1 | (empty) |
| green_lentils_dried | 13-089 | Lentils, green and brown, whole, dried, raw | 297 | 24.3 | 1.9 | 48.8 | (empty) | 8.9 | 1.00 | (empty) |
| green_lentils_boiled | 13-661 | Lentils, green and brown, whole, dried, boiled in unsalted water | 92 | 7.8 | 0.7 | 14.5 | 7.4 | 3.8 | 1 | (empty) |
| chickpeas_dried | 13-074 | Beans, chick peas, Kabuli, whole, dried, raw | 320 | 21.3 | 5.4 | 49.6 | (empty) | 10.7 | 1.00 | (empty) |
| chickpeas_boiled | 13-662 | Beans, chick peas, Kabuli, whole, dried, boiled in unsalted water | 129 | 8.4 | 3 | 18.3 | 10.6 | 4.3 | 1 | (empty) |
| chickpeas_canned_drained | 13-670 | Beans, chick peas, canned, re-heated, drained | 129 | 8.4 | 3 | 18.3 | 7.1 | 4.3 | 0.62 | (empty) |
| kidney_beans_dried | 13-109 | Beans, red kidney, dried, raw | 266 | 22.1 | 1.4 | 44.1 | N | 15.7 | 1.00 | (empty) |
| kidney_beans_boiled | 13-659 | Beans, red kidney, dried, boiled in unsalted water | 100 | 8.6 | 1 | 15.1 | 11.1 | 6.7 | 1 | (empty) |
| kidney_beans_canned_drained | 13-660 | Beans, red kidney, canned in water, re-heated, drained | 100 | 8.6 | 1 | 15.1 | 6.8 | 6.7 | 0.66 | (empty) |
| butter_beans_dried | 13-070 | Beans, butter, dried, raw | 290 | 19.1 | 1.7 | 52.9 | (empty) | 16.0 | 1.00 | (empty) |
| butter_beans_boiled | 13-663 | Beans, butter, dried, boiled in unsalted water | 105 | 8.1 | 1.1 | 16.8 | 11.2 | 5.2 | 1 | (empty) |
| butter_beans_canned_drained | 13-559 | Beans, butter, canned, re-heated, drained | 77 | 5.9 | 0.5 | 13.0 | N | 4.6 | 0.57 | (empty) |
| cannellini_beans_canned_drained | 13-666 | Beans, cannellini, canned, re-heated, drained | 104 | 7.6 | 1.6 | 15.9 | 6.8 | 6.1 | 0.66 | (empty) |
| haricot_beans_dried | 13-086 | Beans, haricot, whole, dried, raw | 286 | 21.4 | 1.6 | 49.7 | (empty) | 17.0 | 1.00 | (empty) |
| haricot_beans_boiled | 13-087 | Beans, haricot, whole, dried, boiled in unsalted water | 95 | 6.6 | 0.5 | 17.2 | (empty) | 6.1 | 1.00 | (empty) |
| haricot_beans_canned_drained | 13-665 | Beans, haricot, canned, re-heated, drained | 96 | 7.1 | 1 | 15.6 | 6.8 | 6.1 | 0.74 | (empty) |
| peas_frozen | 13-527 | Peas, frozen, raw | 68 | 5.3 | 0.7 | 10.7 | 5.3 | 3.9 | 1.00 | (empty) |
| tofu | 13-570 | Tofu, soya bean, steamed | 73 | 8.1 | 4.2 | 0.7 | N | N | 1.00 | (empty) |
| white_rice_raw | 11-861 | Rice, white, long grain, raw | 355 | 6.7 | 1.0 | 85.1 | 1.1 | 0.9 | 1.00 | (empty) |
| white_rice_boiled | 11-862 | Rice, white, long grain, boiled in unsalted water | 131 | 2.8 | 0.4 | 31.1 | 0.5 | Tr | 1.00 | (empty) |
| basmati_rice_raw | 11-857 | Rice, white, basmati, raw | 351 | 8.1 | 0.5 | 83.7 | 1.1 | 0.9 | 1.00 | (empty) |
| basmati_rice_boiled | 11-858 | Rice, white, basmati, boiled in unsalted water | 117 | 2.8 | 0.7 | 26.5 | 0.6 | 0.6 | 1.00 | (empty) |
| brown_rice_raw | 11-868 | Rice, brown, wholegrain, raw | 333 | 7.7 | 1.5 | 77.0 | 3.0 | 1.8 | 1.00 | (empty) |
| brown_rice_boiled | 11-869 | Rice, brown, wholegrain, boiled in unsalted water | 132 | 3.6 | 0.9 | 29.2 | 1.5 | 0.9 | 1.00 | (empty) |
| risotto_rice_raw | 11-878 | Rice, white, Italian Arborio risotto, raw | 354 | 6.4 | 1.0 | 85.2 | 1.4 | 0.9 | 1.00 | (empty) |
| pasta_dried | 11-716 | Pasta, white, dried, raw | 343 | 11.3 | 1.6 | 75.6 | N | 3.7 | 1.00 | (empty) |
| pasta_boiled | 11-1129 | Pasta, white, dried, boiled in unsalted water | 169 | 5.5 | 0.8 | 37.2 | 2.5 | 1.8 | 1.00 | (empty) |
| wholewheat_pasta_dried | 11-718 | Pasta, wholewheat, spaghetti, dried, raw | 329 | 12.6 | 2.5 | 68.3 | 11.7 | 8.1 | 1.00 | (empty) |
| wholewheat_pasta_boiled | 11-723 | Pasta, wholewheat, spaghetti, dried, boiled in unsalted water | 134 | 5.2 | 1.1 | 27.5 | 4.2 | 4.4 | 1.00 | (empty) |
| egg_noodles_dried | 11-719 | Noodles, egg, dried, raw | 338 | 12.0 | 2.0 | 72.6 | N | 3.9 | 1.00 | (empty) |
| oats | 11-788 | Porridge oats, unfortified | 381 | 10.9 | 8.1 | 70.7 | 7.8 | 7.2 | 1.00 | (empty) |
| couscous_raw | 11-901 | Couscous, plain, raw | 364 | 12.0 | 2.1 | 79.2 | 3.7 | 3.6 | 1.00 | (empty) |
| couscous_cooked | 11-902 | Couscous, plain, cooked | 178 | 7.2 | 1.0 | 37.5 | 2.2 | 1.9 | 1.00 | (empty) |
| quinoa_raw | 14-843 | Quinoa, raw | 309 | 13.8 | 5.0 | 55.7 | 7.0 | N | 1.00 | (empty) |
| pearl_barley_raw | 11-002 | Barley, pearl, raw | 360 | 7.9 | 1.7 | 83.6 | (empty) | N | 1.00 | (empty) |
| plain_flour | 11-886 | Flour, wheat, white, plain, soft | 352 | 9.1 | 1.4 | 80.9 | 4.0 | 3.4 | 1.00 | (empty) |
| self_raising_flour | 11-888 | Flour, wheat, white, self raising | 348 | 8.9 | 1.5 | 79.6 | 4.0 | 3.1 | 1.00 | (empty) |
| strong_white_flour | 11-887 | Flour, wheat, bread/strong, white | 353 | 11.3 | 1.2 | 79.2 | 3.3 | 3.1 | 1.00 | (empty) |
| wholemeal_flour | 11-889 | Flour, wheat, wholemeal | 327 | 11.6 | 2.0 | 69.9 | 10.1 | 8.8 | 1.00 | (empty) |
| egg_raw | 12-937 | Eggs, chicken, whole, raw | 131 | 12.6 | 9.0 | Tr | 0.0 | 0.0 | 1.00 | (empty) |
| egg_white_raw | 12-938 | Eggs, chicken, white, raw | 43 | 10.8 | Tr | Tr | 0.0 | 0.0 | 1.00 | (empty) |
| egg_yolk_raw | 12-939 | Eggs, chicken, yolk, raw | 347 | 16.4 | 31.3 | Tr | 0.0 | 0.0 | 1.00 | (empty) |
| whole_milk | 12-596 | Milk, whole, pasteurised, average | 63 | 3.4 | 3.6 | 4.6 | 0.0 | 0.0 | 1.00 | (empty) |
| semi_skimmed_milk | 12-313 | Milk, semi-skimmed, pasteurised, average | 46 | 3.5 | 1.7 | 4.7 | 0.0 | 0.0 | 1.00 | 1.03 |
| skimmed_milk | 12-307 | Milk, skimmed, pasteurised, average | 34 | 3.5 | 0.3 | 4.8 | 0.0 | 0.0 | 1.00 | (empty) |
| butter | 17-661 | Butter, unsalted | 744 | 0.6 | 82.2 | 0.6 | 0.0 | 0.0 | 1.00 | (empty) |
| salted_butter | 17-685 | Butter, salted | 744 | 0.6 | 82.2 | 0.6 | 0.0 | 0.0 | 1.00 | (empty) |
| cheddar | 12-346 | Cheese, Cheddar, English | 416 | 25.4 | 34.9 | 0.1 | 0.0 | 0.0 | 1.00 | (empty) |
| feta | 12-525 | Cheese, Feta | 250 | 15.6 | 20.2 | 1.5 | 0.0 | 0.0 | 1.00 | (empty) |
| parmesan | 12-526 | Cheese, Parmesan, fresh | 415 | 36.2 | 29.7 | 0.9 | 0.0 | 0.0 | 1.00 | (empty) |
| mozzarella | 12-360 | Cheese, Mozzarella, fresh | 257 | 18.6 | 20.3 | Tr | 0.0 | 0.0 | 1.00 | (empty) |
| halloumi | 12-496 | Cheese, Halloumi | 313 | 23.9 | 23.5 | 1.7 | 0.0 | 0.0 | 1.00 | (empty) |
| paneer | 12-495 | Cheese, Paneer | 328 | 26.0 | 24.5 | 0.9 | 0.0 | 0.0 | 1.00 | (empty) |
| cottage_cheese | 12-539 | Cheese, cottage, plain | 103 | 9.4 | 6.0 | 3.1 | 0.0 | 0.0 | 1.00 | (empty) |
| ricotta | 12-176 | Cheese, Ricotta | 144 | 9.4 | 11.0 | 2.0 | (empty) | 0.0 | 1 | (empty) |
| mascarpone | 12-490 | Cheese, Mascarpone | 435 | 4.6 | 44.5 | 4.3 | 0.0 | 0.0 | 1.00 | (empty) |
| double_cream | 12-334 | Cream, fresh, double, including Jersey cream | 496 | 1.6 | 53.7 | 1.7 | 0.0 | 0.0 | 1.00 | 0.94 |
| single_cream | 12-332 | Cream, fresh, single | 193 | 3.3 | 19.1 | 2.2 | 0.0 | 0.0 | 1.00 | 1.00 |
| creme_fraiche | 12-335 | Creme fraiche, full fat | 378 | 2.2 | 40.0 | 2.4 | 0.0 | 0.0 | 1.00 | 0.97 |
| half_fat_creme_fraiche | 12-336 | Creme fraiche, half fat | 162 | 2.7 | 15.0 | 4.4 | 0.0 | 0.0 | 1.00 | 1.01 |
| greek_yogurt | 12-555 | Yogurt, Greek style, plain | 133 | 5.7 | 10.2 | 4.8 | 0.0 | 0.0 | 1.00 | 1.02 |
| whole_milk_yogurt | 12-184 | Yogurt, whole milk, plain | 79 | 5.7 | 3.0 | 7.8 | 0.0 | 0.0 | 1.00 | (empty) |
| low_fat_yogurt | 12-379 | Yogurt, low fat, plain | 57 | 4.8 | 1.0 | 7.8 | N | N | 1.00 | 1.02 |
| onion | 13-499 | Onions, raw | 35 | 1.0 | 0.1 | 8.0 | 2.2 | 1.1 | 0.90 | (empty) |
| carrot | 13-496 | Carrots, old, raw | 34 | 0.5 | 0.4 | 7.7 | 3.9 | 2.1 | 0.71 | (empty) |
| potato | 13-489 | Potatoes, old, raw, flesh only | 82 | 1.9 | 0.1 | 19.6 | 2.0 | 0.8 | 0.85 | (empty) |
| new_potato | 13-618 | Potatoes, new and salad, flesh only, raw | 68 | 1.7 | 0.1 | 16.1 | 1.8 | 1.0 | 1.00 | (empty) |
| sweet_potato | 13-463 | Sweet potato, raw, flesh only | 87 | 1.2 | 0.3 | 21.3 | N | 2.4 | 0.84 | (empty) |
| tomato | 13-517 | Tomatoes, standard, raw | 14 | 0.5 | 0.1 | 3.0 | 1.0 | 1.0 | 0.99 | (empty) |
| cherry_tomato | 13-519 | Tomatoes, cherry, raw | 22 | 1.1 | 0.5 | 3.6 | 1.3 | 1.2 | 0.99 | (empty) |
| canned_tomatoes | 13-530 | Tomatoes, canned, whole contents | 19 | 1.1 | 0.1 | 3.8 | 0.8 | 0.7 | 1.00 | (empty) |
| tomato_puree | 13-531 | Tomato puree | 67 | 4.4 | 0.2 | 12.9 | 4.7 | 3.0 | 1.00 | (empty) |
| red_pepper | 13-524 | Pepper, capsicum, red, raw | 21 | 0.8 | 0.2 | 4.3 | 2.2 | 1.0 | 0.84 | (empty) |
| yellow_pepper | 13-526 | Pepper, capsicum, yellow, raw | 23 | 0.8 | 0.2 | 4.6 | 2.2 | 1.0 | 0.84 | (empty) |
| green_pepper | 13-318 | Peppers, capsicum, green, raw | 15 | 0.8 | 0.3 | 2.6 | N | 1.6 | 0.84 | (empty) |
| courgette | 13-627 | Courgette, raw | 16 | 1.3 | 0.2 | 2.3 | 0.5 | 0.9 | 0.92 | (empty) |
| mushroom | 13-505 | Mushrooms, white, raw | 7 | 1.0 | 0.2 | 0.3 | 0.7 | 1.2 | 0.96 | (empty) |
| spinach | 13-572 | Spinach, mature, raw | 25 | 2.8 | 0.8 | 1.6 | N | 2.1 | 0.81 | (empty) |
| baby_spinach | 13-521 | Spinach, baby, raw | 16 | 2.6 | 0.6 | 0.2 | 1.0 | 1.2 | 1.00 | (empty) |
| broccoli | 13-502 | Broccoli, green, raw | 34 | 4.3 | 0.6 | 3.2 | 4.0 | 2.5 | 0.56 | (empty) |
| cauliflower | 13-512 | Cauliflower, raw | 30 | 2.5 | 0.4 | 4.4 | 1.8 | 1.8 | 0.53 | (empty) |
| aubergine | 13-161 | Aubergine, raw | 15 | 0.9 | 0.4 | 2.2 | N | 2.0 | 0.96 | (empty) |
| celery | 13-636 | Celery, raw | 9 | 0.5 | 0.1 | 1.4 | 1.5 | 1.1 | 0.24 | (empty) |
| leek | 13-624 | Leeks, raw | 23 | 1.5 | 0.2 | 4.1 | 2.8 | 2.2 | 0.66 | (empty) |
| cabbage | 13-582 | Cabbage, average, raw | 26 | 1.8 | 0.2 | 4.4 | 3.5 | 2.3 | 1.00 | (empty) |
| kale | 13-234 | Curly kale, raw | 33 | 3.4 | 1.6 | 1.4 | N | 3.1 | 0.85 | (empty) |
| sweetcorn_canned_drained | 13-529 | Sweetcorn kernels, canned in water, drained | 78 | 2.6 | 1.7 | 13.9 | 3.1 | 2.5 | 0.87 | (empty) |
| butternut_squash | 13-355 | Squash, butternut, raw | 36 | 1.1 | 0.1 | 8.3 | (empty) | 1.6 | 0.82 | (empty) |
| cucumber | 13-523 | Cucumber, raw, flesh and skin | 14 | 1.0 | 0.6 | 1.2 | 0.7 | 0.7 | 0.92 | (empty) |
| lettuce | 13-520 | Lettuce, average, raw | 11 | 1.2 | 0.1 | 1.4 | 1.5 | 1.3 | 0.82 | (empty) |
| spring_onion | 13-352 | Spring onions, bulbs and tops, raw | 23 | 2.0 | 0.5 | 3.0 | N | 1.5 | 0.69 | (empty) |
| parsnip | 13-312 | Parsnip, raw | 64 | 1.8 | 1.1 | 12.5 | 4.7 | 4.6 | 0.72 | (empty) |
| green_beans | 13-514 | Beans, green, raw | 24 | 2.1 | 0.4 | 3.1 | 3.4 | 2.5 | 0.91 | (empty) |
| lemon_juice | 14-277 | Lemon juice, fresh | 7 | 0.3 | Tr | 1.6 | N | 0.1 | 1.00 | (empty) |
| lime_juice | 14-279 | Lime juice, fresh | 9 | 0.4 | 0.1 | 1.6 | (empty) | 0.1 | 1.00 | (empty) |
| lemon | 14-128 | Lemons, whole, without pips | 19 | 1.0 | 0.3 | 3.2 | N | N | 0.99 | (empty) |
| banana | 14-318 | Bananas, flesh only | 81 | 1.2 | 0.1 | 20.3 | 1.4 | 0.8 | 1 | (empty) |
| banana_with_skin | 14-347 | Bananas, raw, flesh only, weighed with skin | 51 | 0.8 | Tr | 12.8 | 0.9 | 0.5 | 0.63 | (empty) |
| apple | 14-319 | Apples, eating, raw, flesh and skin | 51 | 0.6 | 0.5 | 11.6 | 1.2 | 1.3 | 1 | (empty) |
| apple_with_core | 14-346 | Apples, eating, raw, flesh and skin, weighed with core | 43 | 0.5 | 0.4 | 10.0 | 1.0 | 1.1 | 0.87 | (empty) |
| avocado | 14-386 | Avocado, Hass, flesh only | 171 | 1.8 | 17.4 | 1.8 | 3.1 | 3.4 | 1 | (empty) |
| avocado_with_skin_and_stone | 14-387 | Avocado, Hass, flesh only, weighed with skin and stone | 118 | 1.3 | 12 | 1.3 | 2.1 | 2.3 | 0.69 | (empty) |
| blueberries | 14-325 | Blueberries | 40 | 0.9 | 0.2 | 9.1 | 1.5 | 1.5 | 1.00 | (empty) |
| raspberries | 14-375 | Raspberries, raw | 25 | 0.8 | 0.3 | 5.1 | 3.7 | 2.5 | 1 | (empty) |
| strawberries | 14-324 | Strawberries, raw | 30 | 0.6 | 0.5 | 6.1 | 3.8 | 1.0 | 0.94 | (empty) |
| orange | 14-327 | Oranges, flesh only | 36 | 0.8 | 0.2 | 8.2 | 1.2 | 1.7 | 0.71 | (empty) |
| mango | 14-378 | Mangoes, ripe, flesh only, raw | 48 | 0.7 | 0.6 | 10.7 | 1.1 | 2.6 | 1 | (empty) |
| olive_oil | 17-038 | Oil, olive | 899 | Tr | 99.9 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| rapeseed_oil | 17-041 | Oil, rapeseed | 899 | Tr | 99.9 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| sunflower_oil | 17-045 | Oil, sunflower | 899 | Tr | 99.9 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| vegetable_oil | 17-686 | Oil, vegetable, average | 899 | Tr | 99.9 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| sesame_oil | 17-043 | Oil, sesame | 898 | 0.2 | 99.7 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| coconut_oil | 17-031 | Oil, coconut | 899 | Tr | 99.9 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| ghee | 17-640 | Ghee, butter | 878 | 0.1 | 97.6 | Tr | 0.0 | 0.0 | 1.00 | (empty) |
| white_sugar | 17-063 | Sugar, white | 394 | Tr | 0.0 | 105.0 | 0.0 | 0.0 | 1.00 | (empty) |
| brown_sugar | 17-060 | Sugar, brown | 380 | 0.1 | 0.0 | 101.3 | 0.0 | 0.0 | 1.00 | (empty) |
| demerara_sugar | 17-061 | Sugar, Demerara | 394 | 0.5 | 0.0 | 104.5 | 0.0 | 0.0 | 1.00 | (empty) |
| honey | 17-050 | Honey | 288 | 0.4 | 0.0 | 76.4 | 0.0 | 0.0 | 1.00 | (empty) |
| salt | 17-367 | Salt | 0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| water | 17-377 | Water, distilled | 0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| soy_sauce | 17-721 | Soy sauce, light and dark varieties | 79 | 3.0 | Tr | 17.9 | Tr | 0.0 | 1.00 | (empty) |
| peanut_butter | 14-892 | Peanut butter, smooth | 607 | 22.8 | 51.8 | 13.1 | 6.6 | 5.4 | 1.00 | (empty) |
| tahini | 14-847 | Tahini paste | 607 | 18.5 | 58.9 | 0.9 | N | 8.0 | 1.00 | (empty) |
| coconut_milk | 14-889 | Coconut milk, retail | 169 | 1.1 | 16.9 | 3.3 | 0.4 | N | 1.00 | (empty) |
| reduced_fat_coconut_milk | 14-890 | Coconut milk, reduced fat, retail | 79 | 0.7 | 7.7 | 2 | 0.1 | N | 1.00 | (empty) |
| almonds | 14-896 | Almonds, whole kernels | 554 | 21.2 | 49.9 | 5.3 | 12.5 | N | 1 | (empty) |
| cashews | 14-811 | Cashew nuts, kernel only, plain | 573 | 17.7 | 48.2 | 18.1 | (empty) | 3.2 | 1.00 | (empty) |
| peanuts | 14-877 | Peanuts, kernel only, plain, unsalted | 564 | 25.8 | 46.0 | 12.5 | N | 6.2 | 1.00 | (empty) |
| chicken_stock | 17-681 | Stock, chicken, ready made, retail | 12 | 2.3 | 0.2 | 0.2 | 0.3 | N | 1.00 | (empty) |
| chicken_stock_cube | 17-726 | Stock cubes, chicken | N | 15.4 | 15.4 | N | 0.6 | N | 1.00 | (empty) |
| vegetable_stock_cube | 17-727 | Stock cubes, vegetable | N | 13.5 | 17.3 | N | 1.8 | N | 1.00 | (empty) |
| beef_stock_cube | 17-515 | Stock cubes, beef | N | 16.8 | 9.2 | N | 0.0 | 0.0 | 1.00 | (empty) |
| mayonnaise | 17-654 | Mayonnaise, standard, retail | 686 | 1.1 | 74.8 | 2.4 | 0.0 | 0.0 | 1.00 | (empty) |
| tomato_ketchup | 17-709 | Tomato ketchup | 115 | 1.6 | 0.1 | 28.6 | 0.9 | 0.9 | 1.00 | (empty) |
| vinegar | 17-339 | Vinegar | 22 | 0.4 | 0.0 | 0.6 | 0.0 | 0.0 | 1.00 | (empty) |
| garlic | 13-244 | Garlic, raw | 98 | 7.9 | 0.6 | 16.3 | N | 4.1 | 0.79 | (empty) |
| ginger | 13-890 | Ginger, fresh | 44 | 1.8 | 0.8 | 8.1 | 2.0 | N | 0.93 | (empty) |
| red_chilli | 13-317 | Peppers, capsicum, chilli, red, raw | 26 | 1.8 | 0.3 | 4.2 | (empty) | N | 0.87 | (empty) |
| fresh_coriander | 13-888 | Coriander leaves, fresh | 18 | 2.1 | 0.5 | 1.2 | 2.8 | N | 0.78 | (empty) |
| fresh_parsley | 13-844 | Parsley, fresh | 34 | 3.0 | 1.3 | 2.7 | N | 5.0 | 0.80 | (empty) |
| fresh_basil | 13-804 | Basil, fresh | 40 | 3.1 | 0.8 | 5.1 | N | N | 1.00 | (empty) |
| fresh_mint | 13-836 | Mint, fresh | 43 | 3.8 | 0.7 | 5.3 | N | N | 1.00 | (empty) |
| fresh_thyme | 13-893 | Thyme, fresh | 95 | 3.0 | 2.5 | 15.1 | 12.3 | N | 1.00 | (empty) |
| fresh_rosemary | 13-892 | Rosemary, fresh | 99 | 1.4 | 4.4 | 13.5 | 12.4 | N | 1.00 | (empty) |
| black_pepper | 13-880 | Pepper, black | N | 10.4 | 3.3 | N | 25.3 | N | 1.00 | (empty) |
| cumin | 13-889 | Cumin seeds | N | 17.8 | 22.3 | N | 10.5 | N | 1.00 | (empty) |
| ground_coriander | 13-875 | Coriander seeds | N | 12.4 | 17.8 | N | 41.9 | N | 1.00 | (empty) |
| paprika | 13-879 | Paprika | N | 14.1 | 12.9 | N | 34.9 | N | 1.00 | (empty) |
| chilli_powder | 13-873 | Chilli powder | N | 13.5 | 14.3 | N | 34.8 | N | 1.00 | (empty) |
| curry_powder | 13-876 | Curry powder | 233 | 9.5 | 10.8 | 26.1 | N | 23.0 | 1.00 | (empty) |
| turmeric | 13-861 | Turmeric, ground | N | 6.7 | 7.0 | N | (empty) | N | 1.00 | (empty) |
| cinnamon | 13-874 | Cinnamon, ground | N | 4.0 | 1.2 | N | 53.1 | N | 1.00 | (empty) |
| garam_masala | 13-829 | Garam masala | 379 | 15.6 | 15.1 | 45.2 | N | N | 1.00 | (empty) |
| ground_ginger | 13-832 | Ginger, ground | 284 | 7.4 | 3.3 | 60.0 | 14.1 | N | 1.00 | (empty) |
| dried_oregano | 13-878 | Oregano, dried, ground | N | 9.0 | 4.3 | N | 42.5 | N | 1.00 | (empty) |
| dried_thyme | 13-883 | Thyme, dried, ground | 276 | 9.1 | 7.4 | 45.3 | 37.0 | N | 1.00 | (empty) |
| bay_leaf | 13-806 | Bay leaf, dried | 313 | 7.6 | 8.4 | 48.6 | (empty) | N | 1.00 | (empty) |
| nutmeg | 13-877 | Nutmeg, ground | N | 5.8 | 36.3 | N | 20.8 | N | 1.00 | (empty) |
| mustard_seeds | 13-839 | Mustard seeds | N | 24.9 | 28.8 | N | (empty) | N | 1.00 | (empty) |
| jasmine_rice_raw | 11-874 | Rice, Thai fragrant, raw | 352 | 6.4 | 1.1 | 84.5 | 0.8 | 0.8 | 1.00 | (empty) |
| jasmine_rice_boiled | 11-875 | Rice, Thai fragrant, boiled in unsalted water | 133 | 2.3 | 0.4 | 32.1 | Tr | Tr | 1.00 | (empty) |
| icing_sugar | 17-062 | Sugar, icing | 393 | Tr | 0.0 | 104.9 | 0.0 | 0.0 | 1.00 | (empty) |
| watercress | 13-669 | Watercress, raw | 10 | 1.9 | 0.3 | Tr | 1.5 | 1.5 | 1 | (empty) |
| lime | 14-131 | Limes, flesh only | 9 | 0.7 | 0.3 | 0.8 | (empty) | N | 1.00 | (empty) |
| lime_with_peel | 14-132 | Limes, flesh only, weighed with peel and pips | 6 | 0.5 | 0.2 | 0.6 | (empty) | N | 0.74 | (empty) |
| tortilla | 11-925 | Tortilla, wheat, soft | 285 | 7.8 | 5.7 | 53.9 | 3.6 | 1.9 | 1.00 | (empty) |
| bicarbonate_of_soda | 17-356 | Bicarbonate of soda | 0 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | 1.00 | (empty) |
| baking_powder | 17-355 | Baking powder | 163 | 5.2 | 0.0 | 37.8 | 0.0 | 0.0 | 1.00 | (empty) |
| garlic_powder | 13-830 | Garlic powder | 246 | 18.7 | 1.2 | 42.7 | (empty) | 9.9 | 1.00 | (empty) |
| green_chilli | 13-316 | Peppers, capsicum, chilli, green, raw | 20 | 2.9 | 0.6 | 0.7 | N | N | 0.90 | (empty) |
| wholegrain_mustard | 17-365 | Mustard, wholegrain | 140 | 8.2 | 10.2 | 4.2 | N | 4.9 | 1.00 | (empty) |
| mustard | 17-364 | Mustard, smooth | 139 | 7.1 | 8.2 | 9.7 | N | N | 1.00 | (empty) |
