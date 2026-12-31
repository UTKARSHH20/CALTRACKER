#!/usr/bin/env python3
"""Add Indian packaged biscuits, snacks and drinks from Open Food Facts (PackSense India release).

Open Food Facts is crowd-sourced: the file contains mislabelled products, products filed in the
wrong category, and rows whose energy disagrees with their own macros. So nothing is imported
wholesale. A row is kept only when all of these hold:

  * it has a brand from the curated list below and a product name of at least two words;
  * it carries energy, protein, carbohydrate and fat per 100 g or 100 ml;
  * its energy agrees with its macros within the same tolerance the repo's food validator uses;
  * its values are physically possible for a food (energy <= 900 kcal, each macro <= 100 g);
  * a "zero"/"diet"/"sugar free" product does not report more than 2 g of carbohydrate;
  * its name, once the brand and the pack size are stripped, is not already in the food list and
    not already kept from an earlier row.

Every kept entry records the barcode it came from, so any figure can be checked on Open Food Facts.

Licence: Open Food Facts data is ODbL 1.0 (database) and DbCL 1.0 (contents). Attribution and the
notice are in docs/food-sources.md.

With --all it keeps every usable Indian packaged product in the file, not just snacks and drinks.

Usage: python3 scripts/import-openfoodfacts.py <csv path> [--all]
"""
import csv
import json
import re
import sys
from collections import Counter
from pathlib import Path

TARGETS = ["android/app/src/main/assets/indianFoods.json", "src/data/indianFoods.json"]
SOURCE = "Open Food Facts (ODbL), India pack data, barcode {}"

BISCUIT_BRANDS = r"(parle|britannia|sunfeast|oreo|bisk farm|anmol|priya|unibic|mcvities|mcvitie|dukes|karachi|nutrichoice|good day|hide ?& ?seek|bourbon|milano|little hearts|tiger|monaco|krackjack|50 ?-? ?50|dark fantasy|marie)"
SNACK_BRANDS = r"(lay'?s|kurkure|bingo|haldiram|bikaji|too yumm|uncle chipps|balaji|pratap|yellow diamond|cornitos|act ?ii|jabsons)"
DRINK_BRANDS = r"(coca[- ]?cola|coke|pepsi|sprite|thums up|limca|fanta|mirinda|7up|mountain dew|real|tropicana|frooti|slice|maaza|sting|red bull|gatorade|powerade|amul|mother dairy|paper boat|b natural|minute maid|nescafe|bru|tata tea|lipton|tetley|rasna|bournvita|horlicks|boost|complan|appy|bisleri|kinley|himalayan|bailley)"
ALL_BRANDS = "|".join([BISCUIT_BRANDS, SNACK_BRANDS, DRINK_BRANDS])

JUNK = re.compile(r"(test|dummy|sample|unknown|gift|combo|hamper|pack of)", re.I)
DRINKISH = re.compile(r"(drink|juice|nectar|cola|soda|water|tea|coffee|shake|lassi|buttermilk|smoothie|energy|sports|malt|powder|concentrate|syrup|squash)", re.I)
SNACKISH = re.compile(r"(biscuit|cookie|wafer|cracker|chip|crisp|namkeen|bhujia|mixture|murukku|popcorn|rusk|toast|khakhra|papad|sev|peanut|chikki)", re.I)
SIZE = re.compile(r"\b\d+(\.\d+)?\s*(g|gm|gms|kg|ml|l|mg|pcs?|pieces?|pack|rs|inr|x)\b", re.I)
LIGHT = re.compile(r"(zero|diet|sugar ?free|no sugar)", re.I)


def norm(text: str) -> str:
    text = SIZE.sub(" ", text.lower())
    text = re.sub(r"[^a-z0-9 ]+", " ", text)
    return re.sub(r"\s+", " ", text).strip()


def clean_name(raw: str, brand: str) -> str:
    """The product, without the brand repeated and without the pack size."""
    name = SIZE.sub(" ", raw).strip(" -,")
    name = re.sub(r"\s{2,}", " ", name)
    brand_words = {w for w in norm(brand).split() if len(w) > 2}
    words = name.split()
    while words and norm(words[0]) in brand_words:
        words.pop(0)
    name = " ".join(words).strip(" -,")
    return name if len(name) >= 4 else raw.strip()


def num(value):
    try:
        return float(str(value).replace(",", "."))
    except (TypeError, ValueError):
        return None


CATEGORY_MAP = {
    "Milk and yogurt": "staples_protein",
    "Cheese": "staples_protein",
    "Legumes": "staples_protein",
    "Eggs": "staples_protein",
    "Meat": "staples_protein",
    "Fish and seafood": "staples_protein",
    "Cereals": "pan_indian",
    "Bread": "pan_indian",
    "Breakfast cereals": "pan_indian",
    "Fats": "pan_indian",
}


def category_for(group: str, keep_all: bool) -> str:
    if not keep_all:
        return "snacks_beverages"
    return CATEGORY_MAP.get(group, "snacks_beverages")


def main(csv_path: str) -> None:
    keep_all = "--all" in sys.argv
    foods = json.loads(Path(TARGETS[0]).read_text())
    known = {norm(f["name"]) for f in foods}
    kept, rejected, seen, seen_families = [], Counter(), set(), set()

    with open(csv_path, newline="", encoding="utf-8") as fh:
        for row in csv.DictReader(fh):
            raw = (row.get("product_name") or "").strip()
            brand = (row.get("brands") or "").split(",")[0].strip()
            kcal = num(row.get("energy_kcal"))
            protein, carbs, fat = num(row.get("proteins")), num(row.get("carbohydrates")), num(row.get("fat"))
            per = (row.get("nutrition_per") or "").strip().lower()

            if not raw or len(raw) < 4:
                rejected["no usable name"] += 1
                continue
            if JUNK.search(raw):
                rejected["junk name"] += 1
                continue
            if not brand or (not keep_all and not re.search(ALL_BRANDS, brand, re.I)):
                rejected["brand not on the list"] += 1
                continue
            if None in (kcal, protein, carbs, fat):
                rejected["incomplete macros"] += 1
                continue
            if per not in ("100g", "100ml"):
                rejected["not per 100 g or 100 ml"] += 1
                continue
            if not (0 < kcal <= 900) or not (0 <= protein <= 100) or not (0 <= carbs <= 100) or not (0 <= fat <= 100):
                rejected["impossible values"] += 1
                continue
            expected = 4 * protein + 4 * carbs + 9 * fat
            if abs(kcal - expected) > max(18, 0.14 * expected):
                rejected["energy disagrees with macros"] += 1
                continue
            # A row with no energy at all is a brewed or dry-leaf entry that would log as free food.
            if kcal < 1 and not LIGHT.search(raw):
                rejected["no energy at all"] += 1
                continue
            if LIGHT.search(raw) and carbs > 2:
                rejected["'zero' product with sugar in it"] += 1
                continue

            name = clean_name(raw, brand)
            kind = "drink" if DRINKISH.search(name) else ("snack" if SNACKISH.search(name) else None)
            if kind is None and not keep_all:
                rejected["not a snack or drink by name"] += 1
                continue
            # A single generic word ("DOSA", "CHIPS") is not a product: it collides with the
            # hand-written dishes in search and tells the user nothing about what they are logging.
            if len(norm(name).split()) < 2:
                rejected["name is one generic word"] += 1
                continue
            key = norm(name)
            if key in known:
                rejected["already in the food list"] += 1
                continue
            # Crowd data lists the same product many times over (a 300 ml can, a 750 ml bottle, a
            # 2 l bottle of the same cola). One row per product family, so a search for "coke" does
            # not return five identical entries.
            # Singularise so "soya chunk" and "soya chunks" are one family, not two rows.
            words = [w[:-1] if len(w) > 3 and w.endswith("s") else w for w in key.split()[:3]]
            family = norm(brand).split(" ")[0] + "|" + " ".join(words)
            if key in seen or family in seen_families:
                rejected["duplicate in the file"] += 1
                continue
            seen.add(key)
            seen_families.add(family)
            kept.append({
                "kind": kind or "other", "brand": brand, "name": name, "per": per,
                "category": category_for(row.get("pnns_groups_2") or "", keep_all),
                "group": row.get("pnns_groups_2") or "unknown",
                "kcal": kcal, "protein": protein, "carbs": carbs, "fat": fat,
                "fiber": num(row.get("fiber")) or 0.0, "code": row.get("code"),
            })

    print(f"kept {len(kept)} " + str(dict(Counter(k['kind'] for k in kept))))
    print("by group: " + str(dict(Counter(k['group'] for k in kept).most_common(20))))
    print(f"rejected {sum(rejected.values())}")
    for reason, count in rejected.most_common():
        print(f"   {count:6d}  {reason}")

    for target in TARGETS:
        path = Path(target)
        with path.open(encoding="utf-8", newline="") as fh:
            original = fh.read()
        foods = json.loads(original)
        ids = {f["id"] for f in foods}
        added = []
        for item in kept:
            base = "off_" + re.sub(r"[^a-z0-9]+", "_", item["name"].lower()).strip("_")[:48]
            food_id, n = base, 2
            while food_id in ids:
                food_id = f"{base}_{n}"
                n += 1
            ids.add(food_id)
            entry = {
                "id": food_id,
                "name": item["name"],
                "aliases": [item["brand"].lower()],
                "category": item["category"],
                "unitLabel": "100 ml" if item["per"] == "100ml" else "100 g",
                "gramsPerUnit": 100,
                "kcal": round(item["kcal"]),
                "protein": round(item["protein"], 1),
                "carbs": round(item["carbs"], 1),
                "fat": round(item["fat"], 1),
                "fiber": round(item["fiber"], 1),
                "prepScalable": False,
                "source": SOURCE.format(item["code"]),
            }
            foods.append(entry)
            added.append(entry)
        if added:
            close = original.rindex("]")
            body = original[:close].rstrip()
            lines = []
            for f in added:
                parts = []
                for key, value in f.items():
                    if isinstance(value, list):
                        parts.append(f'"{key}": [' + ", ".join(json.dumps(v, ensure_ascii=False) for v in value) + "]")
                    elif isinstance(value, str):
                        parts.append(f'"{key}": ' + json.dumps(value, ensure_ascii=False))
                    else:
                        parts.append(f'"{key}": ' + json.dumps(value))
                lines.append("  { " + ", ".join(parts) + " }")
            text = body + ",\r\n" + ",\r\n".join(lines) + "\r\n]\r\n"
            with path.open("w", encoding="utf-8", newline="") as fh:
                fh.write(text)
        print(f"{target}: {len(foods)} foods ({len(added)} added)")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "/downloads/india_products_openfoodfacts-3d21d212.csv")
