# CALTRACKER - [Open the web app](https://utkarshh20.github.io/CALTRACKER/)

# CALTRACKER

**A calorie and macro tracker built around Indian portions: katoris, thalis and the hostel mess menu, with a barcode scan and a label photo for the packet when there is one.**

[![Preact](https://img.shields.io/badge/Preact-10-673AB8?logo=preact&logoColor=white)](#stack)
[![TypeScript](https://img.shields.io/badge/TypeScript-5.7-3178C6?logo=typescript&logoColor=white)](#stack)
[![Tailwind](https://img.shields.io/badge/Tailwind-4-06B6D4?logo=tailwindcss&logoColor=white)](#stack)
[![Android](https://img.shields.io/badge/Android-Kotlin_+_Compose-7F52FF?logo=kotlin&logoColor=white)](#android)
[![No backend](https://img.shields.io/badge/backend-none-4E9F76)](#limits)
[![License](https://img.shields.io/badge/license-MIT-2E7D32)](LICENSE)

**[Download APK](https://github.com/UTKARSHH20/CALTRACKER/releases/download/build-latest/CALTRACKER-release.apk)** · [Screenshots](#screenshots) · [Stack](#stack) · [Run locally](#run-locally)

<img width="820" src="docs/screenshots/dashboard.png" alt="CALTRACKER dashboard">

</div>

Most trackers assume packaged food. This one assumes a katori of sambar, a plate of mess rice, and a dish that costs more calories in a restaurant than at home, and it still reads a barcode or a label photo when the food does come in a packet. No server of its own, no account, no analytics. Two features do talk to someone else's: a barcode lookup asks Open Food Facts, and a label photo asks Gemini with an API key you supply, which is stored on the device and kept out of backups and exports.

## Features

| | |
| --- | --- |
| **269 Indian foods** | Idli to biryani, mess staples included. Alias search: `sada dosai` finds Plain Dosa. |
| **Portion logging** | Log by the unit it is served in (`1 idli (50g)`, `1 katori (150ml)`) or by grams. |
| **Prep-aware scaling** | Home, standard and restaurant variants; `+1 tsp ghee` adjusts the entry in place. |
| **6 one-tap combos** | Whole plates logged at once: idli-vada, masala dosa, pongal, South lunch, North dinner. |
| **Mess menu** | Set the week once, tick what was served, log every dish at its standard portion. |
| **Adaptive TDEE** | Maintenance recalculated from intake and weight trend after 10 days and 3 weigh-ins. |
| **EWMA weight trend** | Smoothed line with 3 / 7 / 14 / 30 / 90-day deltas, so water swings don't read as fat. |
| **Fasting · water · burn** | 16h timer, 250 ml water steps, manual activity or Health Connect. |
| **Barcode scan** | Point the camera at a packet. The barcode model ships inside the APK, so a scan works with the network off. |
| **Label photo** | Photograph a nutrition label; the reader fills the macros and you correct anything it got wrong. |
| **Custom foods** | Paste a nutrition label; the parser fills name, serving and all four macros. |
| **Backups** | JSON, CSV, and passphrase-encrypted AES-GCM export. Imports are validated first. |
| **Offline PWA** | Service worker precache, so it opens and logs with no network. |

## Screenshots

| Log | Quick log |
| --- | --- |
| <img width="360" src="docs/screenshots/log.png" alt="Daily log"> | <img width="360" src="docs/screenshots/quick-log.png" alt="Quick log"> |

| Mess menu | Weight trend |
| --- | --- |
| <img width="360" src="docs/screenshots/mess-menu.png" alt="Mess menu"> | <img width="360" src="docs/screenshots/weight-trend.png" alt="Weight trend"> |

| Plan | Settings |
| --- | --- |
| <img width="360" src="docs/screenshots/plan.png" alt="Plan"> | <img width="360" src="docs/screenshots/settings.png" alt="Settings"> |

**On a phone:** bottom nav, bottom-sheet logger, 390 × 844.

| First run | Dashboard | Log |
| --- | --- | --- |
| <img width="240" src="docs/screenshots/onboarding.png" alt="First run"> | <img width="240" src="docs/screenshots/mobile-dashboard.png" alt="Mobile dashboard"> | <img width="240" src="docs/screenshots/mobile-log.png" alt="Mobile log"> |

| Quick log | Mess menu |
| --- | --- |
| <img width="360" src="docs/screenshots/mobile-quick-log.png" alt="Mobile quick log"> | <img width="360" src="docs/screenshots/mobile-mess-menu.png" alt="Mobile mess menu"> |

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

## Run locally

Node.js 20 or newer.

```sh
npm ci
npm run dev        # http://localhost:5173
npm run build      # type-check, validate food data, bundle
npm test           # vitest: analytics, nutrition parser
npm run test:e2e   # playwright: logging, mess menu, offline
```

`npm run build` fails if the food dataset is invalid or if `android/app/src/main/assets/indianFoods.json` drifts from the web copy.

## Android

Kotlin and Compose, sharing the web app's model, food data and mess-menu convention. `minSdk` 26, `targetSdk` 35.

- **[Download the signed APK](https://github.com/UTKARSHH20/CALTRACKER/releases/download/build-latest/CALTRACKER-release.apk)** · [release page](https://github.com/UTKARSHH20/CALTRACKER/releases/tag/build-latest)
- **CI publishes it.** Every push that touches `android/` rebuilds, signs with a stable keystore, passes the run number as `versionCode` and republishes `build-latest`, so updates install over the top.
- **Health Connect** syncs steps and active calories, with manual entry as the fallback.

```sh
cd android
./gradlew :app:assembleDebug   # debug APK, no secrets needed
```

Release builds need four repository secrets (`CALTRACKER_KEYSTORE_BASE64`, `CALTRACKER_KEYSTORE_PASSWORD`, `CALTRACKER_KEY_ALIAS`, `CALTRACKER_KEY_PASSWORD`). The workflow fails rather than shipping a debug-signed APK.

## Limits

- No cloud sync or multi-device merge. Backups are the transfer mechanism.
- Adaptive TDEE stays locked until 10 logged days and 3 weigh-ins.
- Indian and Odia food first; anything else is a custom food.
- Saved combos, user-made recipes, CSV export and encrypted backup restore work on both web and Android.

## License
MIT