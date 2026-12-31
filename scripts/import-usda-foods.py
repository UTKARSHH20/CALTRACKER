#!/usr/bin/env python3
"""Add foods from USDA FoodData Central (SR Legacy, public domain) to the app's food list.

Every figure here is copied from the published dataset, never typed by hand: the script reads the
SR Legacy CSVs, pulls the per-100 g values for each fdc_id below, and writes the entries into both
copies of indianFoods.json (Android asset and web data), skipping anything the list already has.

Download the dataset first, then run from the repo root:

  curl -LO https://fdc.nal.usda.gov/fdc-datasets/FoodData_Central_sr_legacy_food_csv_2018-04.zip
  unzip -q FoodData_Central_sr_legacy_food_csv_2018-04.zip -d /tmp/sr
  python3 scripts/import-usda-foods.py /tmp/sr/FoodData_Central_sr_legacy_food_csv_2018-04

Source: USDA FoodData Central, SR Legacy (public domain, no attribution required).
"""
import csv
import json
import sys
from collections import defaultdict
from pathlib import Path

KCAL, PROTEIN, CARBS, FAT, FIBER = "1008", "1003", "1005", "1004", "1079"

# (fdc_id, name, aliases, category, portion grams, portion label)
BLOCK = [
    (171477, "Chicken Breast, Cooked", ["grilled chicken breast", "chicken breast"], "staples_protein", 100, "100 g"),
    (172388, "Chicken Thigh, Cooked", ["chicken thigh"], "staples_protein", 100, "100 g"),
    (173424, "Boiled Egg", ["egg", "hard boiled egg", "anda"], "staples_protein", 50, "1 egg (50 g)"),
    (172183, "Egg White", ["egg white", "white of egg"], "staples_protein", 33, "1 white (33 g)"),
    (173177, "Whey Protein Powder", ["whey isolate", "protein powder", "whey"], "staples_protein", 30, "1 scoop (30 g)"),
    (174276, "Soy Protein Isolate", ["soy isolate", "soya protein"], "staples_protein", 30, "1 scoop (30 g)"),
    (172475, "Tofu, Firm", ["tofu", "bean curd"], "staples_protein", 100, "100 g"),
    (174272, "Tempeh", ["tempe"], "staples_protein", 100, "100 g"),
    (175168, "Salmon, Cooked", ["grilled salmon", "salmon fillet"], "staples_protein", 100, "100 g"),
    (171986, "Tuna, Canned in Water", ["tuna", "canned tuna"], "staples_protein", 100, "100 g"),
    (175180, "Prawns, Cooked", ["shrimp", "jhinga"], "staples_protein", 100, "100 g"),
    (175120, "Mackerel, Cooked", ["bangda", "mackerel"], "staples_protein", 100, "100 g"),
    (171956, "Cod, Cooked", ["cod fillet"], "staples_protein", 100, "100 g"),
    (175139, "Sardines, Canned", ["sardine", "canned sardines"], "staples_protein", 100, "100 g"),
    (170894, "Greek Yogurt, Nonfat", ["greek yogurt", "hung curd"], "staples_protein", 100, "100 g"),
    (171304, "Greek Yogurt, Whole Milk", ["greek yogurt full fat"], "staples_protein", 100, "100 g"),
    (171284, "Curd, Whole Milk", ["dahi", "yogurt", "plain curd"], "staples_protein", 100, "100 g"),
    (172182, "Cottage Cheese, Low Fat", ["cottage cheese", "paneer spread"], "staples_protein", 100, "100 g"),
    (170877, "Skim Milk Powder", ["milk powder", "nonfat dry milk"], "staples_protein", 20, "1 tbsp (20 g)"),
    (170847, "Mozzarella, Part Skim", ["mozzarella", "cheese"], "staples_protein", 30, "1 slice (30 g)"),
    (173740, "Rajma, Cooked", ["kidney beans", "red kidney beans"], "staples_protein", 100, "100 g"),
    (173757, "Chana, Cooked", ["chickpeas", "kabuli chana", "garbanzo"], "staples_protein", 100, "100 g"),
    (172421, "Dal, Cooked (Lentils)", ["lentils", "masoor dal", "lentil"], "staples_protein", 100, "100 g"),
    (173735, "Black Beans, Cooked", ["black beans", "kala chana"], "staples_protein", 100, "100 g"),
    (174271, "Soybeans, Cooked", ["soya beans", "soy bean"], "staples_protein", 100, "100 g"),
    (168411, "Edamame", ["edamame beans"], "staples_protein", 100, "100 g"),
    (171793, "Beef, Ground 90% Lean, Cooked", ["minced beef", "beef patty"], "staples_protein", 100, "100 g"),
    (174519, "Turkey Breast, Roasted", ["turkey breast"], "staples_protein", 100, "100 g"),
    (170567, "Almonds", ["badam", "almond"], "snacks_beverages", 100, "100 g"),
    (170187, "Walnuts", ["akhrot", "walnut"], "snacks_beverages", 100, "100 g"),
    (174262, "Peanuts, Dry Roasted", ["moongphali", "peanut", "groundnut"], "snacks_beverages", 100, "100 g"),
    (170162, "Cashews", ["kaju", "cashew"], "snacks_beverages", 100, "100 g"),
    (169426, "Pistachios, Roasted", ["pista", "pistachio"], "snacks_beverages", 100, "100 g"),
    (169415, "Pumpkin Seeds", ["kaddu beej", "pepita"], "snacks_beverages", 100, "100 g"),
    (169418, "Sunflower Seeds", ["surajmukhi beej"], "snacks_beverages", 100, "100 g"),
    (170554, "Chia Seeds", ["chia"], "snacks_beverages", 100, "100 g"),
    (169414, "Flaxseed", ["alsi", "linseed"], "snacks_beverages", 100, "100 g"),
    (172470, "Peanut Butter, Smooth", ["peanut butter", "pb"], "snacks_beverages", 30, "1 tbsp (30 g)"),
    (167959, "Popcorn, Air Popped", ["popcorn", "plain popcorn"], "snacks_beverages", 100, "100 g"),
    (169677, "Potato Chips", ["chips", "crisps", "wafers"], "snacks_beverages", 100, "100 g"),
    (167558, "Tortilla Chips (Nachos)", ["nachos", "corn chips"], "snacks_beverages", 100, "100 g"),
    (167555, "Pretzels", ["pretzel"], "snacks_beverages", 100, "100 g"),
    (170273, "Dark Chocolate (70-85%)", ["dark chocolate", "bittersweet chocolate"], "snacks_beverages", 100, "100 g"),
    (167561, "Trail Mix", ["trail mix", "mixed nuts and raisins"], "snacks_beverages", 100, "100 g"),
    (167542, "Granola Bar", ["granola bar", "cereal bar"], "snacks_beverages", 100, "100 g"),
    (173158, "Protein Bar", ["protein bar", "energy bar"], "snacks_beverages", 100, "100 g"),
]

# Block 2: meat and chicken, cut by cut, from the same dataset. Cooked cuts, per 100 g, because
# that is how a cut is weighed on a plate; the Indian preps that use them are dishes of their own.
MEAT_BLOCK = [
    (172380, "Chicken Leg, Cooked", ["chicken leg piece", "chicken leg"], "staples_protein", 100, "100 g"),
    (172392, "Chicken Wing, Cooked", ["chicken wings", "wing"], "staples_protein", 100, "100 g"),
    (172376, "Chicken Drumstick, Cooked", ["drumstick", "chicken drumstick"], "staples_protein", 100, "100 g"),
    (171117, "Chicken Mince, Cooked", ["minced chicken", "chicken keema"], "staples_protein", 100, "100 g"),
    (171061, "Chicken Liver, Cooked", ["chicken liver", "kaleji"], "staples_protein", 100, "100 g"),
    (175304, "Mutton / Goat, Roasted", ["goat meat", "mutton", "goat"], "staples_protein", 100, "100 g"),
    (174314, "Lamb Leg, Cooked", ["lamb leg", "leg of lamb"], "staples_protein", 100, "100 g"),
    (174327, "Lamb Shoulder, Cooked", ["lamb shoulder", "shoulder of lamb"], "staples_protein", 100, "100 g"),
    (172544, "Lamb Mince, Cooked", ["keema", "mutton keema", "minced lamb"], "staples_protein", 100, "100 g"),
    (168313, "Pork Tenderloin, Cooked", ["pork loin", "pork"], "staples_protein", 100, "100 g"),
    (167903, "Pork Mince, Cooked", ["minced pork", "pork keema"], "staples_protein", 100, "100 g"),
    (170236, "Beef Top Round, Cooked", ["beef steak", "beef"], "staples_protein", 100, "100 g"),
    (169469, "Beef Brisket, Cooked", ["brisket"], "staples_protein", 100, "100 g"),
]

SOURCE = "USDA FoodData Central, SR Legacy (public domain)"
TARGETS = ["android/app/src/main/assets/indianFoods.json", "src/data/indianFoods.json"]


def main(data_dir: str) -> None:
    data = Path(data_dir)
    description, nutrient = {}, defaultdict(dict)
    with (data / "food.csv").open(newline="") as f:
        for row in csv.DictReader(f):
            description[row["fdc_id"]] = row["description"]
    with (data / "food_nutrient.csv").open(newline="") as f:
        for row in csv.DictReader(f):
            if row["nutrient_id"] in (KCAL, PROTEIN, CARBS, FAT, FIBER):
                try:
                    nutrient[row["fdc_id"]][row["nutrient_id"]] = float(row["amount"])
                except ValueError:
                    pass

    table = MEAT_BLOCK if "--meats" in sys.argv else BLOCK
    for target in TARGETS:
        path = Path(target)
        with path.open(encoding="utf-8", newline="") as fh:
            original = fh.read()
        foods = json.loads(original)
        added_lines = []
        known = {f["id"] for f in foods}
        known_names = {f["name"].strip().lower() for f in foods}
        added = 0
        for fdc_id, name, aliases, category, grams, label in table:
            food_id = "us_" + name.lower().replace(",", "").replace(" ", "_").replace("(", "").replace(")", "").replace("%", "")
            if food_id in known or name.lower() in known_names:
                continue
            m = nutrient[str(fdc_id)]
            if not m.get(KCAL):
                raise SystemExit(f"{fdc_id} {name} has no energy value")
            scale = grams / 100.0
            entry = {
                "id": food_id,
                "name": name,
                "aliases": aliases,
                "category": category,
                "unitLabel": label,
                "gramsPerUnit": grams,
                "kcal": round(m[KCAL] * scale),
                "protein": round(m.get(PROTEIN, 0.0) * scale, 1),
                "carbs": round(m.get(CARBS, 0.0) * scale, 1),
                "fat": round(m.get(FAT, 0.0) * scale, 1),
                "fiber": round(m.get(FIBER, 0.0) * scale, 1),
                "prepScalable": False,
                "source": SOURCE,
            }
            foods.append(entry)
            added_lines.append(line_of(entry))
            known.add(food_id)
            known_names.add(name.lower())
            added += 1
        if added_lines:
            # Append to the file as it stands: the existing entries, their blank lines and their
            # CRLF endings stay byte for byte, so the diff is only the foods that were added.
            close = original.rindex("]")
            body = original[:close].rstrip()
            text = body + ",\r\n" + ",\r\n".join(added_lines) + "\r\n]\r\n"
            with path.open("w", encoding="utf-8", newline="") as fh:
                fh.write(text)
        print(f"{target}: {len(foods)} foods ({added} added)")


def line_of(f):
    parts = []
    for key, value in f.items():
        if isinstance(value, list):
            parts.append(f'"{key}": [' + ", ".join(json.dumps(v, ensure_ascii=False) for v in value) + "]")
        elif isinstance(value, str):
            parts.append(f'"{key}": ' + json.dumps(value, ensure_ascii=False))
        else:
            parts.append(f'"{key}": ' + json.dumps(value))
    return "  { " + ", ".join(parts) + " }"


def dump(foods):
    """One food per line in the file's own style, so the diff shows only what was added."""
    def line(f):
        parts = []
        for key, value in f.items():
            if isinstance(value, list):
                parts.append(f'"{key}": [' + ", ".join(json.dumps(v, ensure_ascii=False) for v in value) + "]")
            elif isinstance(value, str):
                parts.append(f'"{key}": ' + json.dumps(value, ensure_ascii=False))
            else:
                parts.append(f'"{key}": ' + json.dumps(value))
        return "  { " + ", ".join(parts) + " }"
    # The file uses CRLF; keep it so the diff is only the foods that were added.
    return "[\r\n" + ",\r\n".join(line(f) for f in foods) + "\r\n]\r\n"


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "/tmp/sr/FoodData_Central_sr_legacy_food_csv_2018-04")
