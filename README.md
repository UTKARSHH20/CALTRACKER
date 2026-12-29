# CALTRACKER

An offline-first Indian food and nutrition tracker for everyday meals and mess menus.

## Features

- 269 food entries, including Indian dishes and the supplied branded and Odia food table
- Portion-based calorie and macro logging
- Editable weekday mess menus and one-tap logging of selected portions, on the web and in the Android app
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

Every push to `main` that touches `android/` rebuilds the APK and publishes it to the single rolling release:

- [Latest release](https://github.com/UTKARSHH20/CALTRACKER/releases/latest)
- Direct download: `https://github.com/UTKARSHH20/CALTRACKER/releases/latest/download/CALTRACKER-release.apk`

Install it over an existing CALTRACKER install: the signing key is stable, so Android accepts it as an update and your data stays. All food logs, weights, custom foods, plans, and settings are saved locally on your device (`SharedPreferences` with Android auto-backup enabled). **Export JSON / Import JSON** in Settings backs up or moves data between the web app and the Android app; an encrypted (passphrase) backup can only be restored in the web app, and the Android app says so instead of pretending it imported.

## Build the Android APK

Open the `android/` folder in Android Studio. Use JDK 17 and install Android SDK Platform 35 and the Android build tools when prompted. The Gradle wrapper is included.

From PowerShell in `android/` run

```powershell
.\gradlew.bat :app:assembleDebug
```

The test APK is generated at `android/app/build/outputs/apk/debug/app-debug.apk`. You can also build an APK from Android Studio's Build menu. The Android application is named CALTRACKER and uses the application ID `com.utkarshh20.caltracker`.

The native app has its own interface and feature implementation. Mess menu and meal logging exist on both; saved combos (recipes) and CSV export are web-only.

## Signing the release APK

Android only installs an update when the new APK carries the same signing key and a higher `versionCode`. The workflow therefore refuses to build unless a persistent keystore is available, and it fails the job when the secrets are missing instead of publishing another debug-signed APK.

Create the keystore once, on your own machine, and keep it safe. Losing it means future builds can no longer be installed over the app people already have:

```sh
keytool -genkeypair -v -keystore caltracker-release.keystore \
  -alias caltracker -keyalg RSA -keysize 2048 -validity 10000

# base64 for the GitHub secret (Linux/macOS)
base64 -w0 caltracker-release.keystore > caltracker-release.keystore.b64
# macOS: base64 -i caltracker-release.keystore -o caltracker-release.keystore.b64
```

Add these four repository secrets under **Settings → Secrets and variables → Actions**:

| Secret | Value |
| --- | --- |
| `CALTRACKER_KEYSTORE_BASE64` | contents of `caltracker-release.keystore.b64` |
| `CALTRACKER_KEYSTORE_PASSWORD` | the store password you chose |
| `CALTRACKER_KEY_ALIAS` | `caltracker` |
| `CALTRACKER_KEY_PASSWORD` | the key password you chose |

Do not commit the keystore or the `.b64` file. The workflow passes the run number as `versionCode`, so every published build is one higher than the last. A local `./gradlew :app:assembleRelease` needs the same four environment variables (`CALTRACKER_KEYSTORE_PATH` pointing at the keystore file, plus the three passwords/alias); `assembleDebug` works without them.

## Food data

The web dataset is in `src/data/indianFoods.json`. The Android asset mirrors it at `android/app/src/main/assets/indianFoods.json`. The original supplied CSV is preserved in `src/data/food-macro-table.csv`.

Imported values and notes are retained. The build reports calorie and macro discrepancies for the supplied granola and blueberry shake rows, which still need verification.

## Project layout

- `src/` · web interface, food data, and nutrition calculations
- `android/` · native Android app
- `public/` · web app assets
- `scripts/` · dataset validation
- `e2e/` · browser tests
- `docs/` · project documentation

## Attribution and license

CALTRACKER is based on [OpenMyCalTracker](https://github.com/onlynaren/OpenMyCalTracker) by onlynaren. The original MIT license and copyright notice are retained in [LICENSE](LICENSE).
