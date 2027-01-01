# The nutrition reference against its sources

Written by `tools/nutrition/verify_reference.py`. CoFID 2021 workbook SHA-256 `436e9445ef2adb2a75f3d7edd51302de3adad25385f9795fc94ba58bd030e97d`; FoodData Central downloads `3850de85effd6d9aa471f48aab2a76c20f9bc5feb3f2f52c8ce693f9cf75d52b` (Foundation Foods) and `b80817294b8850530aaedf2e515c02593b1824f763a0ff356e5c2081643e6fd0` (SR Legacy).

cofid2021-819969d7bbfb: 211 foods, 2110 figures, each the same as its cell in the workbook; 13 names with no CoFID row and no figures; 102 portion weights, each the same as its row in FoodData Central.

## CoFID 2021

Figures are per 100 g of the edible part, as the workbook has them: `Tr` is a trace, `N` is present in an amount nobody measured, and (empty) is an empty cell. None is a zero. Carbohydrate, starch and sugars are as monosaccharide equivalents, as CoFID gives them; the app turns them into weights (nutrition/SOURCES.md).

| id | CoFID code | CoFID food name | kcal | protein_g | fat_g | carbohydrate_monosaccharide_g | starch_monosaccharide_g | total_sugars_monosaccharide_g | fibre_aoac_g | fibre_nsp_g | edible_proportion | specific_gravity |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| chicken_breast_raw | 18-290 | Chicken, light meat, raw | 106 | 24.0 | 1.1 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| chicken_breast_grilled | 18-323 | Chicken, breast, grilled without skin, meat only | 148 | 32.0 | 2.2 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| chicken_thigh_raw | 18-289 | Chicken, dark meat, raw | 109 | 20.9 | 2.8 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| chicken_raw | 18-488 | Chicken, meat, average, raw | 108 | 22.3 | 2.1 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| chicken_roasted | 18-331 | Chicken, meat, average, roasted | 177 | 27.3 | 7.5 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| chicken_whole_raw_with_bone | 18-298 | Chicken, whole, raw, meat and skin, weighed with bone | 131 | 12.4 | 9.0 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | 0.65 | (empty) |
| chicken_whole_raw | 18-297 | Chicken, whole, raw, meat and skin | 201 | 19.1 | 13.8 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | 1.00 | (empty) |
| turkey_breast_raw | 18-349 | Turkey, light meat, raw | 105 | 24.4 | 0.8 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| turkey_raw | 18-350 | Turkey, meat, average, raw | 105 | 22.6 | 1.6 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| beef_mince_raw | 18-469 | Beef, mince, raw | 225 | 19.7 | 16.2 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| beef_mince_extra_lean_raw | 18-508 | Beef, mince, raw, extra lean | 130 | 21.9 | 4.2 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | 1.00 | (empty) |
| lamb_mince_raw | 18-481 | Lamb, mince, raw | 196 | 19.1 | 13.3 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| pork_mince_raw | 18-606 | Pork, mince, raw | 164 | 19.2 | 9.7 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | 1.00 | (empty) |
| stewing_beef_raw | 18-077 | Beef, stewing steak, raw, lean and fat | 146 | 22.1 | 6.4 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| back_bacon_raw | 19-497 | Bacon rashers, back, raw | 215 | 16.5 | 16.5 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.97 | (empty) |
| streaky_bacon_raw | 19-016 | Bacon rashers, streaky, raw | 276 | 15.8 | 23.6 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | 0.91 | (empty) |
| pork_sausage_raw | 19-510 | Sausages, pork, raw | 309 | 11.9 | 25.0 | 9.6 | 6.8 | 2.8 | 2.8 | 1.6 | 1.00 | (empty) |
| chorizo | 19-516 | Chorizo | 395 | 24.0 | 32.2 | 2.4 | 1.3 | 1.1 | 1.0 | N | 1.00 | (empty) |
| salmon_raw | 16-356 | Salmon, farmed, flesh only, raw | 217 | 20.4 | 15.0 | 0.0 | 0.0 | 0.0 | 0.2 | Tr | 0.93 | (empty) |
| cod_raw | 16-372 | Cod, flesh only, raw | 75 | 17.5 | 0.6 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.90 | (empty) |
| haddock_raw | 16-375 | Haddock, flesh only, raw | 75 | 17.8 | 0.4 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.88 | (empty) |
| smoked_haddock_raw | 16-492 | Haddock, flesh only, smoked, raw | 83 | 19.7 | 0.5 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.89 | (empty) |
| prawns_raw | 16-387 | Prawns, king, raw | 77 | 17.6 | 0.7 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.54 | (empty) |
| prawns_cooked | 16-389 | Prawns, king, purchased cooked | 68 | 16.2 | 0.4 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| tuna_in_brine_drained | 16-416 | Tuna, canned in brine, drained | 109 | 24.9 | 1.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.62 | (empty) |
| tuna_in_oil_drained | 16-417 | Tuna, canned in sunflower oil, drained | 159 | 25.4 | 6.4 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.62 | (empty) |
| red_lentils_dried | 13-657 | Lentils, red, split, dried, raw | 311 | 25.6 | 1.8 | 51.2 | 49.9 | 1.3 | 17.4 | 4.9 | 1 | (empty) |
| red_lentils_boiled | 13-658 | Lentils, red, split, dried, boiled in unsalted water | 102 | 8.1 | 0.7 | 16.9 | 16.5 | 0.4 | 6.3 | 1.9 | 1 | (empty) |
| green_lentils_dried | 13-089 | Lentils, green and brown, whole, dried, raw | 297 | 24.3 | 1.9 | 48.8 | 44.5 | 1.2 | (empty) | 8.9 | 1.00 | (empty) |
| green_lentils_boiled | 13-661 | Lentils, green and brown, whole, dried, boiled in unsalted water | 92 | 7.8 | 0.7 | 14.5 | 14.3 | 0.2 | 7.4 | 3.8 | 1 | (empty) |
| chickpeas_dried | 13-074 | Beans, chick peas, Kabuli, whole, dried, raw | 320 | 21.3 | 5.4 | 49.6 | 43.8 | 2.6 | (empty) | 10.7 | 1.00 | (empty) |
| chickpeas_boiled | 13-662 | Beans, chick peas, Kabuli, whole, dried, boiled in unsalted water | 129 | 8.4 | 3 | 18.3 | 17.6 | 0.7 | 10.6 | 4.3 | 1 | (empty) |
| chickpeas_canned_drained | 13-670 | Beans, chick peas, canned, re-heated, drained | 129 | 8.4 | 3 | 18.3 | 17.6 | 0.7 | 7.1 | 4.3 | 0.62 | (empty) |
| kidney_beans_dried | 13-109 | Beans, red kidney, dried, raw | 266 | 22.1 | 1.4 | 44.1 | 38.0 | 2.5 | N | 15.7 | 1.00 | (empty) |
| kidney_beans_boiled | 13-659 | Beans, red kidney, dried, boiled in unsalted water | 100 | 8.6 | 1 | 15.1 | 14.3 | 0.8 | 11.1 | 6.7 | 1 | (empty) |
| kidney_beans_canned_drained | 13-660 | Beans, red kidney, canned in water, re-heated, drained | 100 | 8.6 | 1 | 15.1 | 14.3 | 0.8 | 6.8 | 6.7 | 0.66 | (empty) |
| butter_beans_dried | 13-070 | Beans, butter, dried, raw | 290 | 19.1 | 1.7 | 52.9 | 46.2 | 3.6 | (empty) | 16.0 | 1.00 | (empty) |
| butter_beans_boiled | 13-663 | Beans, butter, dried, boiled in unsalted water | 105 | 8.1 | 1.1 | 16.8 | 15.4 | 1.4 | 11.2 | 5.2 | 1 | (empty) |
| butter_beans_canned_drained | 13-559 | Beans, butter, canned, re-heated, drained | 77 | 5.9 | 0.5 | 13.0 | 10.9 | 1.1 | N | 4.6 | 0.57 | (empty) |
| cannellini_beans_canned_drained | 13-666 | Beans, cannellini, canned, re-heated, drained | 104 | 7.6 | 1.6 | 15.9 | 15.2 | 0.7 | 6.8 | 6.1 | 0.66 | (empty) |
| haricot_beans_dried | 13-086 | Beans, haricot, whole, dried, raw | 286 | 21.4 | 1.6 | 49.7 | 42.7 | 2.8 | (empty) | 17.0 | 1.00 | (empty) |
| haricot_beans_boiled | 13-087 | Beans, haricot, whole, dried, boiled in unsalted water | 95 | 6.6 | 0.5 | 17.2 | 15.8 | 0.8 | (empty) | 6.1 | 1.00 | (empty) |
| haricot_beans_canned_drained | 13-665 | Beans, haricot, canned, re-heated, drained | 96 | 7.1 | 1 | 15.6 | 15 | 0.6 | 6.8 | 6.1 | 0.74 | (empty) |
| peas_frozen | 13-527 | Peas, frozen, raw | 68 | 5.3 | 0.7 | 10.7 | 5.1 | 5.7 | 5.3 | 3.9 | 1.00 | (empty) |
| tofu | 13-570 | Tofu, soya bean, steamed | 73 | 8.1 | 4.2 | 0.7 | 0.3 | 0.3 | N | N | 1.00 | (empty) |
| white_rice_raw | 11-861 | Rice, white, long grain, raw | 355 | 6.7 | 1.0 | 85.1 | 84.8 | 0.2 | 1.1 | 0.9 | 1.00 | (empty) |
| white_rice_boiled | 11-862 | Rice, white, long grain, boiled in unsalted water | 131 | 2.8 | 0.4 | 31.1 | 31.1 | Tr | 0.5 | Tr | 1.00 | (empty) |
| basmati_rice_raw | 11-857 | Rice, white, basmati, raw | 351 | 8.1 | 0.5 | 83.7 | 83.6 | 0.1 | 1.1 | 0.9 | 1.00 | (empty) |
| basmati_rice_boiled | 11-858 | Rice, white, basmati, boiled in unsalted water | 117 | 2.8 | 0.7 | 26.5 | 26.5 | Tr | 0.6 | 0.6 | 1.00 | (empty) |
| brown_rice_raw | 11-868 | Rice, brown, wholegrain, raw | 333 | 7.7 | 1.5 | 77.0 | 76.3 | 0.7 | 3.0 | 1.8 | 1.00 | (empty) |
| brown_rice_boiled | 11-869 | Rice, brown, wholegrain, boiled in unsalted water | 132 | 3.6 | 0.9 | 29.2 | 29.0 | 0.1 | 1.5 | 0.9 | 1.00 | (empty) |
| risotto_rice_raw | 11-878 | Rice, white, Italian Arborio risotto, raw | 354 | 6.4 | 1.0 | 85.2 | 84.9 | 0.2 | 1.4 | 0.9 | 1.00 | (empty) |
| pasta_dried | 11-716 | Pasta, white, dried, raw | 343 | 11.3 | 1.6 | 75.6 | 73.5 | 2.1 | N | 3.7 | 1.00 | (empty) |
| pasta_boiled | 11-1129 | Pasta, white, dried, boiled in unsalted water | 169 | 5.5 | 0.8 | 37.2 | 36.1 | 1.1 | 2.5 | 1.8 | 1.00 | (empty) |
| wholewheat_pasta_dried | 11-718 | Pasta, wholewheat, spaghetti, dried, raw | 329 | 12.6 | 2.5 | 68.3 | 64.4 | 3.9 | 11.7 | 8.1 | 1.00 | (empty) |
| wholewheat_pasta_boiled | 11-723 | Pasta, wholewheat, spaghetti, dried, boiled in unsalted water | 134 | 5.2 | 1.1 | 27.5 | 27.5 | Tr | 4.2 | 4.4 | 1.00 | (empty) |
| egg_noodles_dried | 11-719 | Noodles, egg, dried, raw | 338 | 12.0 | 2.0 | 72.6 | 70.9 | 1.7 | N | 3.9 | 1.00 | (empty) |
| oats | 11-788 | Porridge oats, unfortified | 381 | 10.9 | 8.1 | 70.7 | 70.4 | 0.3 | 7.8 | 7.2 | 1.00 | (empty) |
| couscous_raw | 11-901 | Couscous, plain, raw | 364 | 12.0 | 2.1 | 79.2 | 76.9 | 2.3 | 3.7 | 3.6 | 1.00 | (empty) |
| couscous_cooked | 11-902 | Couscous, plain, cooked | 178 | 7.2 | 1.0 | 37.5 | 36.5 | 1.0 | 2.2 | 1.9 | 1.00 | (empty) |
| quinoa_raw | 14-843 | Quinoa, raw | 309 | 13.8 | 5.0 | 55.7 | 47.6 | 6.1 | 7.0 | N | 1.00 | (empty) |
| pearl_barley_raw | 11-002 | Barley, pearl, raw | 360 | 7.9 | 1.7 | 83.6 | 83.6 | Tr | (empty) | N | 1.00 | (empty) |
| plain_flour | 11-886 | Flour, wheat, white, plain, soft | 352 | 9.1 | 1.4 | 80.9 | 80.3 | 0.6 | 4.0 | 3.4 | 1.00 | (empty) |
| self_raising_flour | 11-888 | Flour, wheat, white, self raising | 348 | 8.9 | 1.5 | 79.6 | 79.0 | 0.6 | 4.0 | 3.1 | 1.00 | (empty) |
| strong_white_flour | 11-887 | Flour, wheat, bread/strong, white | 353 | 11.3 | 1.2 | 79.2 | 78.7 | 0.5 | 3.3 | 3.1 | 1.00 | (empty) |
| wholemeal_flour | 11-889 | Flour, wheat, wholemeal | 327 | 11.6 | 2.0 | 69.9 | 68.5 | 1.4 | 10.1 | 8.8 | 1.00 | (empty) |
| egg_raw | 12-937 | Eggs, chicken, whole, raw | 131 | 12.6 | 9.0 | Tr | 0.0 | Tr | 0.0 | 0.0 | 1.00 | (empty) |
| egg_white_raw | 12-938 | Eggs, chicken, white, raw | 43 | 10.8 | Tr | Tr | 0.0 | Tr | 0.0 | 0.0 | 1.00 | (empty) |
| egg_yolk_raw | 12-939 | Eggs, chicken, yolk, raw | 347 | 16.4 | 31.3 | Tr | 0.0 | Tr | 0.0 | 0.0 | 1.00 | (empty) |
| whole_milk | 12-596 | Milk, whole, pasteurised, average | 63 | 3.4 | 3.6 | 4.6 | 0.0 | 4.6 | 0.0 | 0.0 | 1.00 | (empty) |
| semi_skimmed_milk | 12-313 | Milk, semi-skimmed, pasteurised, average | 46 | 3.5 | 1.7 | 4.7 | 0.0 | 4.7 | 0.0 | 0.0 | 1.00 | 1.03 |
| skimmed_milk | 12-307 | Milk, skimmed, pasteurised, average | 34 | 3.5 | 0.3 | 4.8 | 0.0 | 4.8 | 0.0 | 0.0 | 1.00 | (empty) |
| butter | 17-661 | Butter, unsalted | 744 | 0.6 | 82.2 | 0.6 | 0.0 | 0.6 | 0.0 | 0.0 | 1.00 | (empty) |
| salted_butter | 17-685 | Butter, salted | 744 | 0.6 | 82.2 | 0.6 | 0.0 | 0.6 | 0.0 | 0.0 | 1.00 | (empty) |
| cheddar | 12-346 | Cheese, Cheddar, English | 416 | 25.4 | 34.9 | 0.1 | 0.0 | 0.1 | 0.0 | 0.0 | 1.00 | (empty) |
| feta | 12-525 | Cheese, Feta | 250 | 15.6 | 20.2 | 1.5 | 0.0 | 1.5 | 0.0 | 0.0 | 1.00 | (empty) |
| parmesan | 12-526 | Cheese, Parmesan, fresh | 415 | 36.2 | 29.7 | 0.9 | 0.0 | 0.9 | 0.0 | 0.0 | 1.00 | (empty) |
| mozzarella | 12-360 | Cheese, Mozzarella, fresh | 257 | 18.6 | 20.3 | Tr | 0.0 | Tr | 0.0 | 0.0 | 1.00 | (empty) |
| halloumi | 12-496 | Cheese, Halloumi | 313 | 23.9 | 23.5 | 1.7 | 0.0 | 1.7 | 0.0 | 0.0 | 1.00 | (empty) |
| paneer | 12-495 | Cheese, Paneer | 328 | 26.0 | 24.5 | 0.9 | 0.0 | 0.9 | 0.0 | 0.0 | 1.00 | (empty) |
| cottage_cheese | 12-539 | Cheese, cottage, plain | 103 | 9.4 | 6.0 | 3.1 | 0.0 | 3.1 | 0.0 | 0.0 | 1.00 | (empty) |
| ricotta | 12-176 | Cheese, Ricotta | 144 | 9.4 | 11.0 | 2.0 | Tr | 2.0 | (empty) | 0.0 | 1 | (empty) |
| mascarpone | 12-490 | Cheese, Mascarpone | 435 | 4.6 | 44.5 | 4.3 | 0.0 | 4.3 | 0.0 | 0.0 | 1.00 | (empty) |
| double_cream | 12-334 | Cream, fresh, double, including Jersey cream | 496 | 1.6 | 53.7 | 1.7 | 0.0 | 1.7 | 0.0 | 0.0 | 1.00 | 0.94 |
| single_cream | 12-332 | Cream, fresh, single | 193 | 3.3 | 19.1 | 2.2 | 0.0 | 2.2 | 0.0 | 0.0 | 1.00 | 1.00 |
| creme_fraiche | 12-335 | Creme fraiche, full fat | 378 | 2.2 | 40.0 | 2.4 | 0.3 | 2.1 | 0.0 | 0.0 | 1.00 | 0.97 |
| half_fat_creme_fraiche | 12-336 | Creme fraiche, half fat | 162 | 2.7 | 15.0 | 4.4 | 1.4 | 3.0 | 0.0 | 0.0 | 1.00 | 1.01 |
| greek_yogurt | 12-555 | Yogurt, Greek style, plain | 133 | 5.7 | 10.2 | 4.8 | 0.3 | 4.5 | 0.0 | 0.0 | 1.00 | 1.02 |
| whole_milk_yogurt | 12-184 | Yogurt, whole milk, plain | 79 | 5.7 | 3.0 | 7.8 | 0.0 | 7.8 | 0.0 | 0.0 | 1.00 | (empty) |
| low_fat_yogurt | 12-379 | Yogurt, low fat, plain | 57 | 4.8 | 1.0 | 7.8 | 0.3 | 7.5 | N | N | 1.00 | 1.02 |
| onion | 13-499 | Onions, raw | 35 | 1.0 | 0.1 | 8.0 | Tr | 6.2 | 2.2 | 1.1 | 0.90 | (empty) |
| red_onion | 13-499 | Onions, raw | 35 | 1.0 | 0.1 | 8.0 | Tr | 6.2 | 2.2 | 1.1 | 0.90 | (empty) |
| carrot | 13-496 | Carrots, old, raw | 34 | 0.5 | 0.4 | 7.7 | 0.1 | 7.2 | 3.9 | 2.1 | 0.71 | (empty) |
| potato | 13-489 | Potatoes, old, raw, flesh only | 82 | 1.9 | 0.1 | 19.6 | 18.7 | 0.9 | 2.0 | 0.8 | 0.85 | (empty) |
| new_potato | 13-618 | Potatoes, new and salad, flesh only, raw | 68 | 1.7 | 0.1 | 16.1 | 14.8 | 1.3 | 1.8 | 1.0 | 1.00 | (empty) |
| sweet_potato | 13-463 | Sweet potato, raw, flesh only | 87 | 1.2 | 0.3 | 21.3 | 15.6 | 5.7 | N | 2.4 | 0.84 | (empty) |
| tomato | 13-517 | Tomatoes, standard, raw | 14 | 0.5 | 0.1 | 3.0 | Tr | 3.0 | 1.0 | 1.0 | 0.99 | (empty) |
| cherry_tomato | 13-519 | Tomatoes, cherry, raw | 22 | 1.1 | 0.5 | 3.6 | Tr | 3.6 | 1.3 | 1.2 | 0.99 | (empty) |
| canned_tomatoes | 13-530 | Tomatoes, canned, whole contents | 19 | 1.1 | 0.1 | 3.8 | Tr | 3.8 | 0.8 | 0.7 | 1.00 | (empty) |
| tomato_puree | 13-531 | Tomato puree | 67 | 4.4 | 0.2 | 12.9 | Tr | 12.9 | 4.7 | 3.0 | 1.00 | (empty) |
| red_pepper | 13-524 | Pepper, capsicum, red, raw | 21 | 0.8 | 0.2 | 4.3 | Tr | 4.2 | 2.2 | 1.0 | 0.84 | (empty) |
| yellow_pepper | 13-526 | Pepper, capsicum, yellow, raw | 23 | 0.8 | 0.2 | 4.6 | Tr | 4.4 | 2.2 | 1.0 | 0.84 | (empty) |
| green_pepper | 13-318 | Peppers, capsicum, green, raw | 15 | 0.8 | 0.3 | 2.6 | 0.1 | 2.4 | N | 1.6 | 0.84 | (empty) |
| courgette | 13-627 | Courgette, raw | 16 | 1.3 | 0.2 | 2.3 | 0.1 | 2.2 | 0.5 | 0.9 | 0.92 | (empty) |
| mushroom | 13-505 | Mushrooms, white, raw | 7 | 1.0 | 0.2 | 0.3 | Tr | 0.3 | 0.7 | 1.2 | 0.96 | (empty) |
| spinach | 13-572 | Spinach, mature, raw | 25 | 2.8 | 0.8 | 1.6 | 0.1 | 1.5 | N | 2.1 | 0.81 | (empty) |
| baby_spinach | 13-521 | Spinach, baby, raw | 16 | 2.6 | 0.6 | 0.2 | 0.2 | Tr | 1.0 | 1.2 | 1.00 | (empty) |
| broccoli | 13-502 | Broccoli, green, raw | 34 | 4.3 | 0.6 | 3.2 | 0.6 | 1.9 | 4.0 | 2.5 | 0.56 | (empty) |
| cauliflower | 13-512 | Cauliflower, raw | 30 | 2.5 | 0.4 | 4.4 | 0.2 | 2.9 | 1.8 | 1.8 | 0.53 | (empty) |
| aubergine | 13-161 | Aubergine, raw | 15 | 0.9 | 0.4 | 2.2 | 0.2 | 2.0 | N | 2.0 | 0.96 | (empty) |
| celery | 13-636 | Celery, raw | 9 | 0.5 | 0.1 | 1.4 | Tr | 1.4 | 1.5 | 1.1 | 0.24 | (empty) |
| leek | 13-624 | Leeks, raw | 23 | 1.5 | 0.2 | 4.1 | 0.3 | 3.8 | 2.8 | 2.2 | 0.66 | (empty) |
| cabbage | 13-582 | Cabbage, average, raw | 26 | 1.8 | 0.2 | 4.4 | 0.0 | 4.4 | 3.5 | 2.3 | 1.00 | (empty) |
| kale | 13-234 | Curly kale, raw | 33 | 3.4 | 1.6 | 1.4 | 0.1 | 1.3 | N | 3.1 | 0.85 | (empty) |
| sweetcorn_canned_drained | 13-529 | Sweetcorn kernels, canned in water, drained | 78 | 2.6 | 1.7 | 13.9 | 6.2 | 7.5 | 3.1 | 2.5 | 0.87 | (empty) |
| butternut_squash | 13-355 | Squash, butternut, raw | 36 | 1.1 | 0.1 | 8.3 | 3.4 | 4.5 | (empty) | 1.6 | 0.82 | (empty) |
| cucumber | 13-523 | Cucumber, raw, flesh and skin | 14 | 1.0 | 0.6 | 1.2 | Tr | 1.2 | 0.7 | 0.7 | 0.92 | (empty) |
| lettuce | 13-520 | Lettuce, average, raw | 11 | 1.2 | 0.1 | 1.4 | Tr | 1.4 | 1.5 | 1.3 | 0.82 | (empty) |
| spring_onion | 13-352 | Spring onions, bulbs and tops, raw | 23 | 2.0 | 0.5 | 3.0 | 0.2 | 2.8 | N | 1.5 | 0.69 | (empty) |
| parsnip | 13-312 | Parsnip, raw | 64 | 1.8 | 1.1 | 12.5 | 6.2 | 5.7 | 4.7 | 4.6 | 0.72 | (empty) |
| green_beans | 13-514 | Beans, green, raw | 24 | 2.1 | 0.4 | 3.1 | 1.0 | 2.2 | 3.4 | 2.5 | 0.91 | (empty) |
| lemon_juice | 14-277 | Lemon juice, fresh | 7 | 0.3 | Tr | 1.6 | 0.0 | 1.6 | N | 0.1 | 1.00 | (empty) |
| lime_juice | 14-279 | Lime juice, fresh | 9 | 0.4 | 0.1 | 1.6 | 0.0 | 1.6 | (empty) | 0.1 | 1.00 | (empty) |
| lemon | 14-128 | Lemons, whole, without pips | 19 | 1.0 | 0.3 | 3.2 | 0.0 | 3.2 | N | N | 0.99 | (empty) |
| banana | 14-318 | Bananas, flesh only | 81 | 1.2 | 0.1 | 20.3 | 2.2 | 18.1 | 1.4 | 0.8 | 1 | (empty) |
| banana_with_skin | 14-347 | Bananas, raw, flesh only, weighed with skin | 51 | 0.8 | Tr | 12.8 | 1.4 | 11.4 | 0.9 | 0.5 | 0.63 | (empty) |
| apple | 14-319 | Apples, eating, raw, flesh and skin | 51 | 0.6 | 0.5 | 11.6 | Tr | 11.6 | 1.2 | 1.3 | 1 | (empty) |
| apple_with_core | 14-346 | Apples, eating, raw, flesh and skin, weighed with core | 43 | 0.5 | 0.4 | 10.0 | Tr | 10.0 | 1.0 | 1.1 | 0.87 | (empty) |
| avocado | 14-386 | Avocado, Hass, flesh only | 171 | 1.8 | 17.4 | 1.8 | Tr | 0.4 | 3.1 | 3.4 | 1 | (empty) |
| avocado_with_skin_and_stone | 14-387 | Avocado, Hass, flesh only, weighed with skin and stone | 118 | 1.3 | 12 | 1.3 | Tr | 0.3 | 2.1 | 2.3 | 0.69 | (empty) |
| blueberries | 14-325 | Blueberries | 40 | 0.9 | 0.2 | 9.1 | Tr | 9.1 | 1.5 | 1.5 | 1.00 | (empty) |
| raspberries | 14-375 | Raspberries, raw | 25 | 0.8 | 0.3 | 5.1 | 0 | 5.1 | 3.7 | 2.5 | 1 | (empty) |
| strawberries | 14-324 | Strawberries, raw | 30 | 0.6 | 0.5 | 6.1 | 0.0 | 6.1 | 3.8 | 1.0 | 0.94 | (empty) |
| orange | 14-327 | Oranges, flesh only | 36 | 0.8 | 0.2 | 8.2 | 0.0 | 8.2 | 1.2 | 1.7 | 0.71 | (empty) |
| mango | 14-378 | Mangoes, ripe, flesh only, raw | 48 | 0.7 | 0.6 | 10.7 | 0.3 | 10.4 | 1.1 | 2.6 | 1 | (empty) |
| olive_oil | 17-038 | Oil, olive | 899 | Tr | 99.9 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| rapeseed_oil | 17-041 | Oil, rapeseed | 899 | Tr | 99.9 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| sunflower_oil | 17-045 | Oil, sunflower | 899 | Tr | 99.9 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| vegetable_oil | 17-686 | Oil, vegetable, average | 899 | Tr | 99.9 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| sesame_oil | 17-043 | Oil, sesame | 898 | 0.2 | 99.7 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| coconut_oil | 17-031 | Oil, coconut | 899 | Tr | 99.9 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| ghee | 17-640 | Ghee, butter | 878 | 0.1 | 97.6 | Tr | 0.0 | Tr | 0.0 | 0.0 | 1.00 | (empty) |
| white_sugar | 17-063 | Sugar, white | 394 | Tr | 0.0 | 105.0 | 0.0 | 105.0 | 0.0 | 0.0 | 1.00 | (empty) |
| brown_sugar | 17-060 | Sugar, brown | 380 | 0.1 | 0.0 | 101.3 | 0.0 | 101.3 | 0.0 | 0.0 | 1.00 | (empty) |
| demerara_sugar | 17-061 | Sugar, Demerara | 394 | 0.5 | 0.0 | 104.5 | 0.0 | 104.5 | 0.0 | 0.0 | 1.00 | (empty) |
| honey | 17-050 | Honey | 288 | 0.4 | 0.0 | 76.4 | 0.0 | 76.4 | 0.0 | 0.0 | 1.00 | (empty) |
| salt | 17-367 | Salt | 0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| water | 17-377 | Water, distilled | 0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| soy_sauce | 17-721 | Soy sauce, light and dark varieties | 79 | 3.0 | Tr | 17.9 | 1.5 | 16.4 | Tr | 0.0 | 1.00 | (empty) |
| peanut_butter | 14-892 | Peanut butter, smooth | 607 | 22.8 | 51.8 | 13.1 | 6.4 | 6.7 | 6.6 | 5.4 | 1.00 | (empty) |
| tahini | 14-847 | Tahini paste | 607 | 18.5 | 58.9 | 0.9 | 0.5 | 0.4 | N | 8.0 | 1.00 | (empty) |
| coconut_milk | 14-889 | Coconut milk, retail | 169 | 1.1 | 16.9 | 3.3 | 1.3 | 2 | 0.4 | N | 1.00 | (empty) |
| reduced_fat_coconut_milk | 14-890 | Coconut milk, reduced fat, retail | 79 | 0.7 | 7.7 | 2 | 0.9 | 1.1 | 0.1 | N | 1.00 | (empty) |
| almonds | 14-896 | Almonds, whole kernels | 554 | 21.2 | 49.9 | 5.3 | 0.8 | 4.5 | 12.5 | N | 1 | (empty) |
| cashews | 14-811 | Cashew nuts, kernel only, plain | 573 | 17.7 | 48.2 | 18.1 | 13.5 | 4.6 | (empty) | 3.2 | 1.00 | (empty) |
| peanuts | 14-877 | Peanuts, kernel only, plain, unsalted | 564 | 25.8 | 46.0 | 12.5 | 6.3 | 6.2 | N | 6.2 | 1.00 | (empty) |
| chicken_stock | 17-681 | Stock, chicken, ready made, retail | 12 | 2.3 | 0.2 | 0.2 | 0.1 | 0.1 | 0.3 | N | 1.00 | (empty) |
| chicken_stock_cube | 17-726 | Stock cubes, chicken | N | 15.4 | 15.4 | N | N | N | 0.6 | N | 1.00 | (empty) |
| vegetable_stock_cube | 17-727 | Stock cubes, vegetable | N | 13.5 | 17.3 | N | N | N | 1.8 | N | 1.00 | (empty) |
| beef_stock_cube | 17-515 | Stock cubes, beef | N | 16.8 | 9.2 | N | N | N | 0.0 | 0.0 | 1.00 | (empty) |
| mayonnaise | 17-654 | Mayonnaise, standard, retail | 686 | 1.1 | 74.8 | 2.4 | Tr | 2.4 | 0.0 | 0.0 | 1.00 | (empty) |
| tomato_ketchup | 17-709 | Tomato ketchup | 115 | 1.6 | 0.1 | 28.6 | 1.1 | 27.5 | 0.9 | 0.9 | 1.00 | (empty) |
| vinegar | 17-339 | Vinegar | 22 | 0.4 | 0.0 | 0.6 | 0.0 | 0.6 | 0.0 | 0.0 | 1.00 | (empty) |
| garlic | 13-244 | Garlic, raw | 98 | 7.9 | 0.6 | 16.3 | 14.7 | 1.6 | N | 4.1 | 0.79 | (empty) |
| ginger | 13-890 | Ginger, fresh | 44 | 1.8 | 0.8 | 8.1 | 6.4 | 1.7 | 2.0 | N | 0.93 | (empty) |
| red_chilli | 13-317 | Peppers, capsicum, chilli, red, raw | 26 | 1.8 | 0.3 | 4.2 | Tr | 4.2 | (empty) | N | 0.87 | (empty) |
| fresh_coriander | 13-888 | Coriander leaves, fresh | 18 | 2.1 | 0.5 | 1.2 | 0.3 | 0.9 | 2.8 | N | 0.78 | (empty) |
| fresh_parsley | 13-844 | Parsley, fresh | 34 | 3.0 | 1.3 | 2.7 | 0.4 | 2.3 | N | 5.0 | 0.80 | (empty) |
| fresh_basil | 13-804 | Basil, fresh | 40 | 3.1 | 0.8 | 5.1 | Tr | N | N | N | 1.00 | (empty) |
| fresh_mint | 13-836 | Mint, fresh | 43 | 3.8 | 0.7 | 5.3 | N | N | N | N | 1.00 | (empty) |
| fresh_thyme | 13-893 | Thyme, fresh | 95 | 3.0 | 2.5 | 15.1 | N | 0.6 | 12.3 | N | 1.00 | (empty) |
| fresh_rosemary | 13-892 | Rosemary, fresh | 99 | 1.4 | 4.4 | 13.5 | N | N | 12.4 | N | 1.00 | (empty) |
| black_pepper | 13-880 | Pepper, black | N | 10.4 | 3.3 | N | Tr | 0.6 | 25.3 | N | 1.00 | (empty) |
| cumin | 13-889 | Cumin seeds | N | 17.8 | 22.3 | N | N | 2.3 | 10.5 | N | 1.00 | (empty) |
| ground_coriander | 13-875 | Coriander seeds | N | 12.4 | 17.8 | N | N | N | 41.9 | N | 1.00 | (empty) |
| paprika | 13-879 | Paprika | N | 14.1 | 12.9 | N | N | 10.3 | 34.9 | N | 1.00 | (empty) |
| chilli_powder | 13-873 | Chilli powder | N | 13.5 | 14.3 | N | N | 7.2 | 34.8 | N | 1.00 | (empty) |
| curry_powder | 13-876 | Curry powder | 233 | 9.5 | 10.8 | 26.1 | N | N | N | 23.0 | 1.00 | (empty) |
| turmeric | 13-861 | Turmeric, ground | N | 6.7 | 7.0 | N | N | N | (empty) | N | 1.00 | (empty) |
| cinnamon | 13-874 | Cinnamon, ground | N | 4.0 | 1.2 | N | N | 2.2 | 53.1 | N | 1.00 | (empty) |
| garam_masala | 13-829 | Garam masala | 379 | 15.6 | 15.1 | 45.2 | N | N | N | N | 1.00 | (empty) |
| ground_ginger | 13-832 | Ginger, ground | 284 | 7.4 | 3.3 | 60.0 | 40.2 | 19.8 | 14.1 | N | 1.00 | (empty) |
| dried_oregano | 13-878 | Oregano, dried, ground | N | 9.0 | 4.3 | N | N | 4.1 | 42.5 | N | 1.00 | (empty) |
| dried_thyme | 13-883 | Thyme, dried, ground | 276 | 9.1 | 7.4 | 45.3 | N | 1.7 | 37.0 | N | 1.00 | (empty) |
| bay_leaf | 13-806 | Bay leaf, dried | 313 | 7.6 | 8.4 | 48.6 | Tr | N | (empty) | N | 1.00 | (empty) |
| nutmeg | 13-877 | Nutmeg, ground | N | 5.8 | 36.3 | N | N | 28.5 | 20.8 | N | 1.00 | (empty) |
| mustard_seeds | 13-839 | Mustard seeds | N | 24.9 | 28.8 | N | N | N | (empty) | N | 1.00 | (empty) |
| jasmine_rice_raw | 11-874 | Rice, Thai fragrant, raw | 352 | 6.4 | 1.1 | 84.5 | 84.4 | 0.1 | 0.8 | 0.8 | 1.00 | (empty) |
| jasmine_rice_boiled | 11-875 | Rice, Thai fragrant, boiled in unsalted water | 133 | 2.3 | 0.4 | 32.1 | 28.7 | Tr | Tr | Tr | 1.00 | (empty) |
| icing_sugar | 17-062 | Sugar, icing | 393 | Tr | 0.0 | 104.9 | 1.1 | 103.8 | 0.0 | 0.0 | 1.00 | (empty) |
| watercress | 13-669 | Watercress, raw | 10 | 1.9 | 0.3 | Tr | Tr | Tr | 1.5 | 1.5 | 1 | (empty) |
| lime | 14-131 | Limes, flesh only | 9 | 0.7 | 0.3 | 0.8 | 0.0 | 0.8 | (empty) | N | 1.00 | (empty) |
| lime_with_peel | 14-132 | Limes, flesh only, weighed with peel and pips | 6 | 0.5 | 0.2 | 0.6 | 0.0 | 0.6 | (empty) | N | 0.74 | (empty) |
| tortilla | 11-925 | Tortilla, wheat, soft | 285 | 7.8 | 5.7 | 53.9 | 51.9 | 2.0 | 3.6 | 1.9 | 1.00 | (empty) |
| bicarbonate_of_soda | 17-356 | Bicarbonate of soda | 0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | 1.00 | (empty) |
| baking_powder | 17-355 | Baking powder | 163 | 5.2 | 0.0 | 37.8 | 37.8 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| garlic_powder | 13-830 | Garlic powder | 246 | 18.7 | 1.2 | 42.7 | 38.5 | 4.2 | (empty) | 9.9 | 1.00 | (empty) |
| green_chilli | 13-316 | Peppers, capsicum, chilli, green, raw | 20 | 2.9 | 0.6 | 0.7 | Tr | 0.7 | N | N | 0.90 | (empty) |
| wholegrain_mustard | 17-365 | Mustard, wholegrain | 140 | 8.2 | 10.2 | 4.2 | 0.3 | 3.9 | N | 4.9 | 1.00 | (empty) |
| mustard | 17-364 | Mustard, smooth | 139 | 7.1 | 8.2 | 9.7 | 1.9 | 7.8 | N | N | 1.00 | (empty) |
| marmalade | 17-078 | Marmalade | 261 | 0.1 | 0.0 | 69.5 | 0.0 | 69.5 | 0.5 | 0.3 | 1.00 | (empty) |
| jam | 17-073 | Jam, fruit with edible seeds | 261 | 0.6 | 0.0 | 69.0 | 0.0 | 69.0 | N | N | 1.00 | (empty) |
| semolina | 11-903 | Semolina, raw | 349 | 10.6 | 1.6 | 77.9 | 77.3 | 0.6 | 2.9 | 2.4 | 1.00 | (empty) |
| split_peas_dried | 13-141 | Peas, split, dried, raw | 328 | 22.1 | 2.4 | 58.2 | 54.7 | 1.9 | (empty) | 6.3 | 1.00 | (empty) |
| split_chickpeas_dried | 13-076 | Beans, chick peas, Kabuli, split, dried, raw | 325 | 22.7 | 5.4 | 49.6 | 43.8 | 2.6 | (empty) | N | 1.00 | (empty) |
| flaked_almonds | 14-870 | Almonds, flaked and ground | 612 | 21.1 | 55.8 | 6.9 | 2.7 | 4.2 | N | 7.4 | 1.00 | (empty) |
| rocket | 13-522 | Rocket, raw | 18 | 3.6 | 0.4 | Tr | Tr | Tr | 1.7 | 1.3 | 1.00 | (empty) |
| raisins | 14-393 | Raisins, dried | 256 | 3 | 1 | 62.6 | 0 | 62.6 | 2.7 | 2 | 1 | (empty) |
| sultanas | 14-263 | Sultanas | 275 | 2.7 | 0.4 | 69.4 | 0.0 | 69.4 | N | 2.0 | 1.00 | (empty) |
| cocoa_powder | 12-545 | Cocoa powder | 312 | 18.5 | 21.7 | 11.5 | 11.5 | Tr | N | 12.1 | 1.00 | (empty) |
| worcestershire_sauce | 17-723 | Worcestershire sauce | 113 | 1.4 | 0.1 | 28.3 | N | 21.5 | Tr | Tr | 1.00 | (empty) |

## FoodData Central portions

Grams of the edible part. `only` US: a US egg grade, used for recipes read as American.

| food | measure | size | only | FDC id | FDC food | portion | grams |
|---|---|---|---|---|---|---|---|
| onion | each |  |  | 790646 | Onions, yellow, raw | 1.0 Onion Edible | 143.0 |
| red_onion | each |  |  | 790577 | Onions, red, raw | 1.0 Onion Edible | 197.0 |
| onion | each | small |  | 170000 | Onions, raw | 1 small | 70 |
| onion | each | medium |  | 170000 | Onions, raw | 1 medium (2-1/2" dia) | 110 |
| onion | each | large |  | 170000 | Onions, raw | 1 large | 150 |
| red_onion | each | small |  | 170000 | Onions, raw | 1 small | 70 |
| red_onion | each | medium |  | 170000 | Onions, raw | 1 medium (2-1/2" dia) | 110 |
| red_onion | each | large |  | 170000 | Onions, raw | 1 large | 150 |
| carrot | each | small |  | 170393 | Carrots, raw | 1 small (5-1/2" long) | 50 |
| carrot | each | medium |  | 170393 | Carrots, raw | 1 medium | 61 |
| carrot | each | large |  | 170393 | Carrots, raw | 1 large (7-1/4" to 8-/1/2" long) | 72 |
| tomato | each | medium |  | 170457 | Tomatoes, red, ripe, raw, year round average | 1 medium whole (2-3/5" dia) | 123 |
| tomato | each | large |  | 170457 | Tomatoes, red, ripe, raw, year round average | 1 large whole (3" dia) | 182 |
| cherry_tomato | each |  |  | 170457 | Tomatoes, red, ripe, raw, year round average | 1 cherry | 17 |
| red_pepper | each | small |  | 170108 | Peppers, sweet, red, raw | 1 small | 74 |
| red_pepper | each | medium |  | 170108 | Peppers, sweet, red, raw | 1 medium (approx 2-3/4" long, 2-1/2 dia.) | 119 |
| red_pepper | each | large |  | 170108 | Peppers, sweet, red, raw | 1 large (2-1/4 per pound, approx 3-3/4" long, 3" dia.) | 164 |
| green_pepper | each | medium |  | 170427 | Peppers, sweet, green, raw | 1 medium (approx 2-3/4" long, 2-1/2" dia) | 119 |
| green_pepper | each | large |  | 170427 | Peppers, sweet, green, raw | 1 large (2-1/4 per lb, approx 3-3/4" long, 3" dia) | 164 |
| yellow_pepper | each | large |  | 169383 | Peppers, sweet, yellow, raw | 1 pepper, large (3-3/4" long, 3" dia) | 186 |
| courgette | each | small |  | 169291 | Squash, summer, zucchini, includes skin, raw | 1 small | 118 |
| courgette | each | medium |  | 169291 | Squash, summer, zucchini, includes skin, raw | 1 medium | 196 |
| courgette | each | large |  | 169291 | Squash, summer, zucchini, includes skin, raw | 1 large | 323 |
| mushroom | each | small |  | 169251 | Mushrooms, white, raw | 1 small | 10 |
| mushroom | each | medium |  | 169251 | Mushrooms, white, raw | 1 medium | 18 |
| mushroom | each | large |  | 169251 | Mushrooms, white, raw | 1 large | 23 |
| celery | stalk | small |  | 169988 | Celery, raw | 1 stalk, small (5" long) | 17 |
| celery | stalk | medium |  | 169988 | Celery, raw | 1 stalk, medium (7-1/2" - 8" long) | 40 |
| celery | stalk | large |  | 169988 | Celery, raw | 1 stalk, large (11"-12" long) | 64 |
| leek | each |  |  | 169246 | Leeks, (bulb and lower leaf-portion), raw | 1 leek | 89 |
| cucumber | each |  |  | 168409 | Cucumber, with peel, raw | 1 cucumber (8-1/4") | 301 |
| spring_onion | each | small |  | 170005 | Onions, spring or scallions (includes tops and bulb), raw | 1 small (3" long) | 5 |
| spring_onion | each | medium |  | 170005 | Onions, spring or scallions (includes tops and bulb), raw | 1 medium (4-1/8" long) | 15 |
| spring_onion | each | large |  | 170005 | Onions, spring or scallions (includes tops and bulb), raw | 1 large | 25 |
| garlic | clove |  |  | 169230 | Garlic, raw | 1 clove | 3 |
| banana | each | small |  | 173944 | Bananas, raw | 1 small (6" to 6-7/8" long) | 101 |
| banana | each | medium |  | 173944 | Bananas, raw | 1 medium (7" to 7-7/8" long) | 118 |
| banana | each | large |  | 173944 | Bananas, raw | 1 large (8" to 8-7/8" long) | 136 |
| apple | each | small |  | 171688 | Apples, raw, with skin (Includes foods for USDA's Food Distribution Program) | 1 small (2-3/4" dia) | 149 |
| apple | each | medium |  | 171688 | Apples, raw, with skin (Includes foods for USDA's Food Distribution Program) | 1 medium (3" dia) | 182 |
| apple | each | large |  | 171688 | Apples, raw, with skin (Includes foods for USDA's Food Distribution Program) | 1 large (3-1/4" dia) | 223 |
| avocado | each |  |  | 171706 | Avocados, raw, California | 1 fruit, without skin and seed | 136 |
| orange | each |  |  | 169097 | Oranges, raw, all commercial varieties | 1 fruit (2-5/8" dia) | 131 |
| lemon_juice | each |  |  | 167747 | Lemon juice, raw | 1 lemon yields | 48 |
| lemon_juice | cup |  |  | 167747 | Lemon juice, raw | 1 cup | 244 |
| lime_juice | each |  |  | 168156 | Lime juice, raw | 1 lime yields | 44 |
| lime_juice | cup |  |  | 168156 | Lime juice, raw | 1 cup | 242 |
| egg_raw | each |  | US | 748967 | Eggs, Grade A, Large, egg whole | 1.0 egg whole without shell | 50.3 |
| egg_raw | each | large | US | 171287 | Egg, whole, raw, fresh | 1 large | 50 |
| egg_raw | each | medium | US | 171287 | Egg, whole, raw, fresh | 1 medium | 44 |
| egg_raw | each | small | US | 171287 | Egg, whole, raw, fresh | 1 small | 38 |
| egg_raw | each | extra large | US | 171287 | Egg, whole, raw, fresh | 1 extra large | 56 |
| egg_white_raw | each |  | US | 747997 | Eggs, Grade A, Large, egg white | 1.0 egg white | 34.0 |
| egg_yolk_raw | each |  | US | 748236 | Eggs, Grade A, Large, egg yolk | 1.0 egg yolk | 17.0 |
| olive_oil | ml |  |  | 748608 | Oil, olive, extra virgin | 100.0 milliliter | 90.7 |
| rapeseed_oil | ml |  |  | 748278 | Oil, canola | 100.0 milliliter | 90.9 |
| vegetable_oil | ml |  |  | 748278 | Oil, canola | 100.0 milliliter | 90.9 |
| sunflower_oil | tbsp |  |  | 171025 | Oil, sunflower, linoleic, (approx. 65%) | 1 tbsp | 13.6 |
| sunflower_oil | cup |  |  | 171025 | Oil, sunflower, linoleic, (approx. 65%) | 1 cup | 218 |
| sunflower_oil | tsp |  |  | 171025 | Oil, sunflower, linoleic, (approx. 65%) | 1 tsp | 4.5 |
| sesame_oil | tbsp |  |  | 171016 | Oil, sesame, salad or cooking | 1 tablespoon | 13.6 |
| sesame_oil | cup |  |  | 171016 | Oil, sesame, salad or cooking | 1 cup | 218 |
| sesame_oil | tsp |  |  | 171016 | Oil, sesame, salad or cooking | 1 tsp | 4.5 |
| butter | tbsp |  |  | 173430 | Butter, without salt | 1 tbsp | 14.2 |
| butter | cup |  |  | 173430 | Butter, without salt | 1 cup | 227 |
| salted_butter | tbsp |  |  | 173410 | Butter, salted | 1 tbsp | 14.2 |
| salted_butter | cup |  |  | 173410 | Butter, salted | 1 cup | 227 |
| whole_milk | cup |  |  | 171265 | Milk, whole, 3.25% milkfat, with added vitamin D | 1 cup | 244 |
| whole_milk | tbsp |  |  | 171265 | Milk, whole, 3.25% milkfat, with added vitamin D | 1 tbsp | 15 |
| skimmed_milk | cup |  |  | 171269 | Milk, nonfat, fluid, with added vitamin A and vitamin D (fat free or skim) | 1 cup | 245 |
| plain_flour | cup |  |  | 169761 | Wheat flour, white, all-purpose, unenriched | 1 cup | 125 |
| strong_white_flour | cup |  |  | 168896 | Wheat flour, white, bread, enriched | 1 cup | 137 |
| white_sugar | cup |  |  | 746784 | Sugars, granulated | 1.0 cup | 188.0 |
| white_sugar | tsp |  |  | 746784 | Sugars, granulated | 1.0 teaspoon | 4.0 |
| white_rice_raw | cup |  |  | 169756 | Rice, white, long-grain, regular, raw, unenriched | 1 cup | 185 |
| oats | cup |  |  | 173904 | Cereals, oats, regular and quick, not fortified, dry | 1 cup | 81 |
| honey | tbsp |  |  | 169640 | Honey | 1 tbsp | 21 |
| honey | cup |  |  | 169640 | Honey | 1 cup | 339 |
| soy_sauce | tbsp |  |  | 174277 | Soy sauce made from soy and wheat (shoyu) | 1 tbsp | 16 |
| soy_sauce | tsp |  |  | 174277 | Soy sauce made from soy and wheat (shoyu) | 1 tsp | 5.3 |
| soy_sauce | cup |  |  | 174277 | Soy sauce made from soy and wheat (shoyu) | 1 cup | 255 |
| tomato_puree | tbsp |  |  | 170459 | Tomato products, canned, paste, without salt added (Includes foods for USDA's Food Distribution Program) | 1 tbsp | 16 |
| tomato_puree | cup |  |  | 170459 | Tomato products, canned, paste, without salt added (Includes foods for USDA's Food Distribution Program) | 1 cup | 262 |
| peanut_butter | tbsp |  |  | 324860 | Peanut butter, smooth style, with salt | 2.0 tablespoon | 32.0 |
| peanut_butter | cup |  |  | 324860 | Peanut butter, smooth style, with salt | 1.0 cup | 258.0 |
| tomato_ketchup | tbsp |  |  | 168556 | Catsup | 1 tbsp | 17 |
| tomato_ketchup | cup |  |  | 168556 | Catsup | 1 cup | 240 |
| vinegar | tbsp |  |  | 172237 | Vinegar, distilled | 1 tbsp | 14.9 |
| vinegar | tsp |  |  | 172237 | Vinegar, distilled | 1 tsp | 5 |
| vinegar | cup |  |  | 172237 | Vinegar, distilled | 1 cup | 238 |
| mayonnaise | tbsp |  |  | 171009 | Salad dressing, mayonnaise, regular | 1 tbsp | 13.8 |
| mayonnaise | cup |  |  | 171009 | Salad dressing, mayonnaise, regular | 1 cup | 220 |
| coconut_milk | cup |  |  | 170173 | Nuts, coconut milk, canned (liquid expressed from grated meat and water) | 1 cup | 226 |
| coconut_milk | tbsp |  |  | 170173 | Nuts, coconut milk, canned (liquid expressed from grated meat and water) | 1 tbsp | 15 |
| couscous_raw | cup |  |  | 169699 | Couscous, dry | 1 cup | 173 |
| quinoa_raw | cup |  |  | 168874 | Quinoa, uncooked | 1 cup | 170 |
| red_lentils_dried | cup |  |  | 174284 | Lentils, pink or red, raw | 1 cup | 192 |
| green_lentils_dried | cup |  |  | 172420 | Lentils, raw | 1 cup | 192 |
| green_lentils_dried | tbsp |  |  | 172420 | Lentils, raw | 1 tablespoon | 12 |
| chicken_stock | cup |  |  | 172884 | Soup, stock, chicken, home-prepared | 1 cup | 240 |
| peas_frozen | cup |  |  | 170016 | Peas, green, frozen, unprepared (Includes foods for USDA's Food Distribution Program) | 1 cup | 134 |
| white_rice_boiled | cup |  |  | 169757 | Rice, white, long-grain, regular, unenriched, cooked without salt | 1 cup | 158 |
