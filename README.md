<p align="center">
  <img src="docs/screenshots/dashboard.png" width="300" alt="CALTRACKER dashboard: calorie gauge with nested protein, carb and fat rings, week strip and today's mess menu">
</p>

<h1 align="center">CALTRACKER</h1>

<p align="center">
  <b>A calorie and macro tracker built around Indian portions: katoris, thalis and the hostel mess menu, not barcodes.</b><br />
  No server. No account. No analytics.
</p>

<p align="center">
  <a href="https://utkarshh20.github.io/CALTRACKER/"><img alt="Open the web app" src="https://img.shields.io/badge/open_the_web_app-live-4E9F76?style=flat-square" /></a>
  <a href="https://github.com/UTKARSHH20/CALTRACKER/releases/latest"><img alt="Download the APK" src="https://img.shields.io/badge/download-Android_APK-7F52FF?style=flat-square&logo=android&logoColor=white" /></a>
  <a href="#screenshots"><img alt="Screenshots" src="https://img.shields.io/badge/screenshots-8-4E9F76?style=flat-square" /></a>
</p>

<p align="center">
  <a href="https://github.com/UTKARSHH20/CALTRACKER/stargazers"><img alt="Stars" src="https://img.shields.io/github/stars/UTKARSHH20/CALTRACKER?style=flat-square" /></a>
  <a href="https://github.com/UTKARSHH20/CALTRACKER/releases"><img alt="Downloads" src="https://img.shields.io/github/downloads/UTKARSHH20/CALTRACKER/total?style=flat-square" /></a>
  <a href="LICENSE"><img alt="MIT licence" src="https://img.shields.io/badge/license-MIT-2E7D32?style=flat-square" /></a>
  <img alt="Android" src="https://img.shields.io/badge/Android-Kotlin_+_Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white" />
  <img alt="Web" src="https://img.shields.io/badge/Web-Preact_+_TypeScript-673AB8?style=flat-square&logo=preact&logoColor=white" />
</p>

**[Try it in your browser](https://utkarshh20.github.io/CALTRACKER/)** - nothing to install, nothing to sign up for. Or take the Android app from the [latest release](https://github.com/UTKARSHH20/CALTRACKER/releases/latest).

Most trackers assume packaged food and a barcode. This one assumes a katori of sambar, a plate of mess rice, and a dish that costs more calories in a restaurant than at home. Your logs live in the browser or on the phone, and nothing is sent anywhere.

## Features

| | |
| --- | --- |
| **4,800+ foods** | 363 hand-curated dishes, portions and cuts, plus 4,525 barcoded Indian packaged products from Open Food Facts. Alias search: `sada dosai` finds Plain Dosa. |
| **Portion logging** | Log by the unit it is served in (`1 idli (50g)`, `1 katori (150ml)`) or by grams. |
| **Prep-aware scaling** | Home, standard and restaurant variants; `+1 tsp ghee` adjusts the entry in place. |
| **6 one-tap combos** | Whole plates logged at once: idli-vada, masala dosa, pongal, South lunch, North dinner. |
| **Mess menu** | Set the week once, tick what was served, log every dish at its standard portion. |
| **Adaptive TDEE** | Maintenance recalculated from intake and weight trend after 10 days and 3 weigh-ins. |
| **EWMA weight trend** | Smoothed line with 3 / 7 / 14 / 30 / 90-day deltas, so water swings don't read as fat. |
| **Fasting · water · burn** | 16h timer, 250 ml water steps, manual activity or Health Connect. |
| **Custom foods** | Paste a nutrition label; the parser fills name, serving and all four macros. |
| **Backups** | JSON, CSV, and passphrase-encrypted AES-GCM export. Imports are validated first. |
| **Offline PWA** | Service worker precache, so it opens and logs with no network. |

## Screenshots

| Dashboard | Quick log |
| --- | --- |
| <img src="docs/screenshots/dashboard.png" width="260" alt="Dashboard with calorie gauge and macro rings"> | <img src="docs/screenshots/quick-log.png" width="260" alt="Quick log sheet with portion presets and one-tap combos"> |

| Mess menu | Weight trend |
| --- | --- |
| <img src="docs/screenshots/mess-menu.png" width="260" alt="Weekly mess menu with one-tap logging per dish"> | <img src="docs/screenshots/weight-trend.png" width="260" alt="EWMA weight trend with 3, 7, 14, 30 and 90 day deltas"> |

**On a phone:** bottom nav, bottom-sheet logger, 390 × 844.

| First run | Log |
| --- | --- |
| <img src="docs/screenshots/mobile-dashboard.png" width="200" alt="Android dashboard"> | <img src="docs/screenshots/mobile-log.png" width="200" alt="Android log screen"> |

| Quick log | Mess menu |
| --- | --- |
| <img src="docs/screenshots/mobile-quick-log.png" width="200" alt="Android quick log sheet"> | <img src="docs/screenshots/mobile-mess-menu.png" width="200" alt="Android mess menu"> |

## Stack

| Layer | Choice |
| --- | --- |
| UI | Preact 10, hooks only, no router |
| Language | TypeScript 5.7, `strict` |
| Styling | Tailwind CSS v4, CSS variables for theming |
| Storage | IndexedDB on web, `SharedPreferences` on Android |
| Charts | Hand-written SVG, no chart library |
| Tests | Vitest for the engine, Playwright for browser flows |
| Android | Kotlin, Jetpack Compose, Material 3, Health Connect |
| Runtime deps | `preact`. That is the whole list. |

## How it works

- **No backend.** `db/storage.ts` wraps IndexedDB (6 object stores); `App.tsx` holds session state.
- **Pure maths.** BMR, TDEE, EWMA and macro targets in `engine/analytics.ts`, tested without a browser.
- **Search and parsing.** `engine/search.ts` for aliases and gram scaling, `engine/nutritionParser.ts` for label text.
- **Generated service worker.** A Vite plugin hashes `dist/` and rewrites the precache manifest, so each build invalidates the old cache.
- **Strict CSP.** `default-src 'self'`, `connect-src 'self'`, `form-action 'none'`.
- **Food data.** Every entry traces to a source; [docs/food-sources.md](docs/food-sources.md) lists them block by block.

## Run locally

Node.js 20 or newer.

```sh
npm ci
npm run dev # http://localhost:5173
npm run build # type-check, validate food data, bundle
npm test # vitest: analytics, nutrition parser
npm run test:e2e # playwright: logging, mess menu, offline
```

`npm run build` fails if the food dataset is invalid or if `android/app/src/main/assets/indianFoods.json` drifts from the web copy.

## Android

Kotlin and Compose, sharing the web app's model, food data and mess-menu convention. `minSdk` 26, `targetSdk` 35.

- **[Latest release](https://github.com/UTKARSHH20/CALTRACKER/releases/latest)** - install it over an existing install; logs, weights and settings stay on the device.
- **CI publishes it.** Every push that touches `android/` rebuilds, signs with a stable keystore, passes the run number as `versionCode` and republishes the rolling `build-latest` tag, so updates install over the top.
- **Health Connect** syncs steps and active calories, with manual entry as the fallback.

```sh
cd android
./gradlew :app:assembleDebug # debug APK, no secrets needed
```

Release builds need four repository secrets (`CALTRACKER_KEYSTORE_BASE64`, `CALTRACKER_KEYSTORE_PASSWORD`, `CALTRACKER_KEY_ALIAS`, `CALTRACKER_KEY_PASSWORD`). The workflow fails rather than shipping a debug-signed APK.

## Limits

- No cloud sync or multi-device merge. Backups are the transfer mechanism.
- Adaptive TDEE stays locked until 10 logged days and 3 weigh-ins.
- Indian and Odia food first; anything else is a custom food.
- Saved combos, user-made recipes, CSV export and encrypted backup restore work on both web and Android.

## Contributing

Issues and pull requests are welcome. The most useful reports are food entries that are wrong for how the dish is actually served where you live - say the dish, the portion and the correct figures, and it goes in.

Before opening a PR:

```sh
npm ci && npm run build && npm test
```

`npm run build` validates the food dataset and the Android asset parity, so a green build is the bar. If you are changing a food figure, add the source to [docs/food-sources.md](docs/food-sources.md) in the same PR.

## License

MIT
