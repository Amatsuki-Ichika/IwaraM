# 0056 — Cold-start Compose mark follows the drawn system glyph, not the icon view rect

Status: accepted

## Problem

0054 sized the Compose splash mark by fitting the 650×420 drawable into the measured rect of `SplashScreenView.iconView`. On AOSP Android 16 (1080×2400, 420 dpi) that view is a 504×504 px (192 dp) square, but the system renders `windowSplashScreenAnimatedIcon` as a 108 dp adaptive-icon layer: the 75.9×49.04 dp `splash_mark` drawable appears at 75.9 / 108 × 504 ≈ 354 px wide and its white glyph is 350×226 px, only about 70% of the icon view. The Compose first frame therefore drew the mark 500 px wide (1.43× the system glyph), so the animation mark was visibly much larger than the system icon at the handover.

## Decision

On Android 12+, `MainActivity.measureDrawnGlyph` software-draws the icon view into an ARGB bitmap of its measured size and takes the bounding box of bright white pixels (alpha ≥ 128, RGB > 200) in icon-view pixels. That box is what the system actually shows, independent of platform version or OEM scaling; `SplashTimeline.markRectForGlyphBox` maps it back to the 645×413 Compose mark box using the path's real glyph bounds (x 0..643.05, y 1..416.78), centre-aligned and uniformly scaled. A glyph box whose aspect differs from the path's by more than 6% (for example an OEM white card filling the icon view, or a non-uniform stretch) is rejected. When pixel measurement fails or is rejected, `SplashTimeline.markRectForIconViewLayer` uses the platform model observed on AOSP 16: the drawable is a 108 dp adaptive-icon layer scaled to the icon view's short side, the 75.9×49.04 dp drawable is centred in that layer, the 650×420 vector viewport is fitted into the drawable box, and the (3.5, 1.1) group translation is subtracted. View scale is applied to the local glyph box and both paths use the root-view coordinates established in 0054; the overlay still falls back to `MARK_WIDTH_FRACTION` when no rect can be produced.

Measured on the Android 16 emulator: icon view 504×504 px at (288, 948); drawn glyph box local (76, 138) 350×226; computed mark rect (364.12, 1085.38) 350.83×224.64; the resulting glyph box (364.1, 1085.9)–(715.0, 1312.6) matches the system's drawn glyph (364–714, 1086–1312) within 1 px.

## Alternatives considered

**Keep fitting the drawable into the icon view rect (0054).** The icon view is the layer container, not the glyph; on AOSP 16 it overstates the mark by 1.43×, which is the reported defect.

**Assume the visible icon is 2/3 of the icon view.** The documented 240/160 dp and 288/192 dp ratios describe adaptive icons that fill the layer; `splash_mark.xml` pins its item to 75.9 dp inside the 108 dp layer, giving about 70% of a 192 dp view, and OEMs scale the icon area differently (ColorOS drew the same mark about 387 px wide on a 1080 px screen, AOSP 350 px).

**Drop the layer-list and draw a full-bleed vector.** ColorOS stretched a bare vector non-uniformly on the starting window, which the layer-list item fixed in 0049.

**Use only a fixed dp size or a fixed screen fraction.** Both were tried and failed across screen proportions and OEMs (0049, 0054).

## Consequences

The Compose first frame is measured from what the system draws and is within about 1 px of the system glyph on AOSP 16; the measurement runs once per cold start in the exit callback and allocates one icon-view-sized bitmap (504×504 px on the test device). Software drawing ignores hardware-only effects on the starting-window surface, and a white OEM card would be rejected to the 108 dp model; revisit with a device recording if an OEM renders the mark non-white. The fallback model and the glyph mapping are pure and covered by `SplashTimelineTest`; this record supersedes 0054.
