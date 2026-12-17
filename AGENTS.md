# IgnorePointer — agent guide

Native Android app (Kotlin 2.0, Compose, AGP 8.9) that makes the phone ignore touch/mouse/stylus input in
user-configured screen regions, system-wide, using AccessibilityService overlay windows.

## Build
```
export JAVA_HOME=/Users/mac/Library/Java/JavaVirtualMachines/azul-17.0.13/Contents/Home   # any JDK 17
./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```
`local.properties` needs `sdk.dir=$HOME/Library/Android/sdk` (git-ignored).

## Package map (`app/src/main/java/com/congthiep/ignorepointer/`)
- `domain/model/` — `@Serializable` data: `BlockZone` (fractions 0..1), `Profile`, `Settings`, `Orientation`, `AppScope`.
- `data/SettingsRepository.kt` — DataStore Preferences, one JSON string key; corrupt/missing → defaults.
- `di/AppGraph.kt` — manual dependency graph, held by `IgnorePointerApp`.
- `service/PointerGuardService.kt` — AccessibilityService: lifecycle, foreground/orientation tracking, panic keys.
- `service/OverlayController.kt` + `ZoneWindows.kt` + `UnlockHandleView.kt` — the only code touching `WindowManager` (zone windows, blur dialog windows, right-edge unblock handle).
- `service/GuardState.kt` — runtime flags (`serviceConnected`, `editing`).
- `tile/GuardTileService.kt` — quick-settings on/off tile.
- `ui/` — Compose screens + navigation (`home`, `profile/{id}`, `editor/{id}/{orientation}`, `apps/{id}`, `settings`, onboarding).

## Rules
- No DI framework; wire everything in `di/AppGraph.kt`.
- Overlay code never touches Compose state directly; the UI talks to it only through settings/`GuardState`, rendered by `OverlayController`.
- No `SYSTEM_ALERT_WINDOW`, no foreground service, no `QUERY_ALL_PACKAGES`.
- Strings: Vietnamese in `values/`, English in `values-en/`; keep both in sync.
