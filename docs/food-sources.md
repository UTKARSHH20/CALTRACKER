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

## Block 2 - McDonald's India, per serve (12 items, added 2026-12-31)

- Source: McDonald's India, "Product Nutritional Information Booklet", downloaded from
  <https://mcdindia.com/wp-content/uploads/2025/12/product-nutritional-information-bookletpdf.pdf>
- Figures are per serve as sold (a McAloo Tikki Burger is one 146 g burger, not 100 g), which is how
  the booklet publishes them and how the app logs a burger.
- Items: McAloo Tikki Burger, McVeggie Burger, Crispy Veggie Burger, McSpicy Paneer Burger,
  McSpicy Paneer Wrap, McChicken Burger, McEgg Burger, Filet-O-Fish Burger, Butter Paneer Grilled
  Burger, Desi Dragon Burger, Veg McMuffin, Pizza Puff.
- Reproduce: `python3 scripts/import-brand-foods.py`. The script holds the transcribed rows and the
  source URL; each entry's `source` field names the booklet.
- Fibre is not printed per item in the booklet, so those entries carry 0 rather than a guess.

## Block 3 - Burger King India, per serve (15 items, added 2026-12-31)

- Source: Burger King India nutritional information chart, downloaded from
  <https://d1rgpf387mknul.cloudfront.net/1708846894pdfnutritionchart25thfebpdf>
- Per serve as published: Crispy Veg, BK Veggie, Crunchy Veg Whopper, Veg Boss Whopper, Veg Masala
  Whopper, Paneer Royale Wrap, Fiery Chicken Wrap, Chicken Whopper, Chicken Boss Whopper, Mutton
  Whopper, Chicken Nuggets 6 pcs, Boneless Chicken Wings 7 pcs, Veg Strips 5 pcs, Chicken Crunchy
  Taco, Cheese Slice.
- Left out on purpose: their fries rows print 273.6 g of carbohydrate in a 72 g serving, which is a
  decimal error in the published chart, and a few items' energy disagrees with their own macros by
  more than 15% (fried wings, choco lava cake). Nothing was repaired by hand.
- Reproduce: `python3 scripts/import-brand-foods.py`.
- Left out on purpose: Desi Dragon Burger. The booklet prints 323.72 kcal beside macros that add up to
  249 kcal, a 30% gap, and the repo's own validator rejects a row that disagrees with itself. Nothing
  was adjusted to make it pass.
