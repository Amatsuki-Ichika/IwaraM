# 0060 — Unified Flow text transition and a fixed drift page switch

Status: accepted

## Problem

The temporary page-switch options (style A–D, speed, curve) from 0059 stayed in Settings › Developer after the owner picked 轻移 / 标准 / 标准; the owner asked to remove those temporary page-switch rows and their stored settings completely. Separately, the top-bar text swaps were three unrelated implementations: the title used a plain `Crossfade`, pill labels used a bespoke blur/drift in `PillLabel`, and the sort-chip label used `MorphChipLabel` with a tight rectangular clip. The owner asked for one unified text transition applied to the title (本地 / Iwara / 我的), pill labels and the sort-chip label, previewed as four options (流焦 Flow, 移焦 Rack, 逐字 Glyph, 推移 Push). After hand-testing the four styles behind a temporary developer row, the owner chose 流焦 Flow and asked to delete the temporary setting.

## Decision

### Fixed page switch (`Transitions.kt`)

`PageTransitionStyle`, `PageTransitionSpeed`, `PageTransitionCurve`, `PageSwitchTiming`, `pageSwitchTiming` and their `IwaraRepository` preferences / `VideoViewModel` flows are deleted, along with the three `SettingsChoice` rows in `DeveloperContent` and `PageTransitionStyleTest`. `pageSwitchSpec(density, dirOf)` is a fixed 轻移 · 标准 · 标准 transition: old page shifts 14 dp opposite the direction, scales to 0.992 and fades out over 110 ms (exit curve `(.3,0,1,1)`); new page slides from 14 dp on the direction side, scales 0.99→1 and fades in over 250 ms after 80 ms (enter curve `(.2,0,0,1)`). `PageSurface()` takes no settings and still paints an opaque page background with the entering page above the exiting one.

### Unified `MotionText` (`ui/components/MotionText.kt`)

`MotionText(text, style, color, align, animateWidth, clipSwapCapsule, direction, directionKey, startDelayMillis)` is fixed to 流焦 Flow; the four-style experiment and its stored `text_transition_style` preference are removed. It keeps the displayed old / new strings and an `Animatable(1f)` linear timeline in a `LaunchedEffect(text)`: on a text change it snaps the timeline to 0, sets `oldText = previous target`, `newText = text`, animates the timeline to 1 over 240 ms plus `startDelayMillis`, then collapses `oldText = newText` so the rest state is one plain `Text`. Layer states are computed in composition from `elapsedMs = progress × total − startDelay` through explicit millisecond nodes and `CubicBezierEasing.transform`. A state-mapped `updateTransition { if (state == targetState) 1f else 0f }` was deliberately not used: its rest target value is already 1, so on a text change the new target value is also 1 and the animation never starts (every style would look like an instant swap).
- measures old / new text with `rememberTextMeasurer` and, when `animateWidth`, interpolates the box width over 235 ms while FilterChip or the title row follows;
- draws old and new layers over each other, blurred with `Modifier.blur(radiusX, radiusY, BlurredEdgeTreatment.Unbounded)` so the halo is never clipped to the text's tight rectangular layer; animateWidth layers use `wrapContentWidth(..., unbounded = true)` so a wider old layer is not re-measured when the box shrinks;
- old layer 0→135 ms exit easing `(.55,0,.9,.55)`, x −dir·9 dp, scale 1→0.985, blur X 0→6 dp / Y 0→1 dp; new layer 40→240 ms enter easing `(.22,1,.36,1)`, x dir·9 dp→0, scale 0.985→1, blur X 7→0 dp / Y 1.2→0 dp;
- `directionKey` (title tab ordinal) is resolved once when the swap starts in `LaunchedEffect(text)` and stored in state, so per-frame recompositions cannot flip it; pills pass the 3↔4 compression sign; the sort chip always uses +1;
- `clipSwapCapsule` = sort-chip label: during a swap the label box is clipped with a capsule shape and keeps at least 32 dp height (chip height) so blur has vertical headroom and the old label disappears at the left of the caret; at rest the label is unclipped;
- `textMotionTotalMs(startDelayMillis)` = 240 + delay is the only remaining pure timing helper, covered by `MotionTextTest`.

### Wiring

- `MainActivity` title uses `MotionText` with `directionKey = currentTab.ordinal`; the Local page shows only the title word with no video-count suffix.
- `MorphPillRow` no longer has its own label blur/progress; each of the four slots renders `MotionText(text = newSpec label or "", direction = sgn, startDelayMillis = 60 for slot 4 else index×8)` with the slot's pill-shaped clip providing the shape boundary.
- `TopSortChip` → `SortChipVisual` → `MorphChipLabel` calls `MotionText(animateWidth = true, clipSwapCapsule = true, align = CenterStart, direction = 1)`.
- Settings › Developer contains only developer mode and status/logs; `DeveloperContent`, `SettingsCategoryPage`, `VideoViewModel` and `IwaraRepository` no longer carry any text-transition setting.

## Alternatives considered

**Keep all four styles as an internal enum for a later switch.** The owner chose Flow after device testing; removing Rack, Glyph and Push removes unused timing code, glyph splitting and its tests, and one developer row without losing a feature.

**Keep the temporary developer row until release.** The row and its preference had served their purpose once the owner picked Flow; deleting them now avoids shipping a dead experiment in Settings › Developer.

**Use `BlurEffect` on the text layer directly.** That clips the halo to the text's rectangular bounds (the reported artifact); unbounded `Modifier.blur` plus a shaped parent clip gives the pill / capsule edge instead.

**Feather the sort-chip right edge with an offscreen mask.** The capsule clip on the full-height label box already hides the old label before the caret and gives a shaped edge; a feather would need an offscreen layer whose bounds would re-introduce a rectangular clip around the blur.

## Consequences

`Settings › Developer` shows only 开发者模式 and 运行状态 / 日志 under the developer switch. The old `page_transition_style/speed/curve` keys and the test build's `text_transition_style` key are no longer read; they may remain on devices from earlier local builds and are inert. `MotionText` recomposes itself per frame for the 240 ms swap (short text only) and re-measures two short strings when the text changes. `MotionTextTest` covers the total duration and its delay offset.
