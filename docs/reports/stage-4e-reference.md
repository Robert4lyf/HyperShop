# The nutrition reference against its sources

Written by `tools/nutrition/verify_reference.py`. CoFID 2021 workbook SHA-256 `436e9445ef2adb2a75f3d7edd51302de3adad25385f9795fc94ba58bd030e97d`; FoodData Central downloads `3850de85effd6d9aa471f48aab2a76c20f9bc5feb3f2f52c8ce693f9cf75d52b` (Foundation Foods) and `b80817294b8850530aaedf2e515c02593b1824f763a0ff356e5c2081643e6fd0` (SR Legacy).

cofid2021-cc7822209268: 450 CoFID foods, 4500 figures, each the same as its cell in the workbook; 10 names with no row and no figures; 53 FoodData Central foods, 265 figures, each the same as its row there; 205 portion weights, each the same as its row in FoodData Central; 15 UK weights, each line found once in its report; and 2406 more CoFID rows to search, 24060 figures, each the same as its cell in the workbook.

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
| mixed_herbs | 13-884 | Mixed herbs, dried | 261 | 12.1 | 8.5 | 36.3 | N | N | N | N | 1.00 | (empty) |
| fresh_dill | 13-824 | Dill, fresh | 25 | 3.7 | 0.8 | 0.9 | 0.1 | 0.8 | (empty) | 2.5 | 1.00 | (empty) |
| fresh_chives | 13-887 | Chives, fresh | 27 | 3.3 | 0.7 | 1.9 | Tr | 1.9 | 2.5 | 1.9 | 1.00 | (empty) |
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
| braising_steak_raw | 18-007 | Beef, braising steak, raw, lean and fat | 160 | 20.7 | 8.6 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | 0.99 | (empty) |
| beef_brisket_raw | 18-013 | Beef, brisket, raw, lean and fat | 218 | 18.4 | 16.0 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | 0.99 | (empty) |
| fillet_steak_raw | 18-017 | Beef, fillet steak, raw, lean and fat | 155 | 20.9 | 7.9 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | 1.00 | (empty) |
| rump_steak_raw | 18-471 | Beef, rump steak, raw, lean and fat | 174 | 20.7 | 10.1 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| sirloin_steak_raw | 18-065 | Beef, sirloin steak, raw, lean and fat | 201 | 21.6 | 12.7 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | 1.00 | (empty) |
| beef_topside_raw | 18-085 | Beef, topside, raw, lean and fat | 198 | 20.4 | 12.9 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | 1.00 | (empty) |
| beef_silverside_raw | 18-055 | Beef, silverside, raw, lean and fat | 215 | 20.4 | 14.8 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | 0.99 | (empty) |
| lamb_raw | 18-478 | Lamb, average, raw, lean and fat | 187 | 19.0 | 12.3 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| lamb_shoulder_raw | 18-170 | Lamb, shoulder, raw, lean and fat | 235 | 17.6 | 18.3 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | 1.00 | (empty) |
| lamb_neck_fillet_raw | 18-161 | Lamb, neck fillet, raw, lean and fat | 232 | 18.4 | 17.6 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | 1.00 | (empty) |
| stewing_lamb_raw | 18-182 | Lamb, stewing, raw, lean and fat | 203 | 22.5 | 12.6 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | 1.00 | (empty) |
| pork_belly_raw | 18-557 | Pork, belly joint/slices, raw, lean and fat | 258 | 19.1 | 20.2 | 0.0 | 0.0 | 0.0 | 0 | 0.0 | 1.00 | (empty) |
| diced_pork_raw | 18-530 | Pork, diced, raw, lean and fat | 132 | 22.8 | 4.5 | 0 | 0 | 0 | 0 | 0 | 1 | (empty) |
| pork_fillet_raw | 18-511 | Pork, fillet medallions, raw, lean and fat | 106 | 22.6 | 1.8 | 0 | 0 | 0 | 0 | 0 | 1 | (empty) |
| pork_loin_steak_raw | 18-522 | Pork, loin steaks, raw, lean and fat | 187 | 21.4 | 11.2 | 0 | 0 | 0 | 0 | 0 | 1 | (empty) |
| pork_shoulder_raw | 18-602 | Pork, hand, shoulder joint, raw, lean and fat | 218 | 18.1 | 16.2 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | 1.00 | (empty) |
| gammon_raw | 19-020 | Ham, gammon joint, raw | 138 | 17.5 | 7.5 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.92 | (empty) |
| ham | 19-496 | Ham | 107 | 18.4 | 3.3 | 1.0 | 0.0 | 1.0 | 0.1 | 0.0 | 1.00 | (empty) |
| black_pudding_raw | 19-113 | Black pudding, raw | 277 | 9.1 | 20.6 | 14.8 | 14.6 | 0.2 | (empty) | N | 1.00 | (empty) |
| chicken_liver_raw | 18-411 | Liver, chicken, raw | 92 | 17.7 | 2.3 | Tr | 0.0 | 0.0 | (empty) | 0.0 | 1.00 | (empty) |
| lamb_liver_raw | 18-413 | Liver, lamb, raw | 137 | 20.3 | 6.2 | Tr | 0.0 | 0.0 | (empty) | 0.0 | 1.00 | (empty) |
| turkey_thigh_raw | 18-348 | Turkey, dark meat, raw | 104 | 20.4 | 2.5 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| sea_bass_raw | 16-385 | Bass, sea, flesh only, raw | 168 | 20.0 | 9.8 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.63 | (empty) |
| coley_raw | 16-383 | Coley, flesh only, raw | 82 | 18.0 | 1.1 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.91 | (empty) |
| hake_raw | 16-070 | Hake, flesh only, raw | 92 | 18.0 | 2.2 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | N | (empty) |
| halibut_raw | 16-073 | Halibut, flesh only, raw | 103 | 21.5 | 1.9 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | N | (empty) |
| monkfish_raw | 16-092 | Monkfish, flesh only, raw | 66 | 15.7 | 0.4 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | N | (empty) |
| plaice_raw | 16-381 | Plaice, flesh only, raw | 76 | 16.4 | 1.2 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.72 | (empty) |
| pollock_raw | 16-378 | Pollock, Alaskan, flesh only, raw | 72 | 16.4 | 0.7 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| lemon_sole_raw | 16-379 | Lemon sole, flesh only, raw | 73 | 16.7 | 0.7 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.72 | (empty) |
| mackerel_raw | 16-393 | Mackerel, flesh only, raw | 233 | 18.0 | 17.9 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.62 | (empty) |
| smoked_mackerel | 16-414 | Mackerel, flesh only, smoked | 301 | 21.1 | 24.1 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.91 | (empty) |
| smoked_salmon | 16-412 | Salmon, smoked (cold-smoked) | 184 | 22.8 | 10.1 | 0.5 | 0.0 | 0.5 | 0.0 | 0.0 | 1.00 | (empty) |
| hot_smoked_salmon | 16-413 | Salmon, smoked (hot-smoked) | 186 | 25.4 | 8.8 | 1.3 | 0.0 | 1.3 | 0.0 | 0.0 | 0.96 | (empty) |
| trout_raw | 16-395 | Trout, rainbow, flesh only, raw | 127 | 19.9 | 5.3 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.70 | (empty) |
| tuna_steak_raw | 16-399 | Tuna, flesh only, raw | 107 | 25.2 | 0.7 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.76 | (empty) |
| tilapia_raw | 16-154 | Tilapia, raw | 85 | 17.8 | 1.5 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | 0.37 | (empty) |
| basa_raw | 16-382 | Pangasius, flesh only, raw | 74 | 14.9 | 1.6 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| whiting_raw | 16-159 | Whiting, flesh only, raw | 81 | 18.7 | 0.7 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | 0.39 | (empty) |
| anchovies_in_oil_drained | 16-448 | Anchovies, canned in oil, drained | 191 | 25.2 | 10.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.74 | (empty) |
| sardines_raw | 16-401 | Sardines, flesh only, raw | 134 | 19.8 | 6.1 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.47 | (empty) |
| sardines_in_brine_drained | 16-424 | Sardines, canned in brine, drained | 170 | 22.1 | 9.1 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.58 | (empty) |
| sardines_in_olive_oil_drained | 16-440 | Sardines, canned in olive oil, drained | 220 | 23.3 | 14.1 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.7 | (empty) |
| sardines_in_sunflower_oil_drained | 16-439 | Sardines, canned in sunflower oil, drained | 220 | 23.3 | 14.1 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.7 | (empty) |
| sardines_in_tomato_sauce | 16-422 | Sardines, canned in tomato sauce, whole contents | 175 | 18.5 | 10.8 | 0.9 | Tr | 0.9 | Tr | Tr | 1.00 | (empty) |
| mussels_raw | 16-497 | Mussels, raw | 74 | 12.1 | 1.8 | 2.5 | Tr | Tr | 0.0 | 0.0 | 0.32 | (empty) |
| mussels_cooked | 16-390 | Mussels, purchased cooked | 104 | 17.7 | 2.2 | 3.5 | Tr | Tr | 0.0 | 0.0 | 1.00 | (empty) |
| squid_raw | 16-263 | Squid, raw | 81 | 15.4 | 1.7 | 1.2 | Tr | Tr | (empty) | 0.0 | N | (empty) |
| crab_canned_drained | 16-452 | Crab, canned in brine, drained | 77 | 18.1 | 0.5 | Tr | Tr | Tr | 0.0 | 0.0 | 0.44 | (empty) |
| white_crab_meat_cooked | 16-392 | Crab, white meat, purchased cooked | 85 | 20.5 | 0.3 | Tr | Tr | Tr | 0.0 | 0.0 | 1.00 | (empty) |
| condensed_milk | 12-520 | Milk, condensed, whole, sweetened | 310 | 7.4 | 8.0 | 55.5 | 0.0 | 55.5 | 0.0 | 0.0 | 1.00 | (empty) |
| evaporated_milk | 12-522 | Milk, evaporated, whole | 166 | 8.4 | 9.4 | 12.7 | 0.0 | 12.7 | 0.0 | 0.0 | 1.00 | (empty) |
| light_evaporated_milk | 12-324 | Milk, evaporated, light | 107 | 7.8 | 4.1 | 10.3 | 0.0 | 10.3 | 0.0 | 0.0 | 1.00 | (empty) |
| soya_milk_unsweetened | 12-524 | Milk, soya, non-dairy alternative to milk, unsweetened, fortified | 26 | 2.4 | 1.6 | 0.5 | 0.0 | 0.2 | 0.5 | 0.2 | 1.00 | 0.99 |
| soya_milk_sweetened | 12-523 | Milk, soya, non-dairy alternative to milk, sweetened, fortified | 43 | 3.1 | 2.4 | 2.5 | 0.0 | 2.2 | 0.5 | 0.2 | 1.00 | 1.03 |
| camembert | 12-345 | Cheese, Camembert | 290 | 21.5 | 22.7 | Tr | 0.0 | Tr | 0.0 | 0.0 | 1.00 | (empty) |
| danish_blue | 12-354 | Cheese, Danish blue | 342 | 20.5 | 28.9 | Tr | 0.0 | Tr | 0.0 | 0.0 | 1.00 | (empty) |
| edam | 12-355 | Cheese, Edam | 341 | 26.7 | 26.0 | Tr | 0.0 | Tr | 0.0 | 0.0 | 1.00 | (empty) |
| emmental | 12-493 | Cheese, Emmental | 399 | 30.2 | 30.9 | Tr | 0.0 | Tr | 0.0 | 0.0 | 1.00 | (empty) |
| goats_cheese | 12-357 | Cheese, goats milk, full fat, soft, white rind | 320 | 21.1 | 25.8 | 1.0 | 0.0 | 1.0 | 0.0 | 0.0 | 1.00 | (empty) |
| gouda | 12-358 | Cheese, Gouda | 377 | 25.3 | 30.6 | Tr | 0.0 | Tr | 0.0 | 0.0 | 1.00 | (empty) |
| gruyere | 12-164 | Cheese, Gruyere | 409 | 27.2 | 33.3 | Tr | 0.0 | Tr | (empty) | 0.0 | 1 | (empty) |
| double_gloucester | 12-487 | Cheese, Double Gloucester | 413 | 24.4 | 35.0 | 0.1 | 0.0 | 0.1 | 0.0 | 0.0 | 1.00 | (empty) |
| lancashire | 12-488 | Cheese, Lancashire | 382 | 24.1 | 31.7 | 0.1 | 0.0 | 0.1 | 0.0 | 0.0 | 1.00 | (empty) |
| red_leicester | 12-485 | Cheese, Red Leicester | 403 | 25.0 | 33.6 | 0.1 | 0.0 | 0.1 | 0.0 | 0.0 | 1.00 | (empty) |
| stilton | 12-367 | Cheese, Stilton, blue | 410 | 23.7 | 35.0 | 0.1 | 0.0 | 0.1 | 0.0 | 0.0 | 1.00 | (empty) |
| wensleydale | 12-489 | Cheese, Wensleydale | 381 | 23.7 | 31.8 | 0.1 | 0.0 | 0.1 | 0.0 | 0.0 | 1.00 | (empty) |
| cheshire | 12-486 | Cheese, White Cheshire | 380 | 23.4 | 31.8 | 0.1 | 0.0 | 0.1 | 0.0 | 0.0 | 1.00 | (empty) |
| quark | 12-174 | Cheese, Quark | 74 | 14.6 | Tr | 4.0 | 0.0 | 4.0 | (empty) | 0.0 | 1 | (empty) |
| cream_cheese | 12-551 | Cheese, spreadable, full fat, soft, white | 252 | 5.3 | 24.4 | 3.0 | 0.0 | 3.0 | 0.0 | 0.0 | 1.00 | (empty) |
| light_cream_cheese | 12-538 | Cheese, spreadable, medium fat, soft, white | 153 | 9.8 | 11.2 | 3.5 | 0.0 | 3.5 | 0.0 | 0.0 | 1.00 | (empty) |
| low_fat_soft_cheese | 12-541 | Cheese, spreadable, soft white, low fat | 99 | 11.9 | 3.6 | 5.0 | 0.0 | 5.0 | 0.0 | 0.0 | 1.00 | (empty) |
| reduced_fat_cottage_cheese | 12-550 | Cheese, cottage, plain, reduced fat | 68 | 10.6 | 1.5 | 3.3 | 0.0 | 3.3 | 0.0 | 0.0 | 1.00 | (empty) |
| reduced_fat_cheddar | 12-548 | Cheese, Cheddar type, '30% less fat' | 314 | 27.9 | 22.1 | 0.8 | 0.7 | 0.1 | 0.0 | 0.0 | 1.00 | (empty) |
| half_fat_cheddar | 12-348 | Cheese, Cheddar type, half fat | 273 | 32.7 | 15.8 | Tr | 0.0 | Tr | 0.0 | 0.0 | 1.00 | (empty) |
| fat_free_yogurt | 12-533 | Yogurt, virtually fat free/diet, plain | 54 | 5.4 | 0.2 | 8.2 | 0.3 | 7.9 | 0.0 | 0.0 | 1.00 | 1.04 |
| fromage_frais_fat_free | 12-528 | Fromage frais, virtually fat free, natural | 49 | 7.7 | 0.1 | 4.6 | 0.2 | 4.4 | 0.0 | 0.0 | 1.00 | 1.03 |
| bulgur_wheat_raw | 11-904 | Wheat, bulgur, raw | 352 | 10.6 | 2.0 | 77.8 | 72.7 | 1.1 | 6.7 | 4.8 | 1.00 | (empty) |
| cornflour | 11-1045 | Flour, corn | 354 | 0.6 | 0.7 | 92.0 | 92.0 | Tr | N | 0.1 | 1.00 | (empty) |
| gram_flour | 11-896 | Flour, gram | 353 | 22.7 | 5.4 | 57.0 | 51.5 | 2.3 | 10.1 | 9.1 | 1.00 | (empty) |
| rice_flour | 11-021 | Flour, rice | 366 | 6.4 | 0.8 | 80.1 | 80.1 | N | (empty) | 2.0 | 1.00 | (empty) |
| rye_flour | 11-897 | Flour, rye | 319 | 7.3 | 1.6 | 73.5 | 72.0 | 1.5 | 14.1 | 11.8 | 1.00 | (empty) |
| strong_wholemeal_flour | 11-890 | Flour, wheat, wholemeal, bread/strong | 327 | 14.2 | 2.2 | 66.7 | 65.7 | 1.1 | 10.0 | 8.3 | 1.00 | (empty) |
| wholemeal_self_raising_flour | 11-891 | Flour, wheat, wholemeal, self raising | 359 | 10.8 | 1.9 | 69.3 | 68.2 | 1.1 | (empty) | (empty) | 1.00 | (empty) |
| arrowroot | 11-001 | Arrowroot | 355 | 0.4 | 0.1 | 94.0 | 94.0 | Tr | (empty) | 0.1 | 1.00 | (empty) |
| custard_powder | 11-1138 | Custard powder | 354 | 0.6 | 0.7 | 92.0 | 92.0 | Tr | N | 0.1 | 1.00 | (empty) |
| cornmeal | 11-011 | Cornmeal, sifted | 368 | 9.4 | 3.3 | 73.1 | N | N | (empty) | 2.2 | 1.00 | (empty) |
| buckwheat_raw | 11-006 | Buckwheat, groats | 364 | 8.1 | 1.5 | 84.9 | 84.5 | 0.4 | (empty) | 2.1 | 1.00 | (empty) |
| wheat_bran | 11-906 | Bran, wheat | 186 | 14.8 | 5.5 | 20.6 | 18.3 | 2.3 | 41.3 | 33.0 | 1.00 | (empty) |
| wheatgerm | 11-907 | Wheatgerm | 352 | 27.3 | 8.4 | 44.7 | 28.7 | 16.0 | 13.9 | 11.6 | 1.00 | (empty) |
| brown_basmati_rice_raw | 11-866 | Rice, brown, basmati, raw | 355 | 8.9 | 3.1 | 77.6 | 76.8 | 0.8 | 3.3 | 2.2 | 1.00 | (empty) |
| easy_cook_rice_raw | 11-863 | Rice, white, long grain, easy cook, raw | 347 | 7.0 | 1.1 | 82.3 | 82.3 | Tr | 1.7 | 1.1 | 1.00 | (empty) |
| pudding_rice_raw | 11-865 | Rice, white, pudding, raw | 352 | 5.6 | 0.9 | 85.6 | 85.4 | 0.2 | 1.0 | 0.8 | 1.00 | (empty) |
| wild_rice_raw | 11-872 | Rice, wild, raw | 343 | 12.2 | 1.1 | 75.8 | 75.7 | 0.1 | 4.3 | 3.0 | 1.00 | (empty) |
| fresh_pasta_raw | 11-726 | Pasta, egg, fresh, raw | 282 | 10.6 | 2.9 | 57.0 | 54.9 | 2.1 | 3.3 | 3.4 | 1.00 | (empty) |
| egg_pasta_dried | 11-715 | Pasta, egg, white, dried, raw | 365 | 12.9 | 3.6 | 74.8 | 72.7 | 2.1 | 3.9 | 3.7 | 1.00 | (empty) |
| white_bread | 11-1145 | Bread, white, average | 236 | 8.7 | 2.1 | 48.7 | 45.8 | 3.0 | 2.9 | 2.1 | 1.00 | (empty) |
| wholemeal_bread | 11-981 | Bread, wholemeal, average | 217 | 9.4 | 2.5 | 42.0 | 39.3 | 2.8 | 7.0 | 5.0 | 1.00 | (empty) |
| brown_bread | 11-971 | Bread, brown, average | 207 | 7.9 | 2.0 | 42.1 | 38.7 | 3.4 | 5.0 | 3.5 | 1.00 | (empty) |
| seeded_bread | 11-947 | Bread, seeded | 270 | 9.9 | 7.4 | 43.8 | 40.0 | 3.8 | 6.2 | N | 1.00 | (empty) |
| ciabatta | 11-969 | Bread, ciabatta | 271 | 10.2 | 3.9 | 52.0 | 48.9 | 3.1 | 3.3 | 2.3 | 1.00 | (empty) |
| pitta_bread | 11-974 | Bread, pitta, white | 255 | 9.1 | 1.3 | 55.1 | 52.2 | 3.0 | 2.3 | 2.4 | 1.00 | (empty) |
| baguette | 11-978 | Bread, white, French stick | 263 | 9.0 | 1.9 | 56.1 | 53.3 | 2.8 | 3.3 | 2.4 | 1.00 | (empty) |
| white_bread_roll | 11-1006 | Bread rolls, white, soft | 254 | 9.3 | 2.6 | 51.5 | 48.8 | 2.6 | 2.6 | 2.0 | 1.00 | (empty) |
| naan | 11-973 | Bread, naan, retail | 285 | 7.8 | 7.3 | 50.2 | 47.0 | 3.1 | 2.9 | 2.0 | 1.00 | (empty) |
| chapati | 11-459 | Chapatis, made without fat | 202 | 7.3 | 1.0 | 43.7 | 42.1 | 1.6 | (empty) | N | 1.00 | (empty) |
| black_eyed_beans_dried | 13-062 | Beans, blackeye, whole, dried, raw | 311 | 23.5 | 1.6 | 54.1 | 47.5 | 2.9 | (empty) | 8.2 | 1.00 | (empty) |
| black_eyed_beans_boiled | 13-063 | Beans, blackeye, whole, dried, boiled in unsalted water | 116 | 8.8 | 0.7 | 19.9 | 18.0 | 1.1 | N | 3.5 | 1.00 | (empty) |
| pinto_beans_dried | 13-106 | Beans, pinto, dried, raw | 327 | 21.1 | 1.6 | 57.1 | N | N | (empty) | N | 1.00 | (empty) |
| pinto_beans_boiled | 13-107 | Beans, pinto, dried, boiled in unsalted water | 137 | 8.9 | 0.7 | 23.9 | N | N | (empty) | N | 1.00 | (empty) |
| mung_beans_dried | 13-096 | Beans, mung, whole, dried, raw | 279 | 23.9 | 1.1 | 46.3 | 40.9 | 1.5 | (empty) | 10.0 | 1.00 | (empty) |
| aduki_beans_dried | 13-041 | Beans, aduki, whole, dried, raw | 272 | 19.9 | 0.5 | 50.1 | 44.7 | 1.0 | (empty) | 11.1 | 1.00 | (empty) |
| soya_beans_dried | 13-115 | Beans, soya, dried, raw | 370 | 35.9 | 18.6 | 15.8 | 4.8 | 5.5 | N | 15.7 | 1.00 | (empty) |
| broad_beans_raw | 13-064 | Beans, broad, whole, raw | 59 | 5.7 | 1.0 | 7.2 | 5.4 | 1.3 | (empty) | 6.1 | 0.23 | (empty) |
| runner_beans_raw | 13-112 | Beans, runner, raw | 22 | 1.6 | 0.4 | 3.2 | 0.4 | 2.8 | N | 2.0 | 0.86 | (empty) |
| baked_beans | 13-532 | Baked beans, canned in tomato sauce | 81 | 5.0 | 0.5 | 15.0 | 10.2 | 4.8 | 4.9 | 3.8 | 1.00 | (empty) |
| houmous | 13-556 | Houmous | 307 | 6.8 | 26.7 | 10.5 | 9.3 | 0.6 | 4.9 | N | 1.00 | (empty) |
| tempeh | 13-118 | Tempeh | 166 | 20.7 | 6.4 | 6.4 | 4.6 | 0.9 | (empty) | 4.3 | 1.00 | (empty) |
| beansprouts | 13-426 | Beansprouts, mung, raw | 31 | 2.9 | 0.5 | 4.0 | 1.8 | 2.2 | N | 1.5 | 1.00 | (empty) |
| mangetout_raw | 13-122 | Peas, mange-tout, raw | 32 | 3.6 | 0.2 | 4.2 | 0.8 | 3.4 | N | 2.3 | 0.92 | (empty) |
| sugar_snap_peas_raw | 13-143 | Peas, sugar-snap, raw | 34 | 3.4 | 0.2 | 5.0 | 1.3 | 3.7 | (empty) | 1.5 | 0.93 | (empty) |
| mushy_peas | 13-563 | Peas, mushy, canned, re-heated | 81 | 5.8 | 0.7 | 13.8 | 10.7 | 1.7 | 3.1 | 1.8 | 1.00 | (empty) |
| quorn_pieces | 13-574 | Quorn, pieces, as purchased | 73 | 14.0 | 1.4 | 1.1 | 0.7 | 0.4 | 8.3 | N | 1.00 | (empty) |
| asparagus_raw | 13-157 | Asparagus, raw | 25 | 2.9 | 0.6 | 2.0 | 0.1 | 1.9 | N | 1.7 | 0.75 | (empty) |
| beetroot_raw | 13-164 | Beetroot, raw | 36 | 1.7 | 0.1 | 7.6 | 0.6 | 7.0 | (empty) | 1.9 | 0.80 | (empty) |
| pickled_beetroot | 13-166 | Beetroot, pickled, drained | 28 | 1.2 | 0.2 | 5.6 | Tr | 5.6 | N | 1.7 | 0.65 | (empty) |
| brussels_sprouts_raw | 13-177 | Brussels sprouts, raw | 42 | 3.5 | 1.4 | 4.1 | 0.8 | 3.1 | N | 4.1 | 0.69 | (empty) |
| chinese_leaf_raw | 13-187 | Cabbage, Chinese, raw | 12 | 1.0 | 0.2 | 1.4 | Tr | 1.4 | (empty) | 1.2 | 0.52 | (empty) |
| green_cabbage_raw | 13-510 | Cabbage, green, raw | 27 | 2.4 | 0.2 | 4.1 | 0.0 | 4.1 | 4.1 | 2.7 | 0.87 | (empty) |
| red_cabbage_raw | 13-190 | Cabbage, red, raw | 21 | 1.1 | 0.3 | 3.7 | 0.1 | 3.3 | 2.9 | 2.5 | 0.91 | (empty) |
| white_cabbage_raw | 13-509 | Cabbage, white, raw | 24 | 1.2 | 0.1 | 4.8 | 0.0 | 4.8 | 3.0 | 2.0 | 0.90 | (empty) |
| celeriac_raw | 13-219 | Celeriac, raw | 18 | 1.2 | 0.4 | 2.3 | 0.5 | 1.8 | (empty) | 3.7 | 0.60 | (empty) |
| chard_raw | 13-223 | Chard, Swiss, raw | 19 | 1.8 | 0.2 | 2.9 | 2.3 | 0.6 | (empty) | N | 0.88 | (empty) |
| fennel_raw | 13-241 | Fennel, Florence, raw | 12 | 0.9 | 0.2 | 1.8 | 0.1 | 1.7 | N | 2.4 | 0.80 | (empty) |
| gherkins | 13-246 | Gherkins, pickled, drained | 14 | 0.9 | 0.1 | 2.6 | 0.2 | 2.4 | 1.5 | 1.2 | 0.67 | (empty) |
| okra_raw | 13-300 | Okra, raw | 31 | 2.8 | 1.0 | 3.0 | 0.5 | 2.5 | N | 4.0 | 0.74 | (empty) |
| oyster_mushroom_raw | 13-293 | Mushrooms, oyster, raw | 8 | 1.6 | 0.2 | Tr | Tr | Tr | (empty) | N | 0.70 | (empty) |
| pumpkin_raw | 13-326 | Pumpkin, flesh only, raw | 13 | 0.7 | 0.2 | 2.2 | 0.3 | 1.7 | (empty) | 1.0 | 0.67 | (empty) |
| radish_raw | 13-656 | Radish, red, flesh and skin, raw | 12 | 0.7 | 0.4 | 1.4 | Tr | 1.4 | 1.1 | 0.9 | 0.96 | (empty) |
| mooli_raw | 13-331 | Radish, white/mooli, raw | 15 | 0.8 | 0.1 | 2.9 | Tr | 2.9 | (empty) | N | 0.87 | (empty) |
| shallot_raw | 13-342 | Shallots, raw | 20 | 1.5 | 0.2 | 3.3 | Tr | 3.3 | (empty) | 1.4 | 0.72 | (empty) |
| spring_greens_raw | 13-348 | Spring greens, raw | 33 | 3.0 | 1.0 | 3.1 | 0.4 | 2.7 | (empty) | 3.4 | 0.84 | (empty) |
| swede_raw | 13-359 | Swede, flesh only, raw | 24 | 0.7 | 0.3 | 5.0 | 0.1 | 4.9 | (empty) | 1.9 | 0.73 | (empty) |
| sweetcorn_kernels_raw | 13-622 | Sweetcorn, kernels, raw | 60 | 3.4 | 1.8 | 8.1 | 5.9 | 2.0 | N | 1.5 | 1.00 | (empty) |
| turnip_raw | 13-389 | Turnip, flesh only, raw | 23 | 0.9 | 0.3 | 4.7 | 0.2 | 4.5 | (empty) | 2.4 | 0.75 | (empty) |
| marrow_raw | 13-274 | Marrow, raw | 12 | 0.5 | 0.2 | 2.2 | 0.1 | 2.1 | (empty) | 0.5 | 0.54 | (empty) |
| plantain_raw | 13-323 | Plantain, green flesh, raw | 117 | 1.1 | 0.3 | 29.4 | 23.7 | 5.7 | (empty) | 1.3 | 0.65 | (empty) |
| pickled_onions | 13-309 | Onions, pickled, drained | 24 | 0.9 | 0.2 | 4.9 | Tr | 3.5 | 1.6 | 1.2 | 0.58 | (empty) |
| green_olives | 14-340 | Olives, green, in brine, drained, flesh and skin | 103 | 0.9 | 11.0 | Tr | 0.0 | Tr | N | 2.9 | 1.00 | (empty) |
| dried_apricots | 14-031 | Apricots, dried | 188 | 4.8 | 0.7 | 43.4 | 0.0 | 43.4 | (empty) | 7.7 | 1.00 | (empty) |
| ready_to_eat_apricots | 14-392 | Apricots, ready-to-eat, semi-dried | 161 | 2.2 | 0.5 | 39.4 | 0 | 39.4 | 5.3 | 6.3 | 1 | (empty) |
| apricot_raw | 14-025 | Apricots, raw, flesh and skin | 31 | 0.9 | 0.1 | 7.2 | 0.0 | 7.2 | N | 1.7 | 1.00 | (empty) |
| blackberries | 14-388 | Blackberries, raw | 27 | 1.1 | 0.2 | 5.6 | 0 | 5.6 | 3.4 | 3.1 | 1 | (empty) |
| cherries | 14-382 | Cherries, flesh and skin, raw | 63.15 | 1.2 | 0.4 | 14.6 | 0 | 14.6 | 1.9 | 0.9 | 1 | (empty) |
| glace_cherries | 14-335 | Cherries, glace | 294 | 0.4 | Tr | 78.1 | Tr | N | N | 0.9 | 1.00 | (empty) |
| currants | 14-074 | Currants | 267 | 2.3 | 0.4 | 67.8 | 0.0 | 67.8 | (empty) | 1.9 | 1.00 | (empty) |
| dried_dates | 14-394 | Dates, dried, flesh and skin | 235 | 2.4 | 0.6 | 58.7 | 0.7 | 58 | 7.5 | 4 | 1 | (empty) |
| mixed_dried_fruit | 14-087 | Dried mixed fruit | 268 | 2.3 | 0.4 | 68.1 | 0.0 | 68.1 | N | 2.2 | 1.00 | (empty) |
| dried_figs | 14-092 | Figs, whole fruit, dried | 227 | 3.6 | 1.6 | 52.9 | 0.0 | 52.9 | (empty) | 7.5 | 1.00 | (empty) |
| fig_raw | 14-091 | Figs, whole green fruit, raw | 43 | 1.3 | 0.3 | 9.5 | 0.0 | 9.5 | (empty) | 1.5 | 0.98 | (empty) |
| grapefruit | 14-384 | Grapefruit, flesh only, raw | 34.077 | 0.888 | 0.5 | 6.94 | 0 | 6.94 | 0.9 | 1.3 | 1 | (empty) |
| grapes | 14-350 | Grapes, average | 65 | 0.7 | 0.2 | 16.1 | 0.0 | 16.1 | 1.3 | 0.7 | 1.00 | (empty) |
| kiwi | 14-371 | Kiwi fruit, flesh only, raw | 44 | 0.8 | 0.9 | 8.6 | 0.3 | 8.3 | 2.7 | 1.9 | 1 | (empty) |
| nectarine | 14-380 | Nectarines, flesh and skin, raw | 43 | 1 | 0.3 | 9.8 | 0 | 9.8 | 1.3 | 1.2 | 1 | (empty) |
| peach | 14-299 | Peaches, raw, flesh and skin | 33 | 1.0 | 0.1 | 7.6 | 0.0 | 7.6 | N | 1.5 | 1.00 | (empty) |
| pear | 14-321 | Pears, raw, flesh and skin | 43 | 0.3 | 0.1 | 10.9 | 0.0 | 10.9 | 2.7 | 1.6 | 0.85 | (empty) |
| pineapple | 14-376 | Pineapple, flesh only, raw | 45 | 0.5 | 0.1 | 11.4 | 0 | 11.4 | 1.2 | 1.2 | 1 | (empty) |
| pineapple_canned_in_juice | 14-211 | Pineapple, canned in juice, whole contents | 47 | 0.3 | Tr | 12.2 | 0.0 | 12.2 | N | 0.5 | 1.00 | (empty) |
| plum | 14-372 | Plums, dessert, flesh and skin, raw | 41 | 0.6 | 0.3 | 9.7 | 0 | 9.7 | 1.3 | 1.6 | 1 | (empty) |
| pomegranate | 14-226 | Pomegranate, flesh and pips | 51 | 1.3 | 0.2 | 11.8 | 0.0 | 11.8 | N | 3.4 | 1.00 | (empty) |
| prunes | 14-391 | Prunes, ready-to-eat, semi-dried | 149 | 2.3 | 0.3 | 36.5 | 0 | 36.5 | 5.2 | 5.7 | 1 | (empty) |
| rhubarb | 14-252 | Rhubarb, stems only, raw | 7 | 0.9 | 0.1 | 0.8 | 0.0 | 0.8 | (empty) | 1.4 | 0.87 | (empty) |
| mixed_peel | 14-338 | Peel, mixed | 287 | 0.3 | 0.9 | 74.1 | 22.9 | 51.2 | 4.5 | 4.8 | 1.00 | (empty) |
| passion_fruit | 14-178 | Passion fruit, flesh and pips | 36 | 2.6 | 0.4 | 5.8 | 0.0 | 5.8 | N | 3.3 | 1.00 | (empty) |
| easy_peeler | 14-326 | Citrus fruit, soft/easy peelers, flesh only | 41 | 0.7 | 0.2 | 9.6 | 0.0 | 9.6 | 1.5 | 1.2 | 0.78 | (empty) |
| desiccated_coconut | 14-873 | Coconut, desiccated | 604 | 5.6 | 62.0 | 6.4 | 0.0 | 6.4 | N | 13.7 | 1.00 | (empty) |
| orange_juice | 14-329 | Orange juice, chilled | 36 | 0.9 | Tr | 8.6 | 0.0 | 8.6 | Tr | 0.2 | 1.00 | (empty) |
| apple_juice | 14-331 | Apple juice, clear, ambient and chilled | 37 | 0.1 | Tr | 9.7 | 0.0 | 9.7 | Tr | Tr | 1.00 | (empty) |
| pineapple_juice | 14-286 | Pineapple juice, unsweetened | 41 | 0.3 | 0.1 | 10.5 | 0.0 | 10.5 | Tr | Tr | 1.00 | (empty) |
| brazil_nuts | 14-871 | Brazil nuts, kernel only | 683 | 14.3 | 68.2 | 3.1 | 0.7 | 2.4 | N | 4.3 | 1.00 | (empty) |
| hazelnuts | 14-874 | Hazelnuts, kernel only | 650 | 14.1 | 63.5 | 6.0 | 2.0 | 4.0 | 6.9 | 6.5 | 1.00 | (empty) |
| mixed_nuts | 14-880 | Nuts, mixed | 581 | 23.8 | 49.1 | 11.6 | 6.0 | 5.6 | N | 6.2 | 1.00 | (empty) |
| pecans | 14-837 | Pecan nuts, kernel only | 689 | 9.2 | 70.1 | 5.8 | 1.5 | 4.3 | N | 4.7 | 1.00 | (empty) |
| pine_nuts | 14-839 | Pine nuts, kernel only | 688 | 14.0 | 68.6 | 4.0 | 0.1 | 3.9 | N | 1.9 | 1.00 | (empty) |
| pumpkin_seeds | 14-842 | Pumpkin seeds | 565 | 24.4 | 45.6 | 15.2 | 14.1 | 1.1 | N | 5.3 | 1.00 | (empty) |
| sesame_seeds | 14-844 | Sesame seeds | 598 | 18.2 | 58.0 | 0.9 | 0.5 | 0.4 | N | 7.9 | 1.00 | (empty) |
| sunflower_seeds | 14-845 | Sunflower seeds | 576 | 19.8 | 47.5 | 18.6 | 16.3 | 1.7 | N | 6.0 | 1.00 | (empty) |
| walnuts | 14-879 | Walnuts, kernel only | 688 | 14.7 | 68.5 | 3.3 | 0.7 | 2.6 | N | 3.5 | 1.00 | (empty) |
| pistachios | 14-840 | Pistachio nuts, kernel only, roasted and salted | 601 | 17.9 | 55.4 | 8.2 | 2.5 | 5.7 | 7.4 | 6.1 | 1.00 | (empty) |
| spreadable_butter | 17-655 | Butter, spreadable (75-80% fat) | 715 | 0.4 | 79.1 | 0.5 | 0.0 | 0.5 | 0.0 | 0.0 | 1.00 | (empty) |
| corn_oil | 17-033 | Oil, corn | 899 | Tr | 99.9 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| grapeseed_oil | 17-036 | Oil, grapeseed | 899 | Tr | 99.9 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| groundnut_oil | 17-040 | Oil, peanut (groundnut) | 899 | Tr | 99.9 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| walnut_oil | 17-047 | Oil, walnut | 899 | Tr | 99.9 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| lard | 17-010 | Lard | 891 | Tr | 99.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| suet | 17-011 | Suet, shredded | 826 | Tr | 86.7 | 12.1 | 11.9 | 0.2 | N | 0.5 | 1.00 | (empty) |
| vegetable_suet | 17-759 | Suet, vegetable, reduced fat | 718 | 2.5 | 65.7 | 31.1 | 29.7 | 1.4 | 1.3 | N | 1.00 | (empty) |
| beef_dripping | 17-487 | Dripping, beef | 891 | Tr | 99.0 | Tr | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| baking_margarine | 12-500 | Baking fat and margarine (75-90% fat), hard block | 688 | Tr | 76.4 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| golden_syrup | 17-065 | Syrup, golden | 298 | 0.3 | 0.0 | 79.0 | 0.0 | 79.0 | 0.0 | 0.0 | 1.00 | (empty) |
| black_treacle | 17-826 | Treacle, black | 257 | 1.2 | 0.0 | 67.2 | 0.0 | 66.8 | Tr | Tr | 1.00 | (empty) |
| molasses | 17-059 | Molasses | 266 | 0.0 | 0.1 | 68.8 | 0.0 | 59.4 | (empty) | Tr | 1.00 | (empty) |
| lemon_curd | 17-762 | Lemon curd | 266 | 0.6 | 4.9 | 58.4 | 5.9 | 52.5 | N | 0.2 | 1.00 | (empty) |
| mincemeat | 17-765 | Mincemeat | 274 | 0.6 | 4.3 | 62.1 | Tr | 62.1 | N | 1.3 | 1.00 | (empty) |
| chocolate_spread | 17-659 | Chocolate spread | 575 | 3.3 | 37.7 | 59.4 | Tr | 59.4 | 2.0 | 1.0 | 1.00 | (empty) |
| mango_chutney | 17-343 | Chutney, mango, sweet | 189 | 0.7 | 0.1 | 48.3 | 2.6 | 45.7 | N | N | 1.00 | (empty) |
| dark_chocolate | 17-491 | Chocolate, plain | 510 | 5.0 | 28.0 | 63.5 | 0.9 | 62.6 | N | 2.5 | 1.00 | (empty) |
| milk_chocolate | 17-648 | Chocolate, milk | 519 | 7.3 | 31.1 | 56.0 | Tr | 56.0 | 2.3 | 1.3 | 1.00 | (empty) |
| white_chocolate | 17-091 | Chocolate, white | 529 | 8.0 | 30.9 | 58.3 | Tr | 58.3 | N | N | 1.00 | (empty) |
| chilli_sauce | 17-719 | Chilli sauce | 40 | 1.3 | 0.8 | 7.3 | 0.4 | 6.9 | 2.2 | 1.1 | 1.00 | (empty) |
| curry_paste | 17-720 | Curry paste | 253 | 4.7 | 21.3 | 11.3 | 4.3 | 7.0 | 6.8 | N | 1.00 | (empty) |
| green_pesto | 17-622 | Pesto, green | 420 | 5.6 | 42.5 | 3.9 | 1.6 | 2.3 | N | 1.1 | 1.00 | (empty) |
| red_pesto | 17-623 | Pesto, red | 317 | 5.0 | 30.6 | 5.9 | 0.7 | 5.2 | 3.3 | N | 1.00 | (empty) |
| barbecue_sauce | 17-705 | Barbecue sauce | 140 | 1.0 | 0.1 | 36.1 | 6.2 | 29.9 | 1.2 | 0.5 | 1.00 | (empty) |
| brown_sauce | 17-706 | Brown fruity sauce | 98 | 1.2 | 0.1 | 22.2 | 2.6 | 19.6 | N | 0.7 | 1.00 | (empty) |
| horseradish_sauce | 17-314 | Horseradish sauce | 153 | 2.5 | 8.4 | 17.9 | 3.0 | 15.0 | 2.5 | 2.5 | 1.00 | (empty) |
| mint_sauce | 17-707 | Mint sauce | 101 | 1.6 | Tr | 21.5 | 0.0 | 21.5 | N | N | 1.00 | (empty) |
| tartare_sauce | 17-722 | Tartare sauce | 299 | 1.3 | 24.6 | 17.9 | 1.7 | 16.2 | 0.6 | Tr | 1.00 | (empty) |
| salad_cream | 17-703 | Salad cream | 326 | 1.5 | 26.7 | 21.2 | 4.5 | 16.7 | 0.5 | N | 1.00 | (empty) |
| reduced_fat_mayonnaise | 17-679 | Mayonnaise, reduced fat | 288 | 1.0 | 28.1 | 8.2 | 3.6 | 4.6 | 0.0 | 0.0 | 1.00 | (empty) |
| french_dressing | 17-701 | Dressing, French | 335 | 0.3 | 32.2 | 11.7 | 5.0 | 6.7 | 0.5 | N | 1.00 | (empty) |
| piccalilli | 17-702 | Piccalilli | 84 | 1.0 | 0.5 | 17.6 | 2.8 | 14.8 | N | 1.0 | 1.00 | (empty) |
| gravy_granules | 17-724 | Gravy instant granules | 407 | 4.4 | 16.1 | 65.2 | N | 5.3 | 1.6 | N | 1.00 | (empty) |
| stock_pot | 17-680 | Stock gel | 163 | 6.7 | 3.6 | 27.8 | 22.1 | 5.7 | 1.8 | N | 1.00 | (empty) |
| yeast_extract | 17-517 | Yeast extract | 180 | 40.7 | 0.4 | 3.5 | 1.9 | 1.6 | 0.0 | 0.0 | 1.00 | (empty) |
| dried_yeast | 17-379 | Yeast, dried | 169 | 35.6 | 1.5 | 3.5 | 3.5 | Tr | N | N | 1.00 | (empty) |
| gelatine | 17-360 | Gelatine | 338 | 84.4 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | 1.00 | (empty) |
| mustard_powder | 17-362 | Mustard powder | 452 | 28.9 | 28.7 | 20.7 | N | N | N | N | 1.00 | (empty) |
| cream_of_tartar | 17-358 | Cream of tartar | 239 | 0.0 | 0.0 | 0.0 | 0.0 | 0.0 | (empty) | 0.0 | 1.00 | (empty) |
| fresh_sage | 13-853 | Sage, fresh | 119 | 3.9 | 4.6 | 15.6 | N | N | (empty) | N | 1.00 | (empty) |
| fresh_tarragon | 13-857 | Tarragon, fresh | 49 | 3.4 | 1.1 | 6.3 | N | N | (empty) | N | 1.00 | (empty) |
| fresh_oregano | 13-891 | Oregano, fresh | N | 1.8 | 0.9 | N | N | 0.8 | 8.6 | N | 1.00 | (empty) |
| curry_leaves | 13-821 | Curry leaves, fresh | 97 | 7.9 | 1.3 | 13.3 | N | N | (empty) | N | 0.83 | (empty) |
| dried_mint | 13-837 | Mint, dried | 279 | 24.8 | 4.6 | 34.6 | N | N | (empty) | N | 1.00 | (empty) |
| chinese_five_spice | 13-813 | Chinese 5 spice | N | 9.5 | 8.7 | N | N | N | N | N | 1.00 | (empty) |
| tamarind_pulp | 13-856 | Tamarind pulp, flesh only | 273 | 3.2 | 0.3 | 64.5 | Tr | 64.5 | (empty) | N | 1.00 | (empty) |

## FoodData Central foods

Foods CoFID has no row or no figures for. Per 100 g, as the download has them; (none) is a figure the download does not give, which is not a zero. Energy is the download's own: SR Legacy's, or Foundation Foods' by specific Atwater factors. Carbohydrate is by difference (the fibre is in it); the app takes the fibre out and applies no CoFID factor (nutrition/SOURCES.md).

| id | FDC id | dataset | FDC food | kcal | energy is | protein_g | fat_g | carbohydrate_by_difference_g | fibre_total_dietary_g | fibre is |
|---|---|---|---|---|---|---|---|---|---|---|
| passata | 2685582 | foundation | Tomato, puree, canned | 34.76031875 | Energy (Atwater Specific Factors) | 1.578125 | 0.265 | 8.036875 | 1.971 | Fiber, total dietary |
| black_beans_canned_drained | 2644285 | foundation | Beans, black, canned, sodium added, drained and rinsed | 115.28233 | Energy (Atwater Specific Factors) | 6.9125 | 1.273 | 19.8135 | 6.688 | Total dietary fiber (AOAC 2011.25) |
| black_beans_dried | 173734 | sr_legacy | Beans, black, mature seeds, raw | 341 | Energy | 21.6 | 1.42 | 62.36 | 15.5 | Fiber, total dietary |
| black_beans_boiled | 173735 | sr_legacy | Beans, black, mature seeds, cooked, boiled, without salt | 132 | Energy | 8.86 | 0.54 | 23.71 | 8.7 | Fiber, total dietary |
| pinto_beans_canned_drained | 2644292 | foundation | Beans, pinto, canned, sodium added, drained and rinsed | 113.59675 | Energy (Atwater Specific Factors) | 6.69375 | 1.266 | 19.60025 | 7.088 | Total dietary fiber (AOAC 2011.25) |
| soured_cream | 171257 | sr_legacy | Cream, sour, cultured | 198 | Energy | 2.44 | 19.35 | 4.63 | 0 | Fiber, total dietary |
| reduced_fat_soured_cream | 171256 | sr_legacy | Cream, sour, reduced fat, cultured | 135 | Energy | 2.94 | 12 | 4.26 | 0 | Fiber, total dietary |
| fish_sauce | 174531 | sr_legacy | Sauce, fish, ready-to-serve | 35 | Energy | 5.06 | 0.01 | 3.64 | 0 | Fiber, total dietary |
| oyster_sauce | 174529 | sr_legacy | Sauce, oyster, ready-to-serve | 51 | Energy | 1.35 | 0.25 | 10.92 | 0.3 | Fiber, total dietary |
| hoisin_sauce | 172886 | sr_legacy | Sauce, hoisin, ready-to-serve | 220 | Energy | 3.31 | 3.39 | 44.08 | 2.8 | Fiber, total dietary |
| sriracha | 171186 | sr_legacy | Sauce, hot chile, sriracha | 93 | Energy | 1.93 | 0.93 | 19.16 | 2.2 | Fiber, total dietary |
| balsamic_vinegar | 172241 | sr_legacy | Vinegar, balsamic | 88 | Energy | 0.49 | 0 | 17.03 | (none) | (none) |
| maple_syrup | 169661 | sr_legacy | Syrups, maple | 260 | Energy | 0.04 | 0.06 | 67.04 | 0 | Fiber, total dietary |
| avocado_oil | 173573 | sr_legacy | Oil, avocado | 884 | Energy | 0 | 100 | 0 | 0 | Fiber, total dietary |
| vegetable_stock | 171583 | sr_legacy | Soup, vegetable broth, ready to serve | 5 | Energy | 0.24 | 0.07 | 0.93 | 0 | Fiber, total dietary |
| beef_stock | 171538 | sr_legacy | Soup, beef broth or bouillon canned, ready-to-serve | 7 | Energy | 1.14 | 0.22 | 0.04 | 0 | Fiber, total dietary |
| sun_dried_tomatoes | 168567 | sr_legacy | Tomatoes, sun-dried | 258 | Energy | 14.11 | 2.97 | 55.76 | 12.3 | Fiber, total dietary |
| sun_dried_tomatoes_in_oil | 169384 | sr_legacy | Tomatoes, sun-dried, packed in oil, drained | 213 | Energy | 5.06 | 14.08 | 23.33 | 5.8 | Fiber, total dietary |
| miso | 172442 | sr_legacy | Miso | 198 | Energy | 12.79 | 6.01 | 25.37 | 5.4 | Fiber, total dietary |
| heavy_cream | 170859 | sr_legacy | Cream, fluid, heavy whipping | 340 | Energy | 2.84 | 36.08 | 2.84 | 0 | Fiber, total dietary |
| spice_allspice | 171315 | sr_legacy | Spices, allspice, ground | 263 | Energy | 6.09 | 8.69 | 72.12 | 21.6 | Fiber, total dietary |
| spice_basil | 171317 | sr_legacy | Spices, basil, dried | 233 | Energy | 22.98 | 4.07 | 47.75 | 37.7 | Fiber, total dietary |
| spice_caraway_seed | 170918 | sr_legacy | Spices, caraway seed | 333 | Energy | 19.77 | 14.59 | 49.9 | 38 | Fiber, total dietary |
| spice_cardamom | 170919 | sr_legacy | Spices, cardamom | 311 | Energy | 10.76 | 6.7 | 68.47 | 28 | Fiber, total dietary |
| spice_celery_seed | 170920 | sr_legacy | Spices, celery seed | 392 | Energy | 18.07 | 25.27 | 41.35 | 11.8 | Fiber, total dietary |
| spice_chilli_powder | 171319 | sr_legacy | Spices, chili powder | 282 | Energy | 13.46 | 14.28 | 49.7 | 34.8 | Fiber, total dietary |
| spice_cinnamon | 171320 | sr_legacy | Spices, cinnamon, ground | 247 | Energy | 3.99 | 1.24 | 80.59 | 53.1 | Fiber, total dietary |
| spice_cloves | 171321 | sr_legacy | Spices, cloves, ground | 274 | Energy | 5.97 | 13 | 65.53 | 33.9 | Fiber, total dietary |
| spice_coriander_leaf | 170921 | sr_legacy | Spices, coriander leaf, dried | 279 | Energy | 21.93 | 4.78 | 52.1 | 10.4 | Fiber, total dietary |
| spice_coriander_seed | 170922 | sr_legacy | Spices, coriander seed | 298 | Energy | 12.37 | 17.77 | 54.99 | 41.9 | Fiber, total dietary |
| spice_cumin | 170923 | sr_legacy | Spices, cumin seed | 375 | Energy | 17.81 | 22.27 | 44.24 | 10.5 | Fiber, total dietary |
| spice_dill | 171322 | sr_legacy | Spices, dill weed, dried | 253 | Energy | 19.96 | 4.36 | 55.82 | 13.6 | Fiber, total dietary |
| spice_fennel_seed | 171323 | sr_legacy | Spices, fennel seed | 345 | Energy | 15.8 | 14.87 | 52.29 | 39.8 | Fiber, total dietary |
| spice_fenugreek_seed | 171324 | sr_legacy | Spices, fenugreek seed | 323 | Energy | 23 | 6.41 | 58.35 | 24.6 | Fiber, total dietary |
| spice_mace | 170927 | sr_legacy | Spices, mace, ground | 475 | Energy | 6.71 | 32.38 | 50.5 | 20.2 | Fiber, total dietary |
| spice_marjoram | 170928 | sr_legacy | Spices, marjoram, dried | 271 | Energy | 12.66 | 7.04 | 60.56 | 40.3 | Fiber, total dietary |
| spice_mustard_seed | 170929 | sr_legacy | Spices, mustard seed, ground | 508 | Energy | 26.08 | 36.24 | 28.09 | 12.2 | Fiber, total dietary |
| spice_nutmeg | 171326 | sr_legacy | Spices, nutmeg, ground | 525 | Energy | 5.84 | 36.31 | 49.29 | 20.8 | Fiber, total dietary |
| spice_onion_powder | 171327 | sr_legacy | Spices, onion powder | 341 | Energy | 10.41 | 1.04 | 79.12 | 15.2 | Fiber, total dietary |
| spice_oregano | 171328 | sr_legacy | Spices, oregano, dried | 265 | Energy | 9 | 4.28 | 68.92 | 42.5 | Fiber, total dietary |
| spice_paprika | 171329 | sr_legacy | Spices, paprika | 282 | Energy | 14.14 | 12.89 | 53.99 | 34.9 | Fiber, total dietary |
| spice_parsley | 170930 | sr_legacy | Spices, parsley, dried | 292 | Energy | 26.63 | 5.48 | 50.64 | 26.7 | Fiber, total dietary |
| spice_black_pepper | 170931 | sr_legacy | Spices, pepper, black | 251 | Energy | 10.39 | 3.26 | 63.95 | 25.3 | Fiber, total dietary |
| spice_cayenne | 170932 | sr_legacy | Spices, pepper, red or cayenne | 318 | Energy | 12.01 | 17.27 | 56.63 | 27.2 | Fiber, total dietary |
| spice_white_pepper | 170933 | sr_legacy | Spices, pepper, white | 296 | Energy | 10.4 | 2.12 | 68.61 | 26.2 | Fiber, total dietary |
| spice_poppy_seed | 171330 | sr_legacy | Spices, poppy seed | 525 | Energy | 17.99 | 41.56 | 28.13 | 19.5 | Fiber, total dietary |
| spice_rosemary | 171333 | sr_legacy | Spices, rosemary, dried | 331 | Energy | 4.88 | 15.22 | 64.06 | 42.6 | Fiber, total dietary |
| spice_saffron | 170934 | sr_legacy | Spices, saffron | 310 | Energy | 11.43 | 5.85 | 65.37 | 3.9 | Fiber, total dietary |
| spice_sage | 170935 | sr_legacy | Spices, sage, ground | 315 | Energy | 10.63 | 12.75 | 60.73 | 40.3 | Fiber, total dietary |
| spice_tarragon | 170937 | sr_legacy | Spices, tarragon, dried | 295 | Energy | 22.77 | 7.24 | 50.22 | 7.4 | Fiber, total dietary |
| spice_thyme | 170938 | sr_legacy | Spices, thyme, dried | 276 | Energy | 9.11 | 7.43 | 63.94 | 37 | Fiber, total dietary |
| spice_turmeric | 172231 | sr_legacy | Spices, turmeric, ground | 312 | Energy | 9.68 | 3.25 | 67.14 | 22.7 | Fiber, total dietary |
| spice_vanilla_extract | 173471 | sr_legacy | Vanilla extract | 288 | Energy | 0.06 | 0.06 | 12.65 | 0 | Fiber, total dietary |

## FoodData Central portions

Grams of the edible part. `only` US: a US egg grade or an American bird's cut, used for recipes read as American. `form`: what a spoon of a spice was a spoon of.

| food | measure | size | only | form | FDC id | FDC food | portion | grams |
|---|---|---|---|---|---|---|---|---|
| onion | each |  |  |  | 790646 | Onions, yellow, raw | 1.0 Onion Edible | 143.0 |
| red_onion | each |  |  |  | 790577 | Onions, red, raw | 1.0 Onion Edible | 197.0 |
| onion | each | small |  |  | 170000 | Onions, raw | 1 small | 70 |
| onion | each | medium |  |  | 170000 | Onions, raw | 1 medium (2-1/2" dia) | 110 |
| onion | each | large |  |  | 170000 | Onions, raw | 1 large | 150 |
| red_onion | each | small |  |  | 170000 | Onions, raw | 1 small | 70 |
| red_onion | each | medium |  |  | 170000 | Onions, raw | 1 medium (2-1/2" dia) | 110 |
| red_onion | each | large |  |  | 170000 | Onions, raw | 1 large | 150 |
| carrot | each | small |  |  | 170393 | Carrots, raw | 1 small (5-1/2" long) | 50 |
| carrot | each | medium |  |  | 170393 | Carrots, raw | 1 medium | 61 |
| carrot | each | large |  |  | 170393 | Carrots, raw | 1 large (7-1/4" to 8-/1/2" long) | 72 |
| tomato | each | medium |  |  | 170457 | Tomatoes, red, ripe, raw, year round average | 1 medium whole (2-3/5" dia) | 123 |
| tomato | each | large |  |  | 170457 | Tomatoes, red, ripe, raw, year round average | 1 large whole (3" dia) | 182 |
| cherry_tomato | each |  |  |  | 170457 | Tomatoes, red, ripe, raw, year round average | 1 cherry | 17 |
| red_pepper | each | small |  |  | 170108 | Peppers, sweet, red, raw | 1 small | 74 |
| red_pepper | each | medium |  |  | 170108 | Peppers, sweet, red, raw | 1 medium (approx 2-3/4" long, 2-1/2 dia.) | 119 |
| red_pepper | each | large |  |  | 170108 | Peppers, sweet, red, raw | 1 large (2-1/4 per pound, approx 3-3/4" long, 3" dia.) | 164 |
| green_pepper | each | medium |  |  | 170427 | Peppers, sweet, green, raw | 1 medium (approx 2-3/4" long, 2-1/2" dia) | 119 |
| green_pepper | each | large |  |  | 170427 | Peppers, sweet, green, raw | 1 large (2-1/4 per lb, approx 3-3/4" long, 3" dia) | 164 |
| yellow_pepper | each | large |  |  | 169383 | Peppers, sweet, yellow, raw | 1 pepper, large (3-3/4" long, 3" dia) | 186 |
| courgette | each | small |  |  | 169291 | Squash, summer, zucchini, includes skin, raw | 1 small | 118 |
| courgette | each | medium |  |  | 169291 | Squash, summer, zucchini, includes skin, raw | 1 medium | 196 |
| courgette | each | large |  |  | 169291 | Squash, summer, zucchini, includes skin, raw | 1 large | 323 |
| mushroom | each | small |  |  | 169251 | Mushrooms, white, raw | 1 small | 10 |
| mushroom | each | medium |  |  | 169251 | Mushrooms, white, raw | 1 medium | 18 |
| mushroom | each | large |  |  | 169251 | Mushrooms, white, raw | 1 large | 23 |
| celery | stalk | small |  |  | 169988 | Celery, raw | 1 stalk, small (5" long) | 17 |
| celery | stalk | medium |  |  | 169988 | Celery, raw | 1 stalk, medium (7-1/2" - 8" long) | 40 |
| celery | stalk | large |  |  | 169988 | Celery, raw | 1 stalk, large (11"-12" long) | 64 |
| leek | each |  |  |  | 169246 | Leeks, (bulb and lower leaf-portion), raw | 1 leek | 89 |
| cucumber | each |  |  |  | 168409 | Cucumber, with peel, raw | 1 cucumber (8-1/4") | 301 |
| spring_onion | each | small |  |  | 170005 | Onions, spring or scallions (includes tops and bulb), raw | 1 small (3" long) | 5 |
| spring_onion | each | medium |  |  | 170005 | Onions, spring or scallions (includes tops and bulb), raw | 1 medium (4-1/8" long) | 15 |
| spring_onion | each | large |  |  | 170005 | Onions, spring or scallions (includes tops and bulb), raw | 1 large | 25 |
| garlic | clove |  |  |  | 169230 | Garlic, raw | 1 clove | 3 |
| banana | each | small |  |  | 173944 | Bananas, raw | 1 small (6" to 6-7/8" long) | 101 |
| banana | each | medium |  |  | 173944 | Bananas, raw | 1 medium (7" to 7-7/8" long) | 118 |
| banana | each | large |  |  | 173944 | Bananas, raw | 1 large (8" to 8-7/8" long) | 136 |
| apple | each | small |  |  | 171688 | Apples, raw, with skin (Includes foods for USDA's Food Distribution Program) | 1 small (2-3/4" dia) | 149 |
| apple | each | medium |  |  | 171688 | Apples, raw, with skin (Includes foods for USDA's Food Distribution Program) | 1 medium (3" dia) | 182 |
| apple | each | large |  |  | 171688 | Apples, raw, with skin (Includes foods for USDA's Food Distribution Program) | 1 large (3-1/4" dia) | 223 |
| avocado | each |  |  |  | 171706 | Avocados, raw, California | 1 fruit, without skin and seed | 136 |
| orange | each |  |  |  | 169097 | Oranges, raw, all commercial varieties | 1 fruit (2-5/8" dia) | 131 |
| lemon_juice | each |  |  |  | 167747 | Lemon juice, raw | 1 lemon yields | 48 |
| lemon_juice | cup |  |  |  | 167747 | Lemon juice, raw | 1 cup | 244 |
| lime_juice | each |  |  |  | 168156 | Lime juice, raw | 1 lime yields | 44 |
| lime_juice | cup |  |  |  | 168156 | Lime juice, raw | 1 cup | 242 |
| egg_raw | each |  | US |  | 748967 | Eggs, Grade A, Large, egg whole | 1.0 egg whole without shell | 50.3 |
| egg_raw | each | large | US |  | 171287 | Egg, whole, raw, fresh | 1 large | 50 |
| egg_raw | each | medium | US |  | 171287 | Egg, whole, raw, fresh | 1 medium | 44 |
| egg_raw | each | small | US |  | 171287 | Egg, whole, raw, fresh | 1 small | 38 |
| egg_raw | each | extra large | US |  | 171287 | Egg, whole, raw, fresh | 1 extra large | 56 |
| egg_white_raw | each |  | US |  | 747997 | Eggs, Grade A, Large, egg white | 1.0 egg white | 34.0 |
| egg_yolk_raw | each |  | US |  | 748236 | Eggs, Grade A, Large, egg yolk | 1.0 egg yolk | 17.0 |
| olive_oil | ml |  |  |  | 748608 | Oil, olive, extra virgin | 100.0 milliliter | 90.7 |
| rapeseed_oil | ml |  |  |  | 748278 | Oil, canola | 100.0 milliliter | 90.9 |
| vegetable_oil | ml |  |  |  | 748278 | Oil, canola | 100.0 milliliter | 90.9 |
| sunflower_oil | tbsp |  |  |  | 171025 | Oil, sunflower, linoleic, (approx. 65%) | 1 tbsp | 13.6 |
| sunflower_oil | cup |  |  |  | 171025 | Oil, sunflower, linoleic, (approx. 65%) | 1 cup | 218 |
| sunflower_oil | tsp |  |  |  | 171025 | Oil, sunflower, linoleic, (approx. 65%) | 1 tsp | 4.5 |
| sesame_oil | tbsp |  |  |  | 171016 | Oil, sesame, salad or cooking | 1 tablespoon | 13.6 |
| sesame_oil | cup |  |  |  | 171016 | Oil, sesame, salad or cooking | 1 cup | 218 |
| sesame_oil | tsp |  |  |  | 171016 | Oil, sesame, salad or cooking | 1 tsp | 4.5 |
| butter | tbsp |  |  |  | 173430 | Butter, without salt | 1 tbsp | 14.2 |
| butter | cup |  |  |  | 173430 | Butter, without salt | 1 cup | 227 |
| salted_butter | tbsp |  |  |  | 173410 | Butter, salted | 1 tbsp | 14.2 |
| salted_butter | cup |  |  |  | 173410 | Butter, salted | 1 cup | 227 |
| whole_milk | cup |  |  |  | 171265 | Milk, whole, 3.25% milkfat, with added vitamin D | 1 cup | 244 |
| whole_milk | tbsp |  |  |  | 171265 | Milk, whole, 3.25% milkfat, with added vitamin D | 1 tbsp | 15 |
| skimmed_milk | cup |  |  |  | 171269 | Milk, nonfat, fluid, with added vitamin A and vitamin D (fat free or skim) | 1 cup | 245 |
| plain_flour | cup |  |  |  | 169761 | Wheat flour, white, all-purpose, unenriched | 1 cup | 125 |
| strong_white_flour | cup |  |  |  | 168896 | Wheat flour, white, bread, enriched | 1 cup | 137 |
| white_sugar | cup |  |  |  | 746784 | Sugars, granulated | 1.0 cup | 188.0 |
| white_sugar | tsp |  |  |  | 746784 | Sugars, granulated | 1.0 teaspoon | 4.0 |
| white_rice_raw | cup |  |  |  | 169756 | Rice, white, long-grain, regular, raw, unenriched | 1 cup | 185 |
| oats | cup |  |  |  | 173904 | Cereals, oats, regular and quick, not fortified, dry | 1 cup | 81 |
| honey | tbsp |  |  |  | 169640 | Honey | 1 tbsp | 21 |
| honey | cup |  |  |  | 169640 | Honey | 1 cup | 339 |
| soy_sauce | tbsp |  |  |  | 174277 | Soy sauce made from soy and wheat (shoyu) | 1 tbsp | 16 |
| soy_sauce | tsp |  |  |  | 174277 | Soy sauce made from soy and wheat (shoyu) | 1 tsp | 5.3 |
| soy_sauce | cup |  |  |  | 174277 | Soy sauce made from soy and wheat (shoyu) | 1 cup | 255 |
| tomato_puree | tbsp |  |  |  | 170459 | Tomato products, canned, paste, without salt added (Includes foods for USDA's Food Distribution Program) | 1 tbsp | 16 |
| tomato_puree | cup |  |  |  | 170459 | Tomato products, canned, paste, without salt added (Includes foods for USDA's Food Distribution Program) | 1 cup | 262 |
| peanut_butter | tbsp |  |  |  | 324860 | Peanut butter, smooth style, with salt | 2.0 tablespoon | 32.0 |
| peanut_butter | cup |  |  |  | 324860 | Peanut butter, smooth style, with salt | 1.0 cup | 258.0 |
| tomato_ketchup | tbsp |  |  |  | 168556 | Catsup | 1 tbsp | 17 |
| tomato_ketchup | cup |  |  |  | 168556 | Catsup | 1 cup | 240 |
| vinegar | tbsp |  |  |  | 172237 | Vinegar, distilled | 1 tbsp | 14.9 |
| vinegar | tsp |  |  |  | 172237 | Vinegar, distilled | 1 tsp | 5 |
| vinegar | cup |  |  |  | 172237 | Vinegar, distilled | 1 cup | 238 |
| mayonnaise | tbsp |  |  |  | 171009 | Salad dressing, mayonnaise, regular | 1 tbsp | 13.8 |
| mayonnaise | cup |  |  |  | 171009 | Salad dressing, mayonnaise, regular | 1 cup | 220 |
| coconut_milk | cup |  |  |  | 170173 | Nuts, coconut milk, canned (liquid expressed from grated meat and water) | 1 cup | 226 |
| coconut_milk | tbsp |  |  |  | 170173 | Nuts, coconut milk, canned (liquid expressed from grated meat and water) | 1 tbsp | 15 |
| couscous_raw | cup |  |  |  | 169699 | Couscous, dry | 1 cup | 173 |
| quinoa_raw | cup |  |  |  | 168874 | Quinoa, uncooked | 1 cup | 170 |
| red_lentils_dried | cup |  |  |  | 174284 | Lentils, pink or red, raw | 1 cup | 192 |
| green_lentils_dried | cup |  |  |  | 172420 | Lentils, raw | 1 cup | 192 |
| green_lentils_dried | tbsp |  |  |  | 172420 | Lentils, raw | 1 tablespoon | 12 |
| chicken_stock | cup |  |  |  | 172884 | Soup, stock, chicken, home-prepared | 1 cup | 240 |
| peas_frozen | cup |  |  |  | 170016 | Peas, green, frozen, unprepared (Includes foods for USDA's Food Distribution Program) | 1 cup | 134 |
| white_rice_boiled | cup |  |  |  | 169757 | Rice, white, long-grain, regular, unenriched, cooked without salt | 1 cup | 158 |
| spice_allspice | tsp |  |  |  | 171315 | Spices, allspice, ground | 1 tsp | 1.9 |
| spice_allspice | tbsp |  |  |  | 171315 | Spices, allspice, ground | 1 tbsp | 6 |
| spice_basil | tsp |  |  | leaves | 171317 | Spices, basil, dried | 1 tsp, leaves | 0.7 |
| spice_basil | tbsp |  |  | leaves | 171317 | Spices, basil, dried | 1 tbsp, leaves | 2.1 |
| spice_caraway_seed | tsp |  |  | whole | 170918 | Spices, caraway seed | 1 tsp | 2.1 |
| spice_caraway_seed | tbsp |  |  | whole | 170918 | Spices, caraway seed | 1 tbsp | 6.7 |
| spice_cardamom | tsp |  |  | ground | 170919 | Spices, cardamom | 1 tsp, ground | 2 |
| spice_cardamom | tbsp |  |  | ground | 170919 | Spices, cardamom | 1 tbsp, ground | 5.8 |
| spice_celery_seed | tsp |  |  | whole | 170920 | Spices, celery seed | 1 tsp | 2 |
| spice_chilli_powder | tsp |  |  |  | 171319 | Spices, chili powder | 1 tsp | 2.7 |
| spice_chilli_powder | tbsp |  |  |  | 171319 | Spices, chili powder | 1 tbsp | 8 |
| spice_cinnamon | tsp |  |  |  | 171320 | Spices, cinnamon, ground | 1 tsp | 2.6 |
| spice_cinnamon | tbsp |  |  |  | 171320 | Spices, cinnamon, ground | 1 tbsp | 7.8 |
| spice_cloves | tsp |  |  | ground | 171321 | Spices, cloves, ground | 1 tsp | 2.1 |
| spice_coriander_leaf | tsp |  |  | leaves | 170921 | Spices, coriander leaf, dried | 1 tsp | 0.6 |
| spice_coriander_leaf | tbsp |  |  | leaves | 170921 | Spices, coriander leaf, dried | 1 tbsp | 1.8 |
| spice_coriander_seed | tsp |  |  | whole | 170922 | Spices, coriander seed | 1 tsp | 1.8 |
| spice_coriander_seed | tbsp |  |  | whole | 170922 | Spices, coriander seed | 1 tbsp | 5 |
| spice_cumin | tsp |  |  | whole | 170923 | Spices, cumin seed | 1 tsp, whole | 2.1 |
| spice_cumin | tbsp |  |  | whole | 170923 | Spices, cumin seed | 1 tbsp, whole | 6 |
| spice_dill | tsp |  |  | leaves | 171322 | Spices, dill weed, dried | 1 tsp | 1 |
| spice_dill | tbsp |  |  | leaves | 171322 | Spices, dill weed, dried | 1 tbsp | 3.1 |
| spice_fennel_seed | tsp |  |  | whole | 171323 | Spices, fennel seed | 1 tsp, whole | 2 |
| spice_fennel_seed | tbsp |  |  | whole | 171323 | Spices, fennel seed | 1 tbsp, whole | 5.8 |
| spice_fenugreek_seed | tsp |  |  | whole | 171324 | Spices, fenugreek seed | 1 tsp | 3.7 |
| spice_mace | tsp |  |  |  | 170927 | Spices, mace, ground | 1 tsp | 1.7 |
| spice_marjoram | tsp |  |  | leaves | 170928 | Spices, marjoram, dried | 1 tsp | 0.6 |
| spice_marjoram | tbsp |  |  | leaves | 170928 | Spices, marjoram, dried | 1 tbsp | 1.7 |
| spice_mustard_seed | tsp |  |  | ground | 170929 | Spices, mustard seed, ground | 1 tsp | 2 |
| spice_nutmeg | tsp |  |  |  | 171326 | Spices, nutmeg, ground | 1 tsp | 2.2 |
| spice_nutmeg | tbsp |  |  |  | 171326 | Spices, nutmeg, ground | 1 tbsp | 7 |
| spice_onion_powder | tsp |  |  |  | 171327 | Spices, onion powder | 1 tsp | 2.4 |
| spice_onion_powder | tbsp |  |  |  | 171327 | Spices, onion powder | 1 tbsp | 6.9 |
| spice_oregano | tsp |  |  | leaves | 171328 | Spices, oregano, dried | 1 tsp, leaves | 1 |
| spice_paprika | tsp |  |  |  | 171329 | Spices, paprika | 1 tsp | 2.3 |
| spice_paprika | tbsp |  |  |  | 171329 | Spices, paprika | 1 tbsp | 6.8 |
| spice_parsley | tsp |  |  | leaves | 170930 | Spices, parsley, dried | 1 tsp | 0.5 |
| spice_parsley | tbsp |  |  | leaves | 170930 | Spices, parsley, dried | 1 tbsp | 1.6 |
| spice_black_pepper | tsp |  |  | ground | 170931 | Spices, pepper, black | 1 tsp, ground | 2.3 |
| spice_black_pepper | tbsp |  |  | ground | 170931 | Spices, pepper, black | 1 tbsp, ground | 6.9 |
| spice_black_pepper | tsp |  |  | whole | 170931 | Spices, pepper, black | 1 tsp, whole | 2.9 |
| spice_cayenne | tsp |  |  |  | 170932 | Spices, pepper, red or cayenne | 1 tsp | 1.8 |
| spice_cayenne | tbsp |  |  |  | 170932 | Spices, pepper, red or cayenne | 1 tbsp | 5.3 |
| spice_white_pepper | tsp |  |  | ground | 170933 | Spices, pepper, white | 1 tsp, ground | 2.4 |
| spice_poppy_seed | tsp |  |  | whole | 171330 | Spices, poppy seed | 1 tsp | 2.8 |
| spice_poppy_seed | tbsp |  |  | whole | 171330 | Spices, poppy seed | 1 tbsp | 8.8 |
| spice_rosemary | tsp |  |  | leaves | 171333 | Spices, rosemary, dried | 1 tsp | 1.2 |
| spice_rosemary | tbsp |  |  | leaves | 171333 | Spices, rosemary, dried | 1 tbsp | 3.3 |
| spice_sage | tsp |  |  |  | 170935 | Spices, sage, ground | 1 tsp | 0.7 |
| spice_sage | tbsp |  |  |  | 170935 | Spices, sage, ground | 1 tbsp | 2 |
| spice_tarragon | tsp |  |  | leaves | 170937 | Spices, tarragon, dried | 1 tsp, leaves | 0.6 |
| spice_tarragon | tbsp |  |  | leaves | 170937 | Spices, tarragon, dried | 1 tbsp, leaves | 1.8 |
| spice_thyme | tsp |  |  | leaves | 170938 | Spices, thyme, dried | 1 tsp, leaves | 1 |
| spice_thyme | tbsp |  |  | leaves | 170938 | Spices, thyme, dried | 1 tbsp, leaves | 2.7 |
| spice_turmeric | tsp |  |  |  | 172231 | Spices, turmeric, ground | 1 tsp | 3 |
| spice_turmeric | tbsp |  |  |  | 172231 | Spices, turmeric, ground | 1 tbsp | 9.4 |
| spice_vanilla_extract | tsp |  |  |  | 173471 | Vanilla extract | 1 tsp | 4.2 |
| spice_vanilla_extract | tbsp |  |  |  | 173471 | Vanilla extract | 1 tbsp | 13 |
| curry_powder | tsp |  |  |  | 170924 | Spices, curry powder | 1 tsp | 2 |
| curry_powder | tbsp |  |  |  | 170924 | Spices, curry powder | 1 tbsp | 6.3 |
| garlic_powder | tsp |  |  |  | 171325 | Spices, garlic powder | 1 tsp | 3.1 |
| garlic_powder | tbsp |  |  |  | 171325 | Spices, garlic powder | 1 tbsp | 9.7 |
| ground_ginger | tsp |  |  |  | 170926 | Spices, ginger, ground | 1 tsp | 1.8 |
| ground_ginger | tbsp |  |  |  | 170926 | Spices, ginger, ground | 1 tbsp | 5.2 |
| dried_yeast | tsp |  |  |  | 175043 | Leavening agents, yeast, baker's, active dry | 1 tsp | 4 |
| dried_yeast | tbsp |  |  |  | 175043 | Leavening agents, yeast, baker's, active dry | 1 tbsp | 12 |
| soured_cream | tbsp |  |  |  | 171257 | Cream, sour, cultured | 1 tbsp | 12 |
| soured_cream | cup |  |  |  | 171257 | Cream, sour, cultured | 1 cup | 230 |
| reduced_fat_soured_cream | tbsp |  |  |  | 171256 | Cream, sour, reduced fat, cultured | 1 tbsp | 15 |
| reduced_fat_soured_cream | cup |  |  |  | 171256 | Cream, sour, reduced fat, cultured | 1 cup | 242 |
| fish_sauce | tbsp |  |  |  | 174531 | Sauce, fish, ready-to-serve | 1 tbsp | 18 |
| oyster_sauce | tbsp |  |  |  | 174529 | Sauce, oyster, ready-to-serve | 1 tbsp | 18 |
| hoisin_sauce | tbsp |  |  |  | 172886 | Sauce, hoisin, ready-to-serve | 1 tbsp | 16 |
| sriracha | tsp |  |  |  | 171186 | Sauce, hot chile, sriracha | 1 tsp | 6.5 |
| balsamic_vinegar | tbsp |  |  |  | 172241 | Vinegar, balsamic | 1 tbsp | 16 |
| balsamic_vinegar | tsp |  |  |  | 172241 | Vinegar, balsamic | 1 tsp | 5.3 |
| balsamic_vinegar | cup |  |  |  | 172241 | Vinegar, balsamic | 1 cup | 255 |
| maple_syrup | tbsp |  |  |  | 169661 | Syrups, maple | 1 tbsp | 20 |
| maple_syrup | cup |  |  |  | 169661 | Syrups, maple | 1 cup | 315 |
| avocado_oil | tbsp |  |  |  | 173573 | Oil, avocado | 1 tbsp | 14 |
| avocado_oil | tsp |  |  |  | 173573 | Oil, avocado | 1 tsp | 4.5 |
| avocado_oil | cup |  |  |  | 173573 | Oil, avocado | 1 cup | 218 |
| vegetable_stock | cup |  |  |  | 171583 | Soup, vegetable broth, ready to serve | 1 cup | 221 |
| beef_stock | cup |  |  |  | 171538 | Soup, beef broth or bouillon canned, ready-to-serve | 1 cup | 240 |
| miso | tbsp |  |  |  | 172442 | Miso | 1 tbsp | 17 |
| miso | cup |  |  |  | 172442 | Miso | 1 cup | 275 |
| heavy_cream | tbsp |  |  |  | 170859 | Cream, fluid, heavy whipping | 1 tbsp | 15 |
| heavy_cream | cup |  |  |  | 170859 | Cream, fluid, heavy whipping | 1 cup, fluid (yields 2 cups whipped) | 238 |
| passata | cup |  |  |  | 170460 | Tomato products, canned, puree, without salt added | 1 cup | 250 |
| orange_juice | cup |  |  |  | 169098 | Orange juice, raw (Includes foods for USDA's Food Distribution Program) | 1 cup | 248 |
| apple_juice | cup |  |  |  | 173933 | Apple juice, canned or bottled, unsweetened, without added ascorbic acid | 1 cup | 248 |
| cornflour | cup |  |  |  | 169698 | Cornstarch | 1 cup | 128 |
| cocoa_powder | cup |  |  |  | 169593 | Cocoa, dry powder, unsweetened | 1 cup | 86 |
| cocoa_powder | tbsp |  |  |  | 169593 | Cocoa, dry powder, unsweetened | 1 tbsp | 5.4 |
| cream_cheese | tbsp |  |  |  | 173418 | Cheese, cream | 1 tbsp | 14.5 |
| cream_cheese | cup |  |  |  | 173418 | Cheese, cream | 1 cup | 232 |
| tahini | tbsp |  |  |  | 170189 | Seeds, sesame butter, tahini, from roasted and toasted kernels (most common type) | 1 tbsp | 15 |
| worcestershire_sauce | tbsp |  |  |  | 171610 | Sauce, worcestershire | 1 tbsp | 17 |
| worcestershire_sauce | cup |  |  |  | 171610 | Sauce, worcestershire | 1 cup | 275 |
| condensed_milk | cup |  |  |  | 171275 | Milk, canned, condensed, sweetened | 1 cup | 306 |
| evaporated_milk | cup |  |  |  | 171276 | Milk, canned, evaporated, with added vitamin D and without added vitamin A | 1 cup | 252 |
| chicken_thigh_raw | each |  | US |  | 173627 | Chicken, broilers or fryers, dark meat, thigh, meat only, raw | 1 thigh without skin | 149 |
| chicken_breast_raw | each |  | US |  | 171077 | Chicken, broiler or fryers, breast, skinless, boneless, meat only, raw | 1 piece | 272 |

## UK measured weights

One as bought, whole, and the proportion of it eaten: each number from the quoted line of its report. SHA-256 `4c5bc46ea7d05f58f767edf96c3857c4df47f6fb1842c5e760b77503fc73069e` (fv2013: Department of Health, Nutrient analysis of fruit and vegetables: sampling report, 2013) and `8235bd7296178fe91737b9a15b390480f0dcce7226b461c3991b2c429f962a14` (fv2017: Public Health England, Nutrient analysis survey of fresh and processed fruit and vegetables: sampling report, 2017), `283be8a5724a05914b76205d0bb7928fcf085c948151c6ee87826456b78538b8` (eggs2012: Department of Health, Nutrient analysis of eggs: sampling report, 2012).

| food | size | whole, g | proportion eaten | report | its line | and the line after |
|---|---|---|---|---|---|---|
| potato |  | 161.2 | 0.85 | fv2013 | Average weight of whole potato = 161.2g | Average edible portion = 0.85 |
| cauliflower |  | 940.0 | 0.53 | fv2013 | Average weight of whole cauliflower = 940.0g | Average edible portion of whole cauliflowers = 0.53 |
| pear |  | 168.6 | 0.85 | fv2013 | Average weight of whole pear = 168.6g | Average edible portion = 0.85 |
| parsnip |  | 145.4 | 0.75 | fv2017 | Average weight of a parsnip = 145.4 | Average edible portion = 0.75 |
| sweet_potato |  | 249.3 | 0.87 | fv2017 | Average weight of a sweet potato = 249.3g | Average edible portion = 0.87 |
| aubergine |  | 316.8 | 0.93 | fv2017 | Average weight of a aubergine = 316.8g | Average edible portion = 0.93 |
| swede_raw |  | 789.4 | 0.86 | fv2017 | Average weight of a swede = 789.4g | Average edible portion = 0.86 |
| butternut_squash |  | 1026.4 | 0.76 | fv2017 | Average weight of a butternut squash = 1026.4g | Average edible portion = 0.76 |
| mango |  | 375.2 | 0.63 | fv2017 | Average weight of a mango = 375.2g | Average edible portion = 0.63 |
| kiwi |  | 83.8 | 0.73 | fv2017 | Average weight of kiwi fruit = 83.8g | Average edible portion = 0.73 |
| nectarine |  | 131.6 | 0.92 | fv2017 | Average weight of a nectarine = 131.6g | Average edible portion = 0.92 |
| grapefruit |  | 331.7 | 0.71 | fv2017 | Average weight of a grapefruit = 331.7g | Average edible portion = 0.71 |
| pineapple |  | 1198.4 | 0.43 | fv2017 | Average weight of a pineapple = 1198.4g | Average edible portion = 0.43 |
| egg_raw | medium | 59.2 | 0.87 | eggs2012 | Average 59.2 7.6 0.87 66.3 8.3 0.87 | Average 59.2 7.6 0.87 66.3 8.3 0.87 |
| egg_raw | large | 66.3 | 0.87 | eggs2012 | Average 59.2 7.6 0.87 66.3 8.3 0.87 | Average 59.2 7.6 0.87 66.3 8.3 0.87 |
