# 0054 — Cold-start mark matches the measured system splash icon

Status: superseded
Superseded by: 0056

## Problem

The Compose splash drew its mark at `MARK_WIDTH_FRACTION` (36.45%) of the screen width, tuned against one 400 dp-wide device where the system splash icon happened to occupy the same fraction. The system splash icon's drawn size depends on the device's screen shape, density and OEM icon area, so on other devices the Compose mark was visibly larger or smaller than the system icon at the handover. The user requires the two marks to match in size at the handover on every screen proportion.

## Decision

On Android 12+ the system splash exit listener reads the on-screen rect of `SplashScreenView.iconView` and converts it with `SplashTimeline.markRectForIconView`: the system draws the 650×420 `splash_mark_shape` drawable centreInside into the icon view, so the function fits the 650:420 viewport into the measured icon rect, centres it, and subtracts the vector's (3.5, 1.1) group translation to get the 645×413 Compose mark box in root-view pixels. `IwaraLaunchSplash` draws its first frame and the whole merge and zoom from that measured box, both size and position, so the handover has no size or position step. When there is no measurement (Android 12 and below, a ROM that never calls the listener, or an icon view with zero size), the overlay falls back to the old fraction of screen width centred; that fallback is no longer claimed to match a system icon. This amends the fixed-fraction sizing in 0049.

## Alternatives considered

**Keep a fixed fraction of screen width.** It matched the device it was tuned on by coincidence; devices with other widths, aspect ratios or OEM icon areas diverge, which is the reported defect.

**Compute a fixed dp size from the platform's nominal 288 dp splash icon.** The platform's actual icon area is not part of the public API and OEMs scale the drawable differently (ColorOS scales it to its own icon area), so a hard-coded dp value would still miss devices.

**Drop the system splash icon and start from black.** Rejected earlier in 0049: a black pause before the mark was considered worse than the system icon.

**Read the drawable's bounds instead of the icon view.** The icon view is what the user sees; its measured rect is public API and covers both AOSP and OEM scaling without inspecting drawable wrappers.

## Consequences

`markRectForIconView` is pure and tested in `SplashTimelineTest` across square, wide and scaled icon views. The conversion assumes the platform scales the layer-list drawable centreInside into the icon view, which the AOSP and ColorOS splash views do; if an OEM instead draws the drawable at intrinsic size inside a larger view, the Compose mark would follow the view, so that case should be revisited with a device recording. The fallback fraction remains only for platforms without a system splash icon.
