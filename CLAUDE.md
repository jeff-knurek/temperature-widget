# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

Single-module Android home-screen widget (Kotlin, package `com.tempwidget`) that shows current temperature in °C and °F plus humidity, dew point, 3‑hour rain chance and a two-day forecast. The target device is an **Amazon Fire tablet** (no Google Play Services, Nova Launcher), which drives several constraints below.

## Build & run

- Builds are normally done from Android Studio. From the CLI use the wrapper (Gradle 9.9.4) with JDK 17 or newer: `./gradlew :app:assembleDebug` / `:app:assembleRelease`, and `./gradlew :app:lintDebug` for lint (currently clean, so keep it that way).
- **AGP is pinned to the newest version the installed Android Studio can sync** (Studio 2025.3 supports up to AGP 9.2.1). Updating AGP past that requires updating Android Studio first.
- **API key is required**: set `pirate_weather_api_key=...` in `~/.gradle/gradle.properties` (or export `PIRATE_WEATHER_API_KEY`). `app/build.gradle` injects it as `BuildConfig.PIRATE_WEATHER_API_KEY`; without it the build succeeds but every request fails. Never put the real key in the repo's `gradle.properties`.
- There are **no tests** (`app/src/test` and `androidTest` do not exist). Lint config is limited to disabling `ExpiredTargetSdkVersion` (the app is sideloaded, not on Google Play), plus `kotlin.code.style=official`.
- Deploying to the Fire tablet (from README): build an APK (Build > Generate App Bundles > Generate APK), serve it with `python3 -m http.server 808` from the APK's folder, download and install it in the tablet's browser, then add the widget via Nova Launcher.

## SDK constraints

- The target tablet is a 9th-gen Fire 7 on Fire OS 7 (Android 9, API 28). `minSdk 24` is the floor set by the current AndroidX libraries. `targetSdk 28` is deliberate, so keep it unless asked. `compileSdk 37`, Java/JVM target 17.
- APIs above 24 must still be guarded with `Build.VERSION.SDK_INT` checks (lint's `NewApi` doesn't accept try/catch), or avoided. For example, `WidgetUpdater.kt` formats the time with `SimpleDateFormat` instead of `java.time` (API 26).
- AGP 9 compiles Kotlin itself (built-in Kotlin, currently 2.2.x). Don't re-add the `org.jetbrains.kotlin.android` plugin or a `kotlinOptions {}` block. The Kotlin JVM target follows `compileOptions`.
- Before raising `minSdk` or bumping AndroidX libraries, check each library's own `minSdk`. Newer releases keep raising it.
- `app/build.gradle` is **Groovy**, while the root `build.gradle.kts` and `settings.gradle.kts` are Kotlin DSL.

## Architecture

Update pipeline (all real logic lives in the top-level `updateAllMainWidgets(context)` in `widget/WidgetUpdater.kt`):

1. **Triggers**: `TempWidgetProvider.onUpdate` calls `updateAllMainWidgets` directly in a coroutine. `onEnabled` schedules a unique periodic `WidgetUpdateWorker` (`"widget_update_periodic_work"`, interval from `R.integer.widget_update_interval_minutes`, clamped to WorkManager's 15‑min minimum), and `onDisabled` cancels it.
2. **Worker**: `WidgetUpdateWorker` (CoroutineWorker) calls `setForeground` with a low-importance notification, then calls `updateAllMainWidgets`.
3. **Updater**: for each widget instance it scales text sizes from `OPTION_APPWIDGET_MIN_WIDTH` (scale 1–2.5× over a 200dp base), checks permission, then gets the location, fetches the weather and fills the `RemoteViews` in `res/layout/widget_layout.xml`. Errors are shown in the widget's own text fields (e.g. "Weather" / "Error").
4. **Location**: `location/LocationManager` (a custom class that shadows `android.location.LocationManager`) uses the Play Services `FusedLocationProviderClient.lastLocation`. On Fire tablets this usually returns null, so it **falls back to default coordinates** from `default_latitude`/`default_longitude` in `~/.gradle/gradle.properties` (or `DEFAULT_LATITUDE`/`DEFAULT_LONGITUDE` env vars), injected as `BuildConfig.DEFAULT_LATITUDE`/`DEFAULT_LONGITUDE`. If they are unset they become `NaN` and the widget shows a location error. The fallback's display name comes from `default_location_name` (`BuildConfig.DEFAULT_LOCATION_NAME`, default "Default location") because the geocoder can't resolve a name on the tablet yet. The README calls location "not quite working yet". The README's claim that the app uses native LocationManager with no Play Services is out of date.
5. **Weather**: `api/WeatherApi` interface returns `WeatherResult` (sealed Success/Error). `PirateWeatherApi` (file `PirateWeather.kt`) is the active implementation and is **hardcoded** in `WidgetUpdater.kt`. There is no DI, so switching providers means editing that line.

Key conventions and gotchas:

- **Units**: the request uses `units=us`, so all temps in `WeatherData` are °F. °C is derived with `TemperatureUtils.fahrenheitToCelsius`. Humidity is converted to 0–100 and probabilities to integer percent, with `-1`/`NaN` meaning "missing".
- **Forecast days**: `day1*`/`day2*` are `daily.data[1]` and `[2]` (today is skipped).
- **Icons**: Pirate Weather icon strings map to drawables through an explicit `when` in `resolveIconResource` (e.g. `partly-cloudy-day` → `R.drawable.ic_partly_cloudy_day`). A new icon needs a vector in `res/drawable/` **and** a branch there. An unknown name hides the `ImageView`.
- **API endpoint config** lives in `res/values/config.xml` (`weather_api_base_url`, `weather_api_params`) and is read by `PirateWeatherApi`. A new `WeatherApi` implementation needs its own values there.
- `PirateWeatherApi` logs the full request URL, **including the API key**, at debug level.
- Widget min size is in `res/values/dimens.xml` (`widget_min_width`/`height`). The refresh interval is `widget_update_interval_minutes` in `config.xml`.
