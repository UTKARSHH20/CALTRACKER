"""Generate shared/mess-week.json from the transcribed week in MessMenu.kt.

The Android app has the KP-25(J) week as Kotlin; the web app needs the same dishes to show the
same week. Rather than keep two transcriptions, the JSON is generated from the one that already
exists, and both a Kotlin test and a web test check their own view against it, so a change to one
side without the other fails a build.
"""
import json, re, pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent
SRC = ROOT / 'android/app/src/main/java/com/onlynaren/openmycaltracker/data/MessMenu.kt'
OUT = ROOT / 'shared/mess-week.json'

src = SRC.read_text()
split_block = src[src.index('MACRO_SPLIT'):]
SPLIT = {k: [float(x) for x in v.split(',')] for k, v in
         re.findall(r'"(\w+)" to doubleArrayOf\(([\d.,\s]+)\)', split_block)}

def round1(x):
    return round(x * 10) / 10 if x >= 0 else -round(-x * 10) / 10

def dish(name, kcal, kind, unit):
    s = SPLIT[kind]
    return {
        "name": name, "kcal": kcal,
        "protein": round1(kcal * s[0] / 4.0),
        "carbs": round1(kcal * s[1] / 4.0),
        "fat": round1(kcal * s[2] / 9.0),
        "unit": unit,
    }

DAY_FN = ['monday','tuesday','wednesday','thursday','friday','saturday','sunday']
week = {}
for idx, fn in enumerate(DAY_FN):
    start = src.index(f'private fun {fn}()')
    end = src.index('\n    private fun ', start + 10) if fn != 'sunday' else src.index('\n    fun customDish', start)
    body = src[start:end]
    meals = {}
    for meal_key in ['breakfast', 'lunch', 'snacks', 'dinner']:
        m = re.search(r'"%s" to MessMeal\((.*?)\n            \)' % meal_key, body, re.S)
        if not m:
            continue
        block = m.group(1)
        meal = {"dishes": []}
        rice = re.search(r'rice = rice\("[^"]*", "([^"]+)", (\d+)(?:, "([^"]+)")?\)', block)
        if rice:
            meal["rice"] = dish(rice.group(1), int(rice.group(2)), "rice", rice.group(3) or "1 plate")
        roti = re.search(r'roti = roti\("[^"]*"(?:, (\d+))?(?:, "([^"]+)")?\)', block)
        if roti:
            kcal = int(roti.group(1)) if roti.group(1) else 120
            meal["roti"] = dish("Roti", kcal, "roti", roti.group(2) or "2 roti")
        for name, kcal, kind, unit in re.findall(r'dish\("[^"]*", "([^"]+)", (\d+), "(\w+)"(?:, "([^"]+)")?\)', block):
            meal["dishes"].append(dish(name, int(kcal), kind, unit or "1 serving"))
        meals[meal_key] = meal
    week[str(idx)] = meals

OUT.write_text(json.dumps(week, indent=2) + "\n")

def meal_kcal(m):
    total = sum(d["kcal"] for d in m["dishes"])
    for k in ("rice", "roti"):
        if k in m: total += m[k]["kcal"]
    return total

for idx in sorted(week, key=int):
    total = sum(meal_kcal(m) for m in week[idx].values())
    counts = {k: len(m["dishes"]) for k, m in week[idx].items()}
    print(DAY_FN[int(idx)], "day total", total, counts)
print("written", OUT, OUT.stat().st_size, "bytes")
