#!/usr/bin/env python3
"""Add Amul dairy products from the figures Amul publishes for each product.

Every row below is read from the product's own information page on amul.com, at the serving that
page states (per 100 g, per 100 ml, or per the pack's serving). Nothing is derived by arithmetic and
nothing is guessed.

Appends to both copies of indianFoods.json in the file's own style, skipping anything already there.
"""
import json
from pathlib import Path

SOURCE = "Amul product information page (amul.com), published label figures"
URLS = {
    "Amul High Protein Paneer": "http://www.amul.com/products/amul-HP-tin-paneer-info.php",
    "Amul Malai Paneer (Tin)": "https://amul.com/products/amul-tinpaneer-info.php",
    "Amul Fresh Paneer": "http://www.amul.com/products/amul-freshpaneer-info.php",
    "Amul Protein Lassi (Plain)": "http://www.amul.com/products/amul-protein-lassi-plain-info.php",
    "Amul Gold Full Cream Milk": "https://amul.com/products/amul-gold-special-info.php",
    "Amul Taaza Full Cream Milk": "https://www.amul.com/products/amul-taazafullcream-milk-info.php",
}

# name, aliases, category, unitLabel, gramsPerUnit, kcal, protein, carbs, fat
BLOCK = [
    ("Amul High Protein Paneer", ["high protein paneer", "hp paneer"], "staples_protein", "100 g", 100, 170, 25.0, 4.0, 6.0),
    ("Amul Malai Paneer (Tin)", ["tin paneer", "malai paneer"], "staples_protein", "100 g", 100, 234, 12.0, 1.6, 20.0),
    ("Amul Fresh Paneer", ["amul paneer", "fresh paneer"], "staples_protein", "100 g", 100, 296, 20.0, 4.5, 22.0),
    ("Amul Protein Lassi (Plain)", ["protein lassi", "lassi"], "staples_protein", "1 bottle (200 ml)", 200, 107, 15.0, 12.0, 1.7),
    ("Amul Gold Full Cream Milk", ["amul gold", "full cream milk"], "staples_protein", "100 ml", 100, 87, 3.2, 5.0, 6.0),
    ("Amul Taaza Full Cream Milk", ["amul taaza", "full cream milk pouch"], "staples_protein", "1 glass (200 ml)", 200, 130, 7.0, 10.0, 6.6),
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
        for name, aliases, category, label, grams, kcal, protein, carbs, fat in BLOCK:
            food_id = "amul_" + name.lower().replace("amul ", "").replace("(", "").replace(")", "").replace(".", "").replace(" ", "_")
            if food_id in known_ids or name.lower() in known_names:
                continue
            entry = {
                "id": food_id,
                "name": name,
                "aliases": aliases,
                "category": category,
                "unitLabel": label,
                "gramsPerUnit": grams,
                "kcal": kcal,
                "protein": protein,
                "carbs": carbs,
                "fat": fat,
                "fiber": 0.0,
                "prepScalable": False,
                "source": SOURCE,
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
