# Test plan

## Unit (`./gradlew :app:testDebugUnitTest`)
- `BlockZone.normalized()` clamps, swaps, keeps non-empty.
- `Profile.appliesTo` for all three scopes; `Settings.activeZones`.
- `SettingsRepository` round-trip and corrupt-JSON fallback.

## Device
1. Enable service: `adb shell settings put secure enabled_accessibility_services com.congthiep.ignorepointer/com.congthiep.ignorepointer.service.PointerGuardService; adb shell settings put secure accessibility_enabled 1`.
2. Zone over top-left quadrant: `adb shell input tap` inside must not hit the app below; outside must.
3. `adb shell dumpsys window windows | grep -i ignorepointer` lists overlay windows.
4. Home/other app: zone still blocks; reboot: service and zones return.
5. `ONLY_LISTED` profile: overlay absent outside the listed app.
6. Rotate: landscape zones replace portrait zones.
7. Safety: volume up+down 1.5 s, tile tap, auto-release timeout.
