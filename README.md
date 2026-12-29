<div align="center">

# CALTRACKER

**An offline-first calorie and macro tracker built around Indian food, mess menus and home portions.**

[![Preact](https://img.shields.io/badge/Preact-10-673AB8?logo=preact&logoColor=white)](https://preactjs.com)
[![TypeScript](https://img.shields.io/badge/TypeScript-5.7-3178C6?logo=typescript&logoColor=white)](https://www.typescriptlang.org)
[![Vite](https://img.shields.io/badge/Vite-6-646CFF?logo=vite&logoColor=white)](https://vite.dev)
[![Tailwind CSS](https://img.shields.io/badge/Tailwind_CSS-4-06B6D4?logo=tailwindcss&logoColor=white)](https://tailwindcss.com)
[![Kotlin](https://img.shields.io/badge/Android-Kotlin_+_Compose-7F52FF?logo=kotlin&logoColor=white)](android/)
[![License: MIT](https://img.shields.io/badge/License-MIT-2E7D32.svg)](LICENSE)
[![No backend](https://img.shields.io/badge/backend-none_local_only-4E9F76.svg)](#privacy-and-your-data)

[Web app](#run-the-web-app) · [Android APK](#android-app) · [Screenshots](#screenshots) · [Architecture](#how-it-is-built) · [Food data](#food-data)

</div>

---

CALTRACKER answers one question: *what did I actually eat today, in portions I actually serve myself?* Most trackers are built around Western packaged food and a barcode scanner. This one is built around a katori of sambar, a plate of rice, the hostel mess menu for Tuesday, and the fact that the same dish is a different number of calories at home than in a restaurant.

It is a single-page Preact app that stores everything in the browser, plus a native Android app that mirrors the same data model on the device. There is no server, no account, and no analytics. Nothing leaves the phone or the browser unless you export it yourself.

## Preview

![Dashboard](docs/screenshots/dashboard.png)

## What it does

| | |
| --- | --- |
| **Portion-based logging** | Every food carries a unit that matches how it is served (`1 idli (50g)`, `1 katori (150ml)`, `1 plate (380g)`) and a grams-per-unit weight, so you can log either the unit or an exact gram amount. |
| **Prep-aware scaling** | Dishes flagged as prep-scalable carry three variants, home, standard and restaurant, with different oil and ghee loads. One tap on `+1 tsp Ghee` adjusts the entry without re-entering anything. |
| **269-food library** | South Indian breakfasts and sides, rice meals, pan-Indian dishes, fast food, snacks and drinks, staples and protein. Aliases are searchable (`sada dosai` finds Plain Dosa). |
| **1-tap combos** | Six preset plates (idli-vada breakfast, masala dosa set, South Indian lunch meals, North Indian dinner, and more) log every component at once, grouped as one meal. |
| **Mess menu** | Build a weekday mess menu once, then tick the dishes that were actually served and log the lot. The web app and the Android app store the menu the same way, with Monday as day zero, so a menu means the same day in both. |
| **Adaptive expenditure** | After 10 logged days and 3 weigh-ins, a weekly check-in recalculates your maintenance calories from intake and the weight trend instead of leaving you on a static formula. |
| **Weight trend** | Scale weight is smoothed with an EWMA so daily water swings do not read as fat loss, with 3, 7, 14, 30 and 90-day deltas and a per-week rate. |
| **Day states** | Days can be logged normally, partially logged or fasted. Partial days are excluded from the expenditure estimate instead of quietly skewing it. |
| **Fasting timer, water, burn** | A 16h default fasting timer, water in 250 ml steps, and manual active-calorie and step entry (or Health Connect sync on Android). |
| **Custom foods** | Paste a nutrition label as text (`Chicken breast 100g: 165 calories, 31g protein, 3.6g fat, 0g carbs`) and the parser fills name, serving size and all four macros. |
| **Backups that survive** | JSON export, CSV export for spreadsheets, and optional AES-GCM encrypted export with a passphrase. Imports are validated before anything is written. |
| **Installable and offline** | A service worker precaches the whole build, so the app opens and works with no network at all. |

## Screenshots

**Logging a day.** The log tab is a timeline: meal groups by hour, per-meal macro totals, water, fasting timer and day status, all on one screen.

![Daily log](docs/screenshots/log.png)

**Finding food.** Search runs over names, aliases and categories. Results show the serving unit and macros per serving before you commit.

![Quick log](docs/screenshots/quick-log.png)

**Mess menu.** Build the weekday menu once, tick what was actually served, and log every selected dish at its standard portion in one go.

![Mess menu](docs/screenshots/mess-menu.png)

**Weight trend.** Scale weigh-ins as dots, the EWMA trend as a line, and change over five windows.

![Weight trend](docs/screenshots/weight-trend.png)

**Plan.** Goal, rate, diet style, protein level and calorie floor, plus the profile the BMR and expenditure estimates are computed from.

![Plan](docs/screenshots/plan.png)

**Settings.** Theme, accent, density, desktop width, starting state, backup and the Android download.

![Settings](docs/screenshots/settings.png)

### On a phone

The same app is a PWA with a bottom navigation bar, a bottom-sheet logger and safe-area padding. Screenshots below are the installed app at 390 × 844.

| First run | Dashboard | Log |
| --- | --- | --- |
| ![First run setup](docs/screenshots/onboarding.png) | ![Mobile dashboard](docs/screenshots/mobile-dashboard.png) | ![Mobile log](docs/screenshots/mobile-log.png) |

| Quick log | Mess menu |
| --- | --- |
| ![Mobile quick log](docs/screenshots/mobile-quick-log.png) | ![Mobile mess menu](docs/screenshots/mobile-mess-menu.png) |

## How it is built

```
Preact components  ->  engine/ (pure functions)  ->  db/storage.ts  ->  IndexedDB
        ^                                                                    |
        +-------------------------  App.tsx state  <-------------------------+
```

- **No backend, no API, no auth.** The app is a static bundle. `db/storage.ts` wraps IndexedDB with six object stores (`logs`, `day_meta`, `weights`, `custom_foods`, `recipes`, `kv`) behind a small promise API, and `App.tsx` holds the loaded state for the session.
- **The maths is separated from the UI.** `engine/analytics.ts` holds BMR, activity multipliers, the EWMA trend, the adaptive expenditure estimate and macro targets as pure functions, which is why they are unit-tested without a browser.
- **Parsing and search are their own modules.** `engine/nutritionParser.ts` turns label text into macros; `engine/search.ts` handles aliasing, category filtering and gram scaling.
- **The service worker is generated, not hand-maintained.** A Vite plugin (`vite.config.ts`) walks `dist/`, hashes every file, rewrites `public/sw.js` with the precache manifest and a content-derived cache name, so a new build invalidates the old cache by itself.
- **The page ships a strict CSP.** `index.html` sets `default-src 'self'` with no `connect-src` beyond self, no inline scripts, and `form-action 'none'`, so an accidental third-party call fails loudly in development.

### Tech stack

| Layer | Choice |
| --- | --- |
| UI | Preact 10 with `@preact/preset-vite`, hooks only, no router |
| Language | TypeScript 5.7, `strict`, `noEmit` |
| Styling | Tailwind CSS v4 via `@tailwindcss/vite`, plus CSS variables for theming |
| Storage | IndexedDB (web), `SharedPreferences` (Android) |
| Charts | Hand-written SVG components in `components/Charts.tsx`, no chart library |
| Tests | Vitest for the engine, Playwright for the browser flows |
| Android | Kotlin, Jetpack Compose, Material 3, Health Connect client |

Runtime dependencies: `preact`. That is the whole list.

## Run the web app

Node.js 20 or newer.

```sh
npm ci
npm run dev          # http://localhost:5173
```

Build and verify:

```sh
npm run build        # type-check, validate the food dataset, bundle to dist/
npm test             # vitest: analytics and nutrition parser
npm run test:e2e     # playwright: layout, mess menu, offline behaviour
```

`npm run build` fails on purpose if the food dataset is invalid or if `android/app/src/main/assets/indianFoods.json` drifts from the web dataset. `npm run test:e2e` needs Playwright's Chromium (`npx playwright install chromium`) or a local Chrome install.

## Project layout

```
src/
  App.tsx                 tab shell, state, persistence calls
  components/             Dashboard, Log, Plan, More, QuickLogModal, MessTools, Charts, ProfileSetup
  engine/                 analytics, nutrition parser, search, date helpers (+ __tests__)
  db/                     IndexedDB wrapper, AES-GCM backup crypto
  data/                   indianFoods.json, combos.ts, source CSV
android/                  Kotlin + Compose app, mirrors the web data model
scripts/validate-foods.mjs   dataset integrity check, run in every build
e2e/                      Playwright specs
docs/                     screenshots and the offline case study
public/                   manifest, icons, service worker, headers
```

## Food data

The dataset lives in `src/data/indianFoods.json` and is mirrored byte-for-byte into the Android assets. `scripts/validate-foods.mjs` runs on every build and enforces:

- unique ids, a name, a unit label and a positive grams-per-unit for every row,
- non-negative kcal, protein, carbs and fat,
- `kcal` consistent with `4P + 4C + 9F` within a 14% tolerance,
- the Android copy matching the web copy exactly.

Imported rows whose supplied values fall outside the tolerance are reported as warnings and kept as supplied rather than silently corrected, so the discrepancy stays visible. The current build validates 269 entries and flags the supplied granola and blueberry shake rows for review.

## Android app

The native app is a Kotlin and Jetpack Compose build with its own screens and its own store, sharing the same model, the same food data and the same mess-menu convention.

- **Download:** [latest release](https://github.com/UTKARSHH20/CALTRACKER/releases/latest) · [direct APK](https://github.com/UTKARSHH20/CALTRACKER/releases/latest/download/CALTRACKER-release.apk)
- **One rolling release.** Every push to `main` that touches `android/` rebuilds the APK and republishes the same `build-latest` release with the asset `CALTRACKER-release.apk`.
- **Updates install over the top.** The signing key is stable and the workflow passes the run number as `versionCode`, so Android accepts each build as an update and your data stays. After the first manual install, the app checks the GitHub releases API on launch and offers the new build when it is newer than the installed package.
- **Health Connect.** Steps and active calories can sync from Health Connect instead of being typed in by hand, and fall back to manual entry when it is unavailable.

### Build it yourself

Open `android/` in Android Studio with JDK 17, Android SDK Platform 35 and the build tools installed, or use the wrapper:

```sh
cd android
./gradlew :app:assembleDebug        # debug APK, no secrets needed
```

The application id is `com.utkarshh20.caltracker`, `minSdk` 26, `targetSdk` 35.

### Signing a release

Android only installs an update when the new APK carries the same key and a higher `versionCode`. The workflow therefore refuses to publish without a persistent keystore and fails the job instead of shipping another debug-signed APK.

```sh
keytool -genkeypair -v -keystore caltracker-release.keystore \
  -alias caltracker -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 caltracker-release.keystore > caltracker-release.keystore.b64
```

Add four repository secrets (`CALTRACKER_KEYSTORE_BASE64`, `CALTRACKER_KEYSTORE_PASSWORD`, `CALTRACKER_KEY_ALIAS`, `CALTRACKER_KEY_PASSWORD`) and the workflow handles the rest. Keep the keystore safe: losing it means future builds can no longer be installed over the app people already have. A local `:app:assembleRelease` expects `CALTRACKER_KEYSTORE_PATH` plus the same alias and passwords as environment variables.

## Privacy and your data

- **Everything is local.** Logs, weights, custom foods, recipes, plans and settings live in IndexedDB in your browser and in `SharedPreferences` on Android. There is no account, no sync server and no telemetry.
- **No permissions on the web.** The page requests none, and the CSP forbids outbound connections, so the app cannot phone home even if a dependency wanted to.
- **Storage is requested as persistent** where the browser supports it, so the origin is less likely to be evicted. The Settings screen shows the current usage and whether the grant was given.
- **You own the exit.** Export JSON (optionally passphrase-encrypted), export CSV, or import a backup on another device. Encrypted backups can be restored in the web app only; the Android app tells you so rather than pretending the import worked.
- **Web and Android differ slightly by design.** Mess menu and meal logging exist in both. Saved combos and CSV export are web-only.

## Known limitations

- No cloud sync and no multi-device merge. Backups are the transfer mechanism.
- The adaptive expenditure estimate needs 10 fully logged days and 3 weigh-ins before it unlocks; until then the app shows the formula baseline and says so.
- The dataset is Indian and Odia food first. Anything else has to be added as a custom food.
- Version `0.1.0`. The web app has no router, so deep links to a tab are not supported.

## License

MIT. CALTRACKER is based on [OpenMyCalTracker](https://github.com/onlynaren/OpenMyCalTracker) by [@onlynaren](https://github.com/onlynaren), and the original copyright notice is retained in [LICENSE](LICENSE).
