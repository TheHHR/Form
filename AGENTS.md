# AGENTS.md

Guidance for AI agents working in this repository.

## Scope

- The product is the **native Android app** in `native/` (Kotlin + Jetpack Compose, Material 3 Expressive).
- Do **not** modify the web app: `www/` (including `www/app.js`, `www/styles.css`, `www/index.html`, `www/ai.js`) and `docs/` are out of scope.
- The Capacitor setup (`android/`, `capacitor.config.json`, root `package.json`) belongs to the retired web build. Leave it alone unless the user asks.

## Builds

- **No local builds on this device.** Do not run Gradle, `gradlew`, Android Studio builds, `cap build`, or `npm run sync`.
- All APKs come from GitHub Actions:
  - `.github/workflows/android-beta.yml`: beta APK, published as a GitHub prerelease tagged `v<version>-beta.<n>`.
  - `.github/workflows/android-build.yml`: release APK.
- Build artifacts are normal signed release APKs, not debug builds. Do not add debug-build steps.
- Do not hand-edit generated files under `build/` or `native/app/build/`.

## Versioning

- The native version lives in `native/version.properties` (`MAJOR.MINOR.PATCH`).
- Bump it on every release-worthy change, and keep it above the last tag (`git tag --list "v4*"`).
- Beta releases are tagged as betas by the workflow, not by hand-made tags.

## UI rules

- All UI follows **Material 3 Expressive**: `MaterialTheme.typography.*Emphasized` styles, `MaterialShapes` containers, `motionScheme` specs, and `ButtonDefaults.shapes()` on buttons.
- New or changed components (cards, rows, FABs, nav, sheets) must use the M3 Expressive equivalents. Do not add ad hoc shapes or hard-coded colours; use `MaterialTheme.colorScheme` roles.
- Keep horizontal insets consistent within a card: text, stats and action buttons share one edge.
- Buttons, text buttons and icon buttons pass the expressive `shapes` (press morph). Appear/disappear motion uses `motionScheme` specs (`popIn()`/`popOut()` for badges and FABs), never the generic defaults.
- Home has one card at the top (Activity). Don't add a second card there; day-level health goes on the Health page and its summary row.
- The full-screen active workout hides the tab bar, floating nav and FABs. Keep that behaviour when changing navigation.

## Performance

- The active workout screen (`ui/WorkoutScreen.kt`) is a full-screen overlay drawn above the tabs. Do not move it back inside the Home tab's `Scaffold` or `AnimatedContent`; that caused scroll lag.
- Keep the 250 ms clock ticker isolated: children read `clockNow`, so a tick does not recompose the whole list.

## Code layout

- `native/app/src/main/java/com/thehhr/form/ui/`: Compose screens (`App.kt` navigation and tabs, `WorkoutScreen.kt`, `FuelScreen.kt` home tab and its one Activity card, `HealthScreen.kt` the Health page the Activity card opens, `PlansScreen.kt`, `ProgressScreen.kt`, `Components.kt`, `Theme.kt`).
- Health data lives in the vault's `health.md` (`VaultFormat.parseHealth`/`writeHealth`). Sections a build doesn't know are carried through untouched; keep that when adding one. Steps and sleep entered by hand (`## Entered`) win over Health Connect.
- The Health page has three sections (Today | Trends | Body, a `ChoiceGroup` like Plans). Day-level items go in Today, charts and reports in Trends, records in Body.
- Every reminder alarm goes through `Alarms` (exact with "Alarms & reminders" access; medication doses use alarm-clock alarms). Re-arm in `FormStore.load`/`onResume` and `BootReceiver`.
- Progress photos live in the vault's `photos/` folder (`SafVault.photos/addPhoto/deletePhoto`), kept out of galleries (`.nomedia`, or `.formphoto` in Documents/Form). Never put them in app-private storage.
- Times read from `health.md` must be validated when parsed (a bad "25:00" used to stop the vault loading).
- `native/app/src/main/java/com/thehhr/form/data/`: models, workout logic, storage, health sync.
- `native/app/src/test/`: JVM unit tests run by CI (`testBetaDebugUnitTest`).

## Verification

- Verification happens in CI. Unit tests run as part of the beta workflow; a failed test blocks the APK.
- Explain in the summary what was changed and what needs a device check, since no local build or run is possible.
