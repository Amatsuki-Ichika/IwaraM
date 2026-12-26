# 0067 — Tilted drawer entrances, shared drag-select pill module and predictive-back fixes

Status: superseded
Superseded by: 0068

## Problem

The first pass of the unified drawer was a floating card inset from the sides and bottom, which the owner rejected: the drawer must stay full width and meet the screen bottom without a border, as if it continued below the screen. The four rise-family sheet animations looked too similar; the owner wanted entrances that appear at a small angle and then rotate upright. Of the four pill indicator motions only Glide was acceptable, the other three had to be redesigned, and the fixed pill selectors and the floating home bottom bar duplicated animation and drag logic — both must share one module that supports dragging the highlight box to select (only the bottom bar keeps its floating-bar stretch). The bottom bar also needed selectable whole-bar morph effects, with its tab-switch animation following the pill motion setting. Dialogs opened from drawer actions replaced the drawer without playing its exit animation. A developer switch was requested for shrinking the page behind an open drawer with background-coloured fill instead of a black void. Predictive back showed inconsistent release feel, pages occasionally resting at a wrong offset and occasional surface bleed-through around the player.

## Decision

### Drawer shape and motion (`AppBottomSheet`, `SheetMotion.kt`, `SheetCloseController`)

- The drawer panel is full width and flush with the screen bottom: only the top two corners are rounded (28 dp), bottom corners are square, no border and no side/bottom inset. `graphicsLayer` applies the motion frame (translation, scale, rotation, pivot, corner radius, blur, shadow) in the draw phase.
- `SheetMotionStyle` becomes four angled entrances that appear tilted and rotate upright: `TILT` 仰翻 (default, 420 ms; 20° around the bottom X hinge, 44 dp rise), `YAW` 侧翻 (400 ms; −22° around Y plus 2.2° Z and 48 dp from the right), `SWAY` 轻摆 (380 ms; 3.4° Z, 9° X, 36 dp rise, small settle easing) and `LEAF` 翻页 (460 ms; 34° bottom hinge, 0.86 vertical squash, corners 40→28 dp, 6 dp blur clearing to 0). Position/scale use the emphasised curve while rotation lags 16% behind, so the tinted angle is visible before the panel straightens. Pivot is the bottom-centre edge and `cameraDistance` is 12.
- `LocalSheetCloseController` (`closeThen`) lets drawer actions play the drawer's own exit animation, then invoke the follow-up (opening a centre dialog) after `onDismiss`. Local video actions (match ID, remove, delete, integrity) and the online video action sheet's integrity row use it.
- `sheetBackdropRecede` (default true) is a temporary developer switch; when on, the Activity root shrinks the page to 0.94 with 22 dp corners and paints the exposed area with `colorScheme.background` instead of black (scrim stays at 42%).

### Pill motion, shared module and bottom-bar morph (`PillSelectorMotion.kt`, `PillSelectionCore.kt`, `BarMorph.kt`)

- `PillMotionStyle`: `FLIP` 翻片 (0, default), `SPREAD` 铺展 (1), `GLIDE` 浮掠 (2, unchanged) and `HOP` 轻跃 (3). FLIP collapses the old indicator edge-on then opens the new one with one small overshoot; SPREAD moves the leading edge ahead and lags the trailing edge; HOP arcs 4 dp upward with a 5% scale bump.
- `PillSelectionCore.kt` is the shared module: `PillIndicatorState` drives the frame timeline (first placement snaps, interrupted switches continue from the current frame), `PillIndicatorBox` renders it, and `Modifier.pillDragSelect` implements hit testing (`pillHitIndex` with dead zone, `clampPillCenter`), cross-segment haptics and drag-start / move / end / cancel callbacks. `PillSelector` (fixed, no floating-bar deformation) and `TabGlassBar` (floating, keeps its glass stretch/lag) both use it; dragging moves the highlight under the finger and commits the hovered segment on release.
- `BarMorphStyle`: `SQUEEZE` 挤压 (default), `TILT` 倾摆, `RISE` 涌起, `PULSE` 呼吸, driven by a 0→1 pulse on selection change via `LocalBarMorphStyle`; the indicator move inside the bar follows `LocalPillMotionStyle`.
- Preferences `bar_morph_style` and `sheet_backdrop_recede` live in `IwaraRepository` with StateFlows on `VideoViewModel`; both appear under Settings › Developer.

### Predictive back fixes

- `combinedBackProgress(gesture, slide)` replaces `gesture + slide` in the player: the outer exit slide now continues from the frozen gesture progress to 1, matching the momentum-derived exit duration (previously the page reached off-screen at `slide = 1 − gesture` and sat there for the rest of the animation).
- `BackVelocityTracker.velocityAt(now)` returns 0 when the last progress event is older than 150 ms, so pausing before release no longer flings with stale speed.
- Cancelled gestures animate back instead of snapping: the overlay host, player, settings root and settings category page settle progress to 0 with the chosen duration and `FastOutSlowInEasing` while the main-content cover tweens back in sync.
- Reopening a page mid-exit no longer reuses frozen progress: `SettingsScreen` is keyed by `settingsSeq`, and each category open increments a token included in `key(category, categoryToken)`.
- The player surface is a `TextureView` (inflated from `res/layout/player_view_texture.xml` with `app:surface_type="texture_view"`) so scale, rounded-corner and curtain clipping apply to the video instead of leaving a SurfaceView hole that bled outside the transformed page. `PlayerLiveBackdrop` captures TextureView frames via `getBitmap` and keeps the SurfaceView/PixelCopy path as fallback.

## Alternatives considered

**Keep the inset floating card and only remove the bottom border.** The owner explicitly asked for a full-width drawer emerging from the screen bottom; insetting the sides contradicts that silhouette.

**Animate rotation and translation with the same easing.** The tilted state would flash past and the entrance would read like a scale/translate again; delaying rotation reveals the angle before settling.

**Build a second drag implementation for `PillSelector`.** The hit test, dead zone, clamping, haptics and indicator timeline are identical to the bottom bar; a shared module avoids drift and lets both pick up future motion styles.

**Keep SurfaceView and hide the video during predictive back.** That avoids bleed but loses the live picture during the gesture; TextureView keeps the video inside the transformed and clipped page.

## Consequences

Drawers now cover the full width and sit on the screen bottom, with top-only rounded corners; dialogs opened from drawers wait for the drawer exit (190 ms). Drag-selecting a fixed pill selector commits on release and shows the hovered segment highlighted; the glass bottom bar keeps its drag deformation and gains one of four pulse morphs on every selection change. `SheetMotionStyle` / `PillMotionStyle` stored values 0..3 map to the new names; existing Glide (2) selections remain Glide. The developer rows for pill switch, sheet motion, bar morph and page shrink-behind-sheet are temporary experiments. `PlayerView` now renders through a `TextureView`, which follows Compose layers and clips exactly; the live glass button backdrop captures it with `TextureView.getBitmap`. `SheetMotionTest`, `PillSelectorMotionTest`, `BarMorphTest`, `BackVelocityTrackerTest` and `BackMotionTest` cover the new pure logic.
