# ROFI OS

ROFI OS is a personal Android experience project. The first milestone is a lightweight Android launcher for compatible Android phones.

## Current milestone: ROFI Launcher 0.2.0

- Graphite-black interface
- Minimal white and grey typography
- Large clock and date
- Searchable app drawer
- Favorites dock with up to six pinned apps
- Long-press an app to add or remove it from favorites
- Favorites are saved on the device
- Launch installed Android apps
- Android HOME launcher entry point
- GitHub Actions workflow to build a debug APK

## Build

The project uses Android Gradle Plugin 8.7.3, Gradle 8.9, Java 17 and Android SDK 35.

Run:

```bash
gradle assembleDebug
```

The debug APK is generated at:

`app/build/outputs/apk/debug/app-debug.apk`

## Install on a phone

Install the debug APK on a compatible Android device. Open ROFI OS and choose it as the default Home app when Android offers the launcher selection. You can change the default Home app later in Android Settings.

## Scope

This is a launcher app, not a replacement Android operating system or firmware. Phone calls, mobile network, camera hardware, fingerprint support and Google services remain provided by the device's existing Android system.
