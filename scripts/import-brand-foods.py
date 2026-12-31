#!/usr/bin/env python3
"""Add branded fast-food items from the brands' own published nutrition to the food list.

Block 2: McDonald's India. Every row below was read off the brand's own product nutritional
information booklet (per serve, as sold), not from a third-party calorie site:

  https://mcdindia.com/wp-content/uploads/2025/12/product-nutritional-information-bookletpdf.pdf

The portion is the serve the brand publishes, so a burger logs as one burger. Appends to both
copies of indianFoods.json in the file's own style, skipping anything already listed.
"""
import json
from pathlib import Path

MCD_SOURCE = "McDonald's India product nutritional information booklet (per serve)"
MCD_URL = "https://mcdindia.com/wp-content/uploads/2025/12/product-nutritional-information-bookletpdf.pdf"
# Left out of the McDonald's block: Desi Dragon Burger. The booklet prints 323.72 kcal beside macros
# that come to 249 kcal, a 30% gap, and the repo's food validator rejects a row that disagrees with
# itself. Nothing was adjusted to make it pass.

# name, aliases, serve grams, kcal, protein, carbs, fat  - all per serve, from the booklet
BLOCK = [
    ("McAloo Tikki Burger", ["aloo tikki burger", "mcaloo tikki"], 146, 340, 8.5, 50.3, 11.3),
    ("McVeggie Burger", ["mcveggie", "veg burger"], 168, 388, 10.2, 56.5, 13.8),
    ("Crispy Veggie Burger", ["crispy veg burger"], 212, 482, 9.9, 62.4, 19.8),
    ("McSpicy Paneer Burger", ["mcspicy paneer", "spicy paneer burger"], 199, 647, 20.3, 52.3, 39.5),
    ("McSpicy Paneer Wrap", ["mcspicy paneer wrap", "paneer wrap"], 250, 675, 21.0, 59.3, 39.1),
    ("McChicken Burger", ["mcchicken"], 173, 397, 15.7, 48.0, 15.7),
    ("McEgg Burger", ["mcegg", "egg burger"], 115, 263, 12.0, 31.0, 10.0),
    ("Filet-O-Fish Burger", ["filet o fish", "fish burger"], 136, 345, 15.4, 38.9, 14.2),
    ("Butter Paneer Grilled Burger", ["butter paneer burger"], 142, 382, 12.9, 44.1, 17.2),
    ("Veg McMuffin", ["veg mcmuffin", "mcmuffin"], 119, 303, 10.2, 38.9, 11.8),
    ("Pizza Puff", ["pizza mc puff", "mcpuff"], 87, 225, 5.5, 24.8, 11.4),
]

BK_SOURCE = "Burger King India nutritional information chart (per serve)"
BK_URL = "https://d1rgpf387mknul.cloudfront.net/1708846894pdfnutritionchart25thfebpdf"

# Burger King India, per serve. Rows whose published figures do not add up were left out rather
# than repaired: their fries columns carry a decimal error (273.6 g of carbohydrate in a 72 g
# serving) and a few items' energy disagrees with their own macros by more than 15%.
BK_BLOCK = [
    ("Crispy Veg Burger", ["crispy veg"], 137, 362, 8.4, 53.4, 12.8),
    ("BK Veggie Burger", ["bk veggie"], 152, 353, 12.0, 45.4, 13.6),
    ("Crunchy Veg Whopper", ["crunchy veg whopper"], 285, 681, 15.8, 97.1, 25.4),
    ("Veg Boss Whopper", ["veg boss whopper"], 318, 700, 20.1, 112.3, 18.9),
    ("Veg Masala Whopper", ["veg masala whopper"], 316, 698, 28.0, 90.0, 25.0),
    ("Paneer Royale Wrap", ["paneer royale wrap"], 234, 676, 25.3, 63.2, 35.6),
    ("Fiery Chicken Wrap", ["fiery chicken wrap"], 252, 484, 19.8, 50.6, 22.5),
    ("Chicken Whopper", ["chicken whopper"], 280, 667, 26.2, 59.1, 36.3),
    ("Chicken Boss Whopper", ["chicken boss whopper"], 286, 578, 24.0, 73.4, 21.0),
    ("Mutton Whopper", ["mutton whopper"], 292, 663, 25.6, 52.2, 39.1),
    ("Chicken Nuggets 6 Pcs", ["chicken nuggets"], 106, 256, 16.5, 21.7, 11.4),
    ("Boneless Chicken Wings 7 Pcs", ["boneless wings"], 165, 371, 29.2, 27.9, 16.0),
    ("Veg Strips 5 Pcs", ["veg strips"], 85, 247, 4.8, 30.1, 11.9),
    ("Chicken Crunchy Taco", ["crunchy taco"], 135, 262, 5.1, 24.8, 16.0),
    ("Cheese Slice", ["cheese slice"], 12, 41, 2.4, 0.5, 3.2),
]

TARGETS = ["android/app/src/main/assets/indianFoods.json", "src/data/indianFoods.json"]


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


def main() -> None:
    for target in TARGETS:
        path = Path(target)
        with path.open(encoding="utf-8", newline="") as fh:
            original = fh.read()
        foods = json.loads(original)
        known_ids = {f["id"] for f in foods}
        known_names = {f["name"].strip().lower() for f in foods}
        added = []
        rows = [("mcd_", BLOCK, MCD_SOURCE), ("bk_", BK_BLOCK, BK_SOURCE)]
        for prefix, table, source in rows:
          for name, aliases, grams, kcal, protein, carbs, fat in table:
            food_id = prefix + name.lower().replace("'", "").replace("-", "_").replace(" ", "_").replace(".", "").replace(",", "")
            if food_id in known_ids or name.lower() in known_names:
                continue
            entry = {
                "id": food_id,
                "name": name,
                "aliases": aliases,
                "category": "fast_food",
                "unitLabel": f"1 serve ({grams}g)",
                "gramsPerUnit": grams,
                "kcal": kcal,
                "protein": protein,
                "carbs": carbs,
                "fat": fat,
                "fiber": 0.0,
                "prepScalable": False,
                "source": source,
            }
            foods.append(entry)
            added.append(line_of(entry))
            known_ids.add(food_id)
            known_names.add(name.lower())
        if added:
            close = original.rindex("]")
            body = original[:close].rstrip()
            text = body + ",\r\n" + ",\r\n".join(added) + "\r\n]\r\n"
            with path.open("w", encoding="utf-8", newline="") as fh:
                fh.write(text)
        print(f"{target}: {len(foods)} foods ({len(added)} added)")


if __name__ == "__main__":
    main()
