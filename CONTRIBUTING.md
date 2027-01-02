# Contributing to CALTRACKER

The most useful thing you can send is a food entry that is wrong for how the dish is actually served where you live. Say the dish, the portion, the correct figures and where the figures come from. That goes in.

## The one rule

**Cite a source or it does not go in.**

A nutrition figure needs a link or a citation in the same pull request: a label photo, a manufacturer's page, USDA FoodData Central, Open Food Facts, or a published composition table. "I think a katori of dal is about 150 kcal" is not a source. If you genuinely cannot find one, open an issue and say so rather than guessing quietly in the data.

This is not bureaucracy. The whole point of the app is that the numbers can be traced, and `docs/food-sources.md` is the file that proves it.

## Getting an issue assigned

Before asking for an issue, star the repo. It is how we tell who is serious about the project, and it is what brings more issues like these in.

Then say which issue you want in a comment on that issue. First person to ask gets it, and an issue already assigned to someone is theirs until they say otherwise.

## Labels on a pull request

Every pull request carries the same two labels as the issue it closes: `SWoC27` and the difficulty label, one of `Easy`, `Medium` or `Hard`. A maintainer adds them as soon as the pull request arrives, and you can add them yourself when you open it, which is quicker.

Name the issue in your pull request description (`Closes #32`) so the label can be matched. If your pull request closes no issue, or the issue it closes has no difficulty label, say so in the description instead of guessing a difficulty. A pull request with the wrong difficulty label is corrected, not rejected.

## Before you open a pull request

```sh
npm ci
npm run build     # type-checks, validates the food dataset, checks Android asset parity
npm test          # vitest: analytics, nutrition parser
npm run test:e2e  # playwright: logging, mess menu, offline (optional, slower)
```

`npm run build` fails if the food dataset is invalid or if `android/app/src/main/assets/indianFoods.json` has drifted from `src/data/indianFoods.json`. A green build is the bar.

If you touched `android/`, also:

```sh
cd android && ./gradlew :app:assembleDebug
```

## Adding a food

1. Add the entry to `src/data/indianFoods.json`, and mirror it into `android/app/src/main/assets/indianFoods.json`. `npm run build` will fail if the two disagree.
2. Use the fields the other entries use: `id`, `name`, `aliases`, `category`, `unitLabel`, `gramsPerUnit`, `kcal`, `protein`, `carbs`, `fat`, `fiber`, `prepScalable`.
3. `unitLabel` is how the dish is actually served, not how it is weighed. `1 katori (150ml)`, `1 idli (50g)`, `1 slice, 20 g`. `gramsPerUnit` is the weight of that one unit.
4. Add a line to `docs/food-sources.md` under the block it belongs to, naming the source and the date you added it.
5. Aliases matter. If people call it something else, add that spelling so search finds it: `sada dosai` has to reach Plain Dosa.

## Reporting a wrong macro

Open an issue with the food-correction template. You need four things: the food, what it currently says, what it should say, and a source. Without the source it stays open until someone finds one.

## Changing anything else

Anything in `engine/` is pure maths and is expected to come with a test. `engine/analytics.ts` (BMR, TDEE, EWMA, macro targets) and `engine/nutritionParser.ts` both run without a browser, so a test is cheap to write.

## What will be declined

- Food entries with no traceable source.
- Analytics or crash reporting of any kind. The app has no backend and no telemetry, and that is a feature.
- Cloud sync or accounts. Backups are the transfer mechanism, deliberately.
- Reformatting or "modernising" pull requests that do not change behaviour.

## Licence

MIT. By contributing you agree your work ships under it.
