# 0063 — Temporary four-style pill selector motion experiment

Status: superseded
Superseded by: 0067

## Problem

`PillSelector` moved its indicator with a plain `animateDpAsState` tween between segment bounds — a simple slide for every pill segment control in the app (author segments, favourites, downloads, settings, player sheets). The owner asked to redo that motion with four distinct designs and, as with the earlier text-transition experiment, expose them directly through a temporary Settings › Developer option rather than previewing first.

## Decision

`ui/components/PillSelectorMotion.kt` defines `PillMotionStyle` (`SPRING(0)` default, `STRETCH(1)`, `GLIDE(2)`, `DROP(3)`), `LocalPillMotionStyle` (composition local, default `SPRING`) and the pure function `pillIndicatorFrame(style, from, to, p, elapsedMs)` returning a `PillFrame` (position/size in dp, alpha, scaleX/Y, blur in dp).
- SPRING 滑弹 (280 ms): `easeOutBackSmall` position/size with one small overshoot (about 4%), slight horizontal stretch and vertical squash mid-flight.
- STRETCH 拉伸 (300 ms): smooth (non-overshooting) travel with a stronger horizontal stretch (+16%) and vertical squash (−5%) mid-flight.
- GLIDE 浮掠 (260 ms): fast-out travel with alpha dipping to ~0.12, 5 dp blur in the middle, and a slight scale change, resolving clear at the destination.
- DROP 落印 (300 ms): first 40% shrinks and fades the old indicator in place; last 60% pops the new indicator at the target with a small overshoot and fading blur.

`PillSelector` keeps its public signature and measures segment bounds as before, but drives a linear `Animatable(1f)` timeline between the previous and new boxes (snapping on first placement, starting from the current frame box on rapid reselection) and renders the indicator from `pillIndicatorFrame` with `graphicsLayer` and unbounded `Modifier.blur`. The default segment label colour now animates through `animateColorAsState` (180 ms). The chosen style is stored in `IwaraRepository` as `pill_motion_style` (0..3, default 0) with a `StateFlow`, exposed through `VideoViewModel.pillMotionStyleFlow` / `setPillMotionStyle`, selected by one temporary `药丸切换` row in `DeveloperContent`, collected in `SettingsCategoryPage`, and provided to the whole UI tree in `MainActivity` via `LocalPillMotionStyle`. The top bar's 订阅 / 视频 / 图片 / 帖子 (本地 视频 / 作者 / 标签) pill row uses its own `MorphPillRow`, not `PillSelector`; its indicator highlight was switched to the same `pillIndicatorFrame` pipeline with an Animatable progress between the old and new selected slot boxes (defaults to Spring; the 3↔4 label morph still animates slot geometry separately). After the owner reported the setting had no effect, this top-bar row was added to the wiring.

## Alternatives considered

**Swap only the animation inside `PillSelector` and hardcode one style.** The owner asked for four options to hand-test on device first; a developer option mirrors the earlier text-transition workflow and lets every existing pill selector switch at once.

**Implement the motion with per-segment `animateDpAsState` values.** The four designs need coordinated centre/size/alpha/scale/blur state (and DROP is piecewise), which is clearer and unit-testable as a pure frame function than as four separate animatable graphs.

**Use a spring physics spec for all styles.** Spring physics makes the overshoot hard to bound and would give the stretch/glide/drop variants the same character; explicit eased timelines keep each style distinct and keep the overshoot small (one small overshoot only, no repeated wobble).

## Consequences

Changing the setting recomposes the provider subtree in `MainActivity` (a developer-only action). The indicator now recomposes per frame during a 260–300 ms switch (small composable). Removing the experiment later means deleting the `药丸切换` row, `pill_motion_style` accessors, `PillMotionStyle`/`LocalPillMotionStyle` and three of the four branches in `pillIndicatorFrame`, then fixing `PillSelector` to the chosen style. `PillSelectorMotionTest` covers stored-value mapping, durations, start/end boxes and each style's mid-flight signature.
