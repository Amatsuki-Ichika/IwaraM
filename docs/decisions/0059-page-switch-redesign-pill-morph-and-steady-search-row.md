# 0059 — Page-switch redesign with speed and curve options, pill-row morph, and a steady search row

Status: accepted

Superseded in part by 0060: the temporary page-switch style / speed / curve rows and their preferences are removed and page switching is fixed to 轻移 / 标准 / 标准; the title, pill labels and sort-chip label now share `MotionText`.

## Problem

The four experimental page transitions (0058) were judged not elegant: both pages were transparent during the cross-fade so the outgoing and incoming grids showed through each other as a double exposure, and D was still the old full-width slide. The owner asked to redesign all four, add a page-switch speed setting and selectable easing curves, and animate the top pill row between the local page (3 pills: 视频 / 作者 / 标签) and Iwara (4 pills: 订阅 / 视频 / 图片 / 帖子): the first three pills compress and shift left, a fourth enters from the right, and the labels cross-fade through a motion blur to the new titles. The owner also asked not to touch the search bar, but to stop the search button and sort button from flashing during a page switch, and later pointed out that when the sort chip's label gets shorter (发布时间 → 最新) the extra characters must fade out to the left of the caret instead of sliding under the arrow.

## Decision

### Page transitions (`Transitions.kt`)

`PageTransitionStyle` is now `PUSH(0)`, `ZOOM_THROUGH(1)`, `SHEET(2)` and `DRIFT(3)` — A 推页 / B 穿层 / C 浮层 / D 轻移 — with no "existing slide" variant left. The owner picked 轻移 / 标准 / 标准, so `DEFAULT` and the unset preference default are `DRIFT(3)` with standard speed and curve. `PageTransitionSpeed` (0 Relaxed 1.3×, 1 Standard 1.0× default, 2 Brisk 0.8×, 3 Turbo 0.65×) and `PageTransitionCurve` (0 Standard `(.2,0,0,1)/(.3,0,1,1)`, 1 Soft `(.33,1,.68,1)/(.32,0,.67,0)`, 2 Brisk `(.22,1,.36,1)/(.64,0,.78,0)`, 3 Sharp `(.16,1,.3,1)/(.7,0,.84,0)`) are stored beside the style in `IwaraRepository` (`page_transition_speed` default 1, `page_transition_curve` default 0) and exposed through `VideoViewModel` flows; all three appear as `SettingsChoice` rows in `DeveloperContent` while developer mode is on. `pageSwitchTiming(style, speed)` is a pure function returning scaled `exitMs / enterMs / enterDelayMs / totalMs` (PUSH 320/320/0, ZOOM_THROUGH 140/280/70, SHEET 320/340/0, DRIFT 110/250/80 at 1×). `pageSwitchSpec` builds the enter/exit transitions from it, using the curve's eased-out enter and matching accelerated exit; direction-aware styles mirror with the tab/segment direction. `AnimatedVisibilityScope.PageSurface` wraps every page inside an `AnimatedContent`: it paints `colorScheme.background` opaquely (no cross-exposure), puts the entering page above the exiting one with `zIndex`, and for SHEET animates 22 dp top corners plus a shadow to zero over the enter duration.

### Top bar (`MainTopBar.kt`)

`MainTopBar` replaces `LibraryTopBar`, `IwaraTopBar` and the tab-level `AnimatedContent` cross-fade in `MainActivity`:
- `MorphPillRow` keeps one `updateTransition` over a `PillSpec(labels, selected)`: each of four slots animates its left/width/alpha between the 3-slot and 4-slot geometry (slot 4 is parked off the right edge with alpha 0, so it slides in / out), the active highlight interpolates between the old and new selected slots, and each slot label cross-fades with `BlurEffect` 0→4 dp / 4→0 dp and a few dp of horizontal drift (API 31+; lower versions fall back to alpha). The morph uses a fixed 360 ms and its own curve `cubic-bezier(.22,1,.36,1)` — the page-switch speed and curve settings only affect page content, not the top bar.
- The search / sort / rating row is one persistent composition shared by 本地 and Iwara (video segments): `CompactSearchSlot` stays mounted (ball untouched), and its trailing slot holds a single `TopSortChip` plus one `SelectorChip`. Only the sort label cross-fades in place with a 190 ms blur, while the chip width follows the animated label width; `MorphChipLabel` measures the old and new strings and clips the label region inside the chip so the old, longer label disappears at the left of the caret instead of overlapping the arrow.
- Extra rows (result chip, tag suggestions, selected-tag row, active-filter chip) render below for the current tab; 我的 and the Iwara 订阅 segment hide the search row with `AnimatedVisibility`, and 我的 hides the pill row too.
- Blur shape: the search capsule's expand / collapse blur uses `BlurredEdgeTreatment(RoundedCornerShape(50))`, the search field's content blur and the top-bar pill / sort-chip label blurs use `BlurredEdgeTreatment.Unbounded` so the halo is not clipped to a tight rectangle. The unified text transition with its shape-aware padding / right-edge feather is previewed as 10 and pending the owner's pick.
- `ImportProgressBar` and `sortFieldLabel` moved out of the deleted `LibraryTopBar`/`SearchSortRow` paths and are shared from `LibraryScreen.kt`.

## Alternatives considered

**Keep the old four variants and only add speed / curve.** The owner asked to redesign all four because the transparent cross-fade produced double-exposed pages; painting the page surfaces and replacing the motion were both required.

**Apply the page-switch speed and curve to the pill morph as well.** The owner clarified the settings target page switching, not the top bar; the pill morph keeps its own fixed 360 ms and curve.

**Keep an `AnimatedContent` cross-fade for the top bar.** That was the source of the search / sort flicker: both complete top bars were composed semi-transparently and their search balls and sort chips overlapped. A single persistent row eliminates the ghosting instead of shortening it.

**Clip the sort label with ellipsis or let the chip jump to the new width.** Ellipsis would show a "…" flashing before the arrow, and an instant width jump flickers the right edge; an animated clipped label width matches the caret boundary and keeps the rating chip fixed.

**Keep the raw stored style values from the previous experiment.** The stored `page_transition_style` is 0..3 across A–D in the new order; devices that had picked B/C/D during the experiment now map directly to the redesigned B/C/D, which is acceptable while this remains a developer experiment.

## Consequences

`PageTransitionStyleTest` covers the new stored-value mappings, distinctness, base timings and speed scaling. Settings rows are temporary and gated by developer mode, matching 0058; removing them leaves the prefs keys unused and everything falls back to DRIFT / Standard / Standard. The stored-value fallback for out-of-range styles is also DRIFT. `MainTopBar` now owns the top bar state subscriptions and per-tab extra rows; the old `LibraryTopBar` / `IwaraTopBar` composables and the top-bar `AnimatedContent` are deleted. The pill morph animates layout width / offset for four small buttons for 360 ms (acceptable; scoped to the bar), and `MorphChipLabel` re-measures two short strings on a sort-label change. Sort-chip label clipping is part of the fixed search row; choosing a sort inside the local page also uses the clipped label animation, which keeps the old label from crossing the caret there too.
