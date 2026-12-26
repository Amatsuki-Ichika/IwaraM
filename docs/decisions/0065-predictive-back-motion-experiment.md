# 0065 — Predictive-back motion experiment: three designs, three curves, three durations

Status: accepted

Superseded in part by 0068: the 预测返回 / 返回曲线 / 返回时长 developer rows, their `back_motion_*` preferences and flows are removed; `BackMotion.kt` fixes the motion to `ACTIVE_BACK_MOTION_STYLE = SPLIT`, `ACTIVE_BACK_MOTION_CURVE = STANDARD` and `ACTIVE_BACK_MOTION_DURATION = STANDARD` (320 ms).

## Problem

Predictive back was one fixed look everywhere: the page followed the finger at 1:1 and slid out, the underlying page shifted left 76 dp and dimmed 40%, and release always used LinearOutSlowIn with a 320 ms cap. The owner asked to keep the current motion and add three different designs, each with three curve choices and three duration choices, exposed through a temporary settings experiment before settling on one.

## Decision

### Shared spec (`ui/BackMotion.kt`)

`BackMotionStyle` (`SLIDE(0)` default, `LIFT(1)`, `SPLIT(2)`, `CURTAIN(3)`), `BackMotionCurve` (`DECEL(0)` LinearOutSlowIn default, `STANDARD(1)` FastOutSlowIn, `GENTLE(2)` cubic-bezier(.2,0,0,1)) and `BackMotionDuration` (`QUICK(0, 220ms)`, `STANDARD(1, 320ms)` default, `RELAXED(2, 420ms)`). Composition locals `LocalBackMotionStyle/Curve/Duration` are provided once in `MainActivity` from repository-backed flows. Pure helpers, unit-tested in `BackMotionTest`:
- `backPageState(style, p)` → translation fraction, scale, extra corner radius and curtain clip fraction: Slide `(p, 1, 0, 0)`; Lift `(p, 1−0.06p, 28p dp, 0)`; Split `(p, 1, 20 dp while moving, 0)`; Curtain `(0, 1, 0, p)`.
- `backCoverShiftPx(style, width, default)` → Slide `default` (76 dp), Lift / Curtain `0`, Split `0.18 × width`.
- `backCoverDimAlpha(style)` → 0.40 / 0.38 / 0.22 / 0.40.
- `backExitDurationMs(remaining, velocity, duration)` wraps `exitDurationMs` with the chosen cap; `backCurtainClipShape(fraction)` builds a left-clipped rectangle shape; `BackMotionCurve.easing()` maps curves. Settings are stored as `back_motion_style`, `back_motion_curve` and `back_motion_duration` in `IwaraRepository` with StateFlows, exposed by `VideoViewModel`, and shown as three temporary rows under Settings › Developer (预测返回 / 返回曲线 / 返回时长).

### Application

- **Overlay pages (`IwaraOverlayHost` → `OverlayPage`)**: an owned `Animatable` exit progress 0→1 replaces the AnimatedVisibility slide-out exit (exit = None), driving `p = frozen + (1−frozen)×e` with `backPageState` in the draw phase: translation, scale, rounded corner and curtain clip; the page is removed by `onExited` when the animation finishes. Gesture p uses the same state. Underlying covered pages / the main content use the style's cover shift and dim. Exit spec uses the chosen duration cap, speeding up with release velocity via `backExitDurationMs`, and the chosen curve for gesture releases (FastOutSlowIn for non-gesture closes, matching existing behaviour).
- **Player (`PlayerScreenContent`, `MainActivity`)**: the outer `playerSlide` is passed into the player as `slideFraction` and combined with its internal `backProgress` into one total progress; the page applies the same `backPageState` transform/clip instead of a plain translation. Entry also follows the design (page enters through the same state). Exit spec uses the chosen curve/duration cap; the main-content cover uses the chosen duration.
- **Settings and category pages (`SettingsScreen`, `SettingsCategoryPage`)**: gesture progress applies `backPageState` and the style's cover shift/dim; subpage / settings exit slide specs use the chosen duration cap and curve. The parent AnimatedVisibility remains the exit motion for these screens, so on release the frozen styled page slides out (full curtain clip animation on exit is currently only implemented for overlay pages and the player).
- **Cover / main-content returns**: main content and cover animations use `backCoverShiftPx` / `backCoverDimAlpha` and the selected duration; main-content cover easing stays FastOutSlowIn.

The default values reproduce the previous look on overlay pages and the player (Slide, LinearOutSlowIn release, 320 ms cap, 76 dp shift, 40% dim).

## Alternatives considered

**Replace every `AnimatedVisibility` slide with a fully custom p-driven exit on all screens.** Overlay pages and the player were migrated because they already own a p value; settings root and category pages still use parent slide-out on release, which keeps the change bounded while the experiment runs.

**Use `slideOutHorizontally` for all styles.** It can only translate; Lift's scale/corner and Curtain's left clip need a continuous progress value, so pages that animate their own exit use an Animatable p and compute transforms in `graphicsLayer`.

**Make Split move the top page 82% of the width as first sketched.** That left an 18% strip of the page on screen at p = 1 before hiding. Split was corrected to a full translation with a lighter 18%-width underlying shift and 22% dim; the preview HTML was updated to match.

## Consequences

The defaults change nothing on overlay pages (+player); settings/category release slides use the selected curve/duration and the main-content cover uses the selected duration. Lift and Split add a rounded clip layer during motion and Curtain uses a clip shape in the draw-phase graphics layer (no recomposition per frame; `pageExposed` still gates the layer). Changing the developer settings recomposes the provider subtree in `MainActivity`. Removing the experiment later means deleting the three `SettingsChoice` rows, preference accessors and the unused style/curve/duration branches, then fixing `BackMotion.kt` to the chosen values.
