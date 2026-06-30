# Mwaslati

Native Kotlin Android app for browsing Cairo bus routes from `Lines.xlsx`, viewing a selected route on an OpenStreetMap map, and finding routes that serve both an origin and destination.

## Features

- 676 routes: all 629 rows from the master sheet plus 47 routes from the new-cities sheet
- All 88 station records and all 90 supplied Google Maps links retained
- Browse and search by route number, vehicle type, stop, or area
- Trip planner with tolerant Arabic spelling and whitespace matching
- Current-location button with reverse geocoding
- Selected-route map with endpoint/intermediate markers and exact supplied station links
- No map API key: Leaflet, OpenStreetMap tiles, and Nominatim are used at runtime
- Cached geocoding results to avoid repeating requests

## Open and run

1. Open this folder in Android Studio.
2. Install Android SDK Platform 36 if Android Studio asks for it.
3. Let Gradle sync, then run the `app` configuration on an Android 7.0+ device or emulator.

The map and geocoding need an internet connection. The list and route recommendation search work offline.

## Refresh route data

After updating `Lines.xlsx`, install the small data-builder dependency and run:

```powershell
python -m pip install -r tools/requirements.txt
python tools/build_app_data.py
```

This regenerates `routes.json` and `stations.json`. The script reads every route in `كل المواصلات`, adds the distinct routes from `اكتوبر والمدن الحديدة`, preserves every location link from `لوكيشن جميع المواقف`, rejects corrupted characters, and verifies the master count. `Lines.xlsx` remains the source of truth.

## Build

```powershell
.\gradlew.bat :app:assembleDebug
```

This repository includes the Gradle wrapper and has no third-party Android library dependencies. If `ANDROID_HOME` is unavailable, set `sdk.dir` in `local.properties` before building from the command line.
