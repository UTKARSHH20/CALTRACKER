#!/usr/bin/env python3
"""Add protein supplements sold in India, from each brand's own published figures.

Per scoop as the brand states it. Brands that publish only part of the panel are left out rather
than completed from memory - see the note at the bottom of docs/food-sources.md.
"""
import json
from pathlib import Path

SOURCE = "Brand's own published nutrition (per scoop)"

# name, aliases, scoop grams, kcal, protein, carbs, fat, flavour note
BLOCK = [
    ("MuscleBlaze Biozyme Performance Whey (Rich Chocolate)", ["biozyme", "muscleblaze biozyme"], 36, 141, 25.0, 5.6, 2.0),
    ("Nakpro Perform Whey Concentrate (Unflavoured)", ["nakpro perform", "nakpro whey"], 37, 146, 26.0, 6.2, 2.0),
    ("Nakpro Perform Whey Concentrate (Flavoured)", ["nakpro perform flavoured"], 37, 144, 24.0, 7.7, 1.9),
    ("Big Muscles Premium Gold Whey", ["bigmuscles", "premium gold whey"], 37, 136, 25.0, 5.0, 1.8),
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
        for name, aliases, grams, kcal, protein, carbs, fat in BLOCK:
            food_id = "supp_" + name.lower().replace("(", "").replace(")", "").replace(".", "").replace(" ", "_")
            if food_id in known_ids or name.lower() in known_names:
                continue
            entry = {
                "id": food_id,
                "name": name,
                "aliases": aliases,
                "category": "staples_protein",
                "unitLabel": f"1 scoop ({grams}g)",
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
