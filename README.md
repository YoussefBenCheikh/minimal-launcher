# Minimal Launcher

A minimalist, dark Android home screen built with Kotlin and Jetpack Compose. It has no ads or trackers and needs no account. Everything it shows is computed on the phone or fetched from free, keyless APIs.

<p align="center">
  <img src="docs/screenshots/home.jpg" width="24%" alt="Home screen">
  <img src="docs/screenshots/edit-mode.jpg" width="24%" alt="Edit mode">
  <img src="docs/screenshots/clock-styles.jpg" width="24%" alt="Clock styles">
  <img src="docs/screenshots/themes.jpg" width="24%" alt="Themes">
</p>
<p align="center">
  <img src="docs/screenshots/drawer.jpg" width="24%" alt="App drawer">
  <img src="docs/screenshots/search.jpg" width="24%" alt="Universal search">
  <img src="docs/screenshots/calculator.jpg" width="24%" alt="Calculator in search">
</p>

## Features

**Home screen**
- Free-form grid with iOS-style edit mode: long-press to move or resize icons and widgets
- Hosts real Android app widgets (Spotify, Calendar, …) alongside built-in ones
- Clock widget in several styles (thin, bold, stacked, analog, numbered analog, time in words), showing the next alarm and the next prayer
- Date/calendar, weather ([Open-Meteo](https://open-meteo.com), no API key) and screen-time widgets
- Customisable gestures: swipe down opens notifications, and swipe left/right opens an app you choose
- Optional daily wallpaper (Bing photo of the day), with no background service

**App drawer & search**
- Swipe up for a text-only, alphabetical drawer with an A–Z scrubber. It handles accents ("Ölbaum" is filed under O)
- The home search bar is one box for apps, app shortcuts, contacts, settings pages, files and the web
- Built-in calculator: type `12*(3+4)` and see the answer inline

**Look**
- 8 preset colour themes
- Icon looks: original, greyscale, monochrome, tinted, filled
- Icon shapes, plus support for standard third-party icon packs (the Nova/Lawnchair `appfilter.xml` format)

**Prayer times**
- Calculated on the phone from the sun's position (Muslim World League angles, Shafi'i Asr)

## Tech

| | |
|---|---|
| Language | Kotlin 2.0 |
| UI | Jetpack Compose |
| Build | Gradle 8.11, AGP 8.7 |
| Min / target SDK | 26 (Android 8.0) / 35 |
| Tests | JUnit: calculator, grid layout, prayer times, time-in-words |

About 4,300 lines of Kotlin. Apart from Compose and AndroidX, it uses no third-party libraries.

```
app/src/main/java/dev/minimal/launcher/
├── MainActivity.kt      home screen, gestures, edit mode
├── data/                apps, search, prefs, weather, prayer times, icon packs
├── ui/                  clock, grid, drawer, sheets, theme
└── widgets/             AppWidgetHost for third-party widgets
```

## Build

Requires JDK 17 and the Android SDK.

```bash
./gradlew assembleRelease     # or assembleDebug
./gradlew test                # unit tests
adb install -r app/build/outputs/apk/release/app-release.apk
```

Then press Home and choose **Minimal Launcher** as the default.

> Tip: launchers feel much smoother as release builds. Debug builds aren't AOT-compiled.

## Permissions

Every permission is optional and only requested when you turn on the feature that needs it: location (weather and prayer times), calendar, contacts (search), usage access (screen time), and wallpaper.

## License

MIT
