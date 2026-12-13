# CLAUDE.md

Android home-screen weather widget (Kotlin, `com.tempwidget`) for an **Amazon Fire 7 tablet** (Fire OS 7 / Android 9, API 28, no Google Play Services, Nova Launcher). Sideloaded, not on Google Play. See README for deploying to the tablet.

## Build

- `./gradlew :app:assembleDebug`, `./gradlew :app:lintDebug` (JDK 17+). Lint is clean; keep it that way. There are no tests.
- AGP is pinned to the newest version the installed Android Studio can sync. Don't bump it past that.
- AGP 9 has built-in Kotlin: don't add the `org.jetbrains.kotlin.android` plugin or a `kotlinOptions {}` block.
- `app/build.gradle` is Groovy; the root build files are Kotlin DSL.
- Secrets and local config come from `~/.gradle/gradle.properties` (or env vars) as `BuildConfig` fields, never the repo's `gradle.properties`: `pirate_weather_api_key`, `default_latitude`, `default_longitude`, `default_location_name`.

## SDK

- `targetSdk 28` is deliberate; keep it. `minSdk 24` is the floor of the current AndroidX libraries, so check each library's `minSdk` before bumping it.
- Guard APIs above 24 with `Build.VERSION.SDK_INT` checks (lint's `NewApi` ignores try/catch), or avoid them (e.g. `SimpleDateFormat`, not `java.time`).

## Gotchas

- All logic is in `updateAllMainWidgets` in `widget/WidgetUpdater.kt`, called from `TempWidgetProvider.onUpdate` and the periodic `WidgetUpdateWorker`.
- Location uses Play Services, which usually returns null on the tablet, so it falls back to the default coordinates. The README is out of date about this.
- `PirateWeatherApi` is hardcoded in `WidgetUpdater.kt` (no DI). It requests `units=us`, so temps are °F and °C is derived. `-1`/`NaN` mean "missing".
- `PirateWeatherApi` logs the full request URL, including the API key, at debug level.
- A new weather icon needs a drawable **and** a branch in `resolveIconResource`; unknown names hide the icon.
