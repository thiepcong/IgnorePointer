# System architecture

Android cannot drop input events without root, so IgnorePointer covers regions with windows that consume touches.

- `PointerGuardService` (AccessibilityService) adds `TYPE_ACCESSIBILITY_OVERLAY` windows via `WindowManager`. No overlay permission is needed; the OS keeps the service alive and restores it after reboot.
- `OverlayController` keeps one window per zone id and diffs by pixel rect/style. Zones have a shape (rect, rounded, oval, circle) and a style (color tint with opacity, blur, invisible).
  - Non-rect shapes narrow the window's touchable region to the shape via `AttachedSurfaceControl.setTouchableRegion` (Android 14+); older versions block the bounding rectangle.
  - Blur uses a `Dialog` window of type `TYPE_ACCESSIBILITY_OVERLAY` with `Window.setBackgroundBlurRadius` when `WindowManager.isCrossWindowBlurEnabled`; otherwise a frosted opaque fill.
- The service combines `settings`, foreground package (window-state events, excluding own app, system UI and IMEs), orientation and `GuardState.editing` into the zone list to render (`Settings.activeZones`).
- Zones are fractions of the full display bounds, so they survive resolution/density changes.
- Safety: unblock handle pinned to the device's natural right edge (follows it on rotation) (tap tab → padlock slides out → tap padlock; draggable, position in `Settings.handleY`, auto-tucks after 3.5 s); zones are hidden while this app is in the foreground (`exemptOwnApp`); hold volume up+down 1.5 s; quick-settings tile; auto-release of full-screen block (`fullLockTimeoutSec`). Every off path uses `Settings.turnedOff()`.
- Foreground tracking ignores window-state events from our own overlay windows (only `MainActivity` counts), otherwise adding an overlay would hide it again.

- Lock screen: by default zones stay on the keyguard (`blockOnLockScreen`, for ghost touches on the PIN pad); the handle and volume keys still unblock there. When the option is off, zones hide while the screen is off or the keyguard is showing (SCREEN_OFF/SCREEN_ON/USER_PRESENT receiver, exported because SystemUI sends USER_PRESENT, plus a keyguard re-check on every window change) (accessibility overlays are drawn above the lock screen; a zone over the PIN pad would lock the user out).
- Rotation: zones are stored in the natural (portrait) orientation and pinned to the physical glass. The service tracks display size + rotation (DisplayListener + onConfigurationChanged) and `toPxRect` rotates the zone with the panel (no rescaling); the editor always runs in the natural orientation.
- Window bookkeeping lives in the pure `OverlayRenderer` (unit-tested with a fake window system). Window helpers track "added" themselves: `isAttachedToWindow` turns true only after the first traversal, so add+remove in one frame used to leak invisible touch-blocking windows.

## Known limits
System gesture edges cannot be blocked. Accessibility overlays sit above the notification shade, so zones also cover the shade where they overlap. Play Store distribution requires an accessibility-use declaration.

## Fallback
If a vendor ROM lets touches through `TYPE_ACCESSIBILITY_OVERLAY`, add `SYSTEM_ALERT_WINDOW` + `TYPE_APPLICATION_OVERLAY` from a foreground service using the same `OverlayController` with a window-type parameter.
- Hardening: `notificationTimeout=0` (no coalesced foreground events); own-app exemption from the activity lifecycle; failed window ops are retried with backoff; display size/rotation/density from one `Display` snapshot; cutout mode on API 28+; blur re-evaluated when cross-window blur toggles; full-screen block uses a wall-clock deadline and is cleared on service (re)connect; the handle is forced on when the volume-key exit is disabled; corrupt settings fall back to defaults.
- Overlay windows use FLAG_SPLIT_TOUCH: without it a touch held in a zone captured every other finger on the screen (phone "frozen") or a ghost pointer merged into the app's gesture (pinch/zoom).
- Android < 14 blocks the bounding rectangle of rounded/oval zones (no `setTouchableRegion`); blur needs Android 12+ with cross-window blur, otherwise a frosted fill.
