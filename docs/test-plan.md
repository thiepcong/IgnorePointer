# Test plan

## Unit (`./gradlew :app:testDebugUnitTest`)
- `BlockZone.normalized()` clamps, swaps, keeps non-empty.
- `Profile.appliesTo` for all three scopes; `Settings.activeZones`.
- `OverlayRenderer` with a fake window system: 2000 random renders never leak windows, failed adds retried, rotation keeps the physical spot, handle re-added above zones, circles stay round.
- `SettingsRepository` round-trip and corrupt-JSON fallback.

## Device
1. Enable service: `adb shell settings put secure enabled_accessibility_services com.congthiep.ignorepointer/com.congthiep.ignorepointer.service.PointerGuardService; adb shell settings put secure accessibility_enabled 1`.
2. Zone over top-left quadrant: `adb shell input tap` inside must not hit the app below; outside must.
3. `adb shell dumpsys window windows | grep -i ignorepointer` lists overlay windows.
4. Home/other app: zone still blocks; reboot: service and zones return.
5. `ONLY_LISTED` profile: overlay absent outside the listed app.
6. Rotate (`settings put system user_rotation 0..3`): zone frames stay on the same physical spot with the same pixel size.
7. Safety: volume up+down 1.5 s, tile tap, auto-release timeout.
8. Lock: power off → 0 overlay windows; keyguard → 0; unlock → zones back.
9. Stress: 60 fast app↔home switches, 30+ tile toggles, mixed rotation/app switching → overlay count always matches state.
10. `am crash` → service rebinds and overlays return within seconds.
11. Conditions (all passed on SM-A155F, Android 15): battery 4% + battery saver; forced Doze deep idle then PIN unlock; memory pressure (trim CRITICAL, kill-all, don't keep activities); thermal SEVERE; 720x1560@280dpi and 1440x3120@600dpi overrides.
12. Diagnostics: `adb shell dumpsys activity service com.congthiep.ignorepointer/.service.PointerGuardService` prints lock/foreground/display state, the last render and which exit last turned blocking off (`lastOff`).

Notes: Samsung defers QS tile clicks while locked (applied on unlock) and `cmd statusbar click-tile` only works with the shade expanded. Android puts an accessibility service in "crashed" state after repeated crashes in a short time (blocking stops; re-enable or update the app).

