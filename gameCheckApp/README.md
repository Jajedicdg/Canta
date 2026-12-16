# GameCheck

GameCheck is a small, offline Android diagnostic app for comparing a game session
without root or Shizuku.

## What it measures

- battery level and battery temperature snapshots at session start and finish
- available system memory snapshots
- current display refresh rate (Hz)
- Android thermal status when the device exposes it
- session duration
- a user-entered note for game settings or observed stutters

It does not run a background service, access other apps, measure game FPS/CPU/GPU
temperature, change device settings, or send data anywhere. The refresh rate is
the screen's configured rate, not the game's frame rate. Saved session data is
stored locally in the app's private preferences.

For Private Space testing, install both GameCheck and the game in that profile.
Start a measurement, switch to the game, then return to GameCheck and finish it.
The result compares start/end snapshots only; it is not continuous monitoring.
Each saved session includes the game name and optional note. Use **Eksportuj raport
CSV** to choose where to save a spreadsheet-friendly report of the last five
sessions. Export happens only after tapping the button and choosing a destination;
it requires no storage permission.

## Build

```sh
./gradlew :gameCheckApp:assembleDebug
```

The debug APK is written to
`gameCheckApp/build/outputs/apk/debug/gameCheckApp-debug.apk`.
