# Where the food figures come from

Every entry in `indianFoods.json` (both the Android asset and the web copy) carries a figure from a
real source. Nothing is typed in from memory.

## Block 1 - USDA FoodData Central, SR Legacy (44 foods, added 2026-12-31)

- Source: USDA FoodData Central, SR Legacy release, downloaded from
  <https://fdc.nal.usda.gov/fdc-datasets/FoodData_Central_sr_legacy_food_csv_2018-04.zip>
- Licence: public domain. USDA asks for no attribution; the entries still record the source so a
  figure can be traced back.
- Units: the dataset publishes per-100 g values. Each food is stored with the portion it is logged
  in, so a 30 g scoop of whey carries the per-scoop figures and a boiled egg carries one egg.
- Reproduce: `python3 scripts/import-usda-foods.py <path to the unzipped SR Legacy CSVs>`. The script
  holds the curated list of `fdc_id`s and copies the numbers from the dataset.
- Coverage: protein staples (chicken, egg, fish, whey, soy, tofu, tempeh, curd, cottage cheese,
  legumes) and snacks (nuts, seeds, popcorn, chips, nachos, pretzels, chocolate, trail mix, bars).

Each entry's `source` field reads `USDA FoodData Central, SR Legacy (public domain)`.
