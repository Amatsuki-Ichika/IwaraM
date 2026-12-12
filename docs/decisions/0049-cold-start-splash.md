# 0049 — Cold start merges the mark into its hollow play triangle

Status: accepted

## Problem

The app had no cold-start animation: Android showed the starting window and the first Compose frame replaced it, so the brand moment was a static icon on the theme background.
The obvious imitation of X's launch zoom does not fit this icon: the X is hollow, while the IwaraM mark is solid, so scaling the whole glyph turns the screen into a white block.
The only hollow part of the mark is its right-hand play triangle, and that triangle's left side is the vertical line it already shares with the M.
A launch animation also has to hand over cleanly from the system starting window to Compose, keep the status-bar icons readable on black, and reveal the home without showing it outside the triangle.

## Decision

[MainActivity](../../app/src/main/java/io/github/amatsukiichika/iwaram/MainActivity.kt) hosts [IwaraLaunchSplash](../../app/src/main/java/io/github/amatsukiichika/iwaram/ui/splash/LaunchSplash.kt) above the app content once per process; `rememberSaveable` keeps it from replaying across Activity recreation.
The overlay is a black Canvas driven by [SplashTimeline](../../app/src/main/java/io/github/amatsukiichika/iwaram/ui/splash/SplashTimeline.kt): 400 ms merge-and-center, 60 ms beat, 250 ms zoom; the merge starts at the handover, with no static beat before it.
The complete play triangle moves to the screen center while the IM slides into it, and the M is clipped between the bar and the triangle's left edge.
The vertical bar lands centered on the triangle's existing left rim; the right group's clip follows the rim's left edge, so the bar never widens past it and the final hollow triangle keeps the icon's three equal sides with nothing poking into the play hole.
The bar's ends would otherwise poke out of the triangle's slanted top and bottom edges, so it squeezes vertically by 9% as it lands (scale 0.91 around its center), tucking its rounded ends inside the rim.
The merge and the centering share the same `cubic-bezier(0.7, 0, 0.2, 1)`.
Motion blur is true multi-sample motion blur: twelve ghost copies per moving layer, sampled 6 ms apart with decreasing opacity; the M's ghosts are additionally clipped to the band between the bar and the current triangle's left edge, so no trail leaks left or right. The real frame stays crisp.
The zoom reveals the home through a triangular hole cut in the black layer: the area outside the triangle stays black, and a black veil inside the hole holds until the hole has opened, then fades out linearly over 150 ms, before the 250 ms zoom ends, so the home visibly brightens inside the triangle but the animation still finishes over a visible home.
The overlay consumes touches and forces light status/navigation bar icons for its lifetime, restoring the values it found on dispose.
The Activity uses `Theme.IwaraManager.Splash`, a black `windowBackground` with light status icons, so the system starting window and the Compose overlay hand over without a light flash.
On Android 12+ the system starting window also draws the app icon, and some OEMs put a white card behind it; the theme's `values-v31` variant sets the splash background and the icon background to black and points the animated splash icon at `splash_mark.xml`, a layer-list that pins the white mark to a centered 75.9 dp item whose aspect matches the mark (icon animation duration 0). ColorOS's launch animation stretched a bare vector into its own icon rect; the layer-list item with a matching aspect is what keeps the mark's proportions on screen, and the launch window shows the mark from its first frame instead of a black pause.
The Compose splash draws its mark at `MARK_WIDTH_FRACTION` = 36.45% of the screen width.
Device recordings show the OEM launch animation's last frame draws the splash mark itself — it is centred like the splash mark, not like the launcher icon, whose mark sits right of its square's centre — at about 1.1% above the resting mark; the end size follows the splash icon's size, and shrinking the launcher icon's mark by the same factor changed nothing on device.
A cold-start recording of X on the same device shows the same one-frame system shrink at the handover (the logo's bounding box drops about 0.7% in one frame); X hides it because its logo is already in continuous motion there (a 0.5 s shrink followed by the zoom). This splash therefore starts the merge immediately at the handover instead of holding the mark static, so the OEM's jump falls inside the merge's motion the way X's shrink hides it.
The step is therefore the OEM transition's own final scale, outside the app's control, and no icon is scaled to compensate: the launcher icon, the system splash mark and the Compose mark all use the same refined geometry.
Device recordings show that the OEM handover is two sequenced animations: the system launch icon fades out, then the app window fades in, with little overlap, so the mark dims to about 20% and climbs back to white over roughly 300 ms (the same dip appeared with both earlier mark sizes).
On Android 12+ the activity therefore takes over the system splash through `setOnExitAnimationListener`, but only on a true cold start (no saved instance state): the launch icon is kept static — it is the same mark at the same size and position as the Compose splash's first frame — for `SYSTEM_SPLASH_HOLD_MS` (100 ms, covering the start of the window fade-in), then removed in the frame the Compose timeline starts. A restore or recreation does not replay the overlay and leaves the system's own splash exit alone. A `SYSTEM_SPLASH_WAIT_MS` (600 ms) timeout covers devices that never call the listener, so a static mark never blocks input longer than that.
The launcher icon is now a vector drawable on the original 1050×1034 square; the square (non-adaptive) shape is unchanged for the reason recorded in the manifest.
The vector's outline was retraced with Bézier fillets at every rounded corner: the first trace approximated those corners with one or two straight chamfers, which looked faceted once the splash drew the mark at 78 dp and the mock was inspected at 3×.

## Alternatives considered

**System starting window only.** Zero code and no extra delay, but it cannot express the merge or the triangular reveal, and the user asked for a designed brand moment. Rejected.

**Scale the whole mark like X.** The solid glyph would fill the screen with white; the only hollow part is the play triangle. Rejected.

**Animated vector drawable or Lottie.** A new dependency for a one-shot launch animation, and neither expresses the sampled trails or the dynamically clipped triangular hole without extra machinery. Rejected; the repository deliberately has no animation dependency.

**Fade the whole black layer out.** The home would appear outside the triangle as well, which the user rejected; the triangular hole keeps the outside black until the hole covers the screen.

**Wait for the first data load before revealing.** The reveal is a fixed brand animation; waiting would stretch the cold start unpredictably. The home is already composed under the overlay, so a slow load shows its normal loading state inside the triangle. Rejected.

**Make the launcher icon adaptive.** The mark's maximum radius exceeds the adaptive mask, so the corners would be cropped; the manifest records this. Rejected.

## Consequences

Cold start blocks input for about 810 ms after the first Compose frame, plus the system starting window.
On Android 12+ the system phase shows the white mark immediately and the Compose overlay takes over the same mark; the icon background stays black, so no OEM card appears.
The system mark is proportionally correct and centered on device; its width is the OEM's launch icon area (about 36.45% of the screen), so the Compose mark uses the same fraction and the handover does not change size.
All icons — the launcher icon, the system splash mark and the Compose mark — share the same refined geometry; the OEM launch animation's last frame is about 1.1% larger than the resting mark, and device tests showed that gap follows the splash icon rather than the icon's contents, so the app leaves it to the system transition.
Before the exit listener took over, the device recording showed the mark dimming to about 20% between the OEM's two fades; with the listener the mark stays at full opacity through the first part of the handover, and the Compose timeline starts about 100 ms after the app's first frame while the window fade-in completes, so the merge's motion spans the OEM transition's last frame.
A restore after process death skips the overlay and the takeover, so the mark behaves as the system's own start; a ROM that never calls the exit listener starts the animation after at most the 600 ms timeout. If a device shows a different width, the fraction is the knob.
The bar's landing squeeze is driven by the same merge progress as its travel, so the first frame still matches the launcher icon at full size.
The veil fade waits for the hole to open and is linear, so the brightening plays across a visible triangle instead of finishing while the hole is still tiny.
The animation depends on no library and is tunable from one object; the same timeline is unit-tested.
The sampled trails allocate no bitmaps, but the overlay redraws the mark and its ghosts every frame during the merge; on very slow devices this is the cost of the effect.
The home is not gated on data readiness; a slow load is visible inside the triangle rather than delaying the animation.
The overlay restores the system bar icon appearance it found; a theme change while the splash is visible is restored to the pre-splash appearance rather than the new theme's.
The vector icon keeps the square silhouette and removes the bitmap decode; an adaptive icon would require redrawing the mark inside the adaptive safe zone.
Revisit the 810 ms duration, the motion-blur sample count or the data-gating if device testing shows the cold start feels long or the trails strobe.
