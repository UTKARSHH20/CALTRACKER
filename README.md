# CALTRACKER

An offline-first Indian food and nutrition tracker for everyday meals and mess menus.

## Features

- 240 food entries, including Indian dishes and the supplied branded and Odia food table
- Portion-based calorie and macro logging
- Editable weekday mess menus and one-tap logging of selected portions on the web
- Protein cost rankings using editable local prices
- Weight trends, adaptive TDEE check-ins, and local data export
- Installable web app and a native Android app

## Run the web app

Install Node.js and npm, then run

```sh
npm ci
npm run dev
```

Create and check a production build with

```sh
npm run build
npm test
npm run test:e2e
```

Browser tests require Playwright's Chromium browser. The production web build is in `dist/`.

## Download Android APK

Download the latest built Android APK directly from the **Releases** section on the right side of this repository:

- [Latest Release (CALTRACKER-debug.apk)](https://github.com/UTKARSHH20/CALTRACKER/releases/latest)
- Direct download: `https://github.com/UTKARSHH20/CALTRACKER/releases/latest/download/CALTRACKER-debug.apk`

All food logs, weights, custom foods, plans, and settings are saved locally on your device (`SharedPreferences` with Android auto-backup enabled). You can also use **Export JSON / Import JSON** in Settings to back up or transfer your data between the web app and Android app.

## Build the Android APK

Open the `android/` folder in Android Studio. Use JDK 17 and install Android SDK Platform 35 and the Android build tools when prompted. The Gradle wrapper is included.

From PowerShell in `android/` run

```powershell
.\gradlew.bat :app:assembleDebug
```

The test APK is generated at `android/app/build/outputs/apk/debug/app-debug.apk`. You can also build an APK from Android Studio's Build menu. The Android application is named CALTRACKER and uses the application ID `com.utkarshh20.caltracker`.

The native app has its own interface and feature implementation. The web mess-menu and price-ranking screens are currently web features.

## Food data

The web dataset is in `src/data/indianFoods.json`. The Android asset mirrors it at `android/app/src/main/assets/indianFoods.json`. The original supplied CSV is preserved in `src/data/food-macro-table.csv`.

Imported values and notes are retained. The build reports calorie and macro discrepancies for the supplied granola and blueberry shake rows, which still need verification.

## Project layout

- `src/` ? web interface, food data, and nutrition calculations
- `android/` ? native Android app
- `public/` ? web app assets
- `scripts/` ? dataset validation
- `e2e/` ? browser tests
- `docs/` ? project documentation

## Attribution and license

CALTRACKER is based on [OpenMyCalTracker](https://github.com/onlynaren/OpenMyCalTracker) by onlynaren. The original MIT license and copyright notice are retained in [LICENSE](LICENSE).
