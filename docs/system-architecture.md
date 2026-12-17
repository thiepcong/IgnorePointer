# System architecture

Android cannot drop input events without root, so IgnorePointer covers regions with windows that consume touches.

- `PointerGuardService` (AccessibilityService) adds `TYPE_ACCESSIBILITY_OVERLAY` windows via `WindowManager`. No overlay permission is needed; the OS keeps the service alive and restores it after reboot.
- `OverlayController` keeps one window per zone id and diffs by pixel rect/style. Zones have a shape (rect, rounded, oval, circle) and a style (color tint with opacity, blur, invisible).
  - Non-rect shapes narrow the window's touchable region to the shape via `AttachedSurfaceControl.setTouchableRegion` (Android 14+); older versions block the bounding rectangle.
  - Blur uses a `Dialog` window of type `TYPE_ACCESSIBILITY_OVERLAY` with `Window.setBackgroundBlurRadius` when `WindowManager.isCrossWindowBlurEnabled`; otherwise a frosted opaque fill.
- The service combines `settings`, foreground package (window-state events, excluding own app, system UI and IMEs), orientation and `GuardState.editing` into the zone list to render (`Settings.activeZones`).
- Zones are fractions of the full display bounds, so they survive resolution/density changes.
- Safety: unblock handle docked to the right edge (tap tab → padlock slides out → tap padlock; draggable, position in `Settings.handleY`, auto-tucks after 3.5 s); zones are hidden while this app is in the foreground (`exemptOwnApp`); hold volume up+down 1.5 s; quick-settings tile; auto-release of full-screen block (`fullLockTimeoutSec`). Every off path uses `Settings.turnedOff()`.
- Foreground tracking ignores window-state events from our own overlay windows (only `MainActivity` counts), otherwise adding an overlay would hide it again.

## Known limits
System gesture edges, the notification shade pull, secure windows (lock screen, permission dialogs) cannot be covered. Play Store distribution requires an accessibility-use declaration.

## Fallback
If a vendor ROM lets touches through `TYPE_ACCESSIBILITY_OVERLAY`, add `SYSTEM_ALERT_WINDOW` + `TYPE_APPLICATION_OVERLAY` from a foreground service using the same `OverlayController` with a window-type parameter.
