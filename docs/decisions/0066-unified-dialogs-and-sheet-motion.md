# 0066 — Unified dialogs, floating hierarchical drawers and four rise-family sheet motions

Status: superseded
Superseded by: 0067

## Problem

The app drew centred dialogs through two unrelated implementations: the self-drawn `AppDialog` (28 dp corners, icon stacked above the title, text-only buttons) and several stock Material `AlertDialog`s (sign-out, playlist create / delete, 18+ notice, library link / remove), which looked different from each other and from the rest of the app. Because dialogs carried explanatory paragraphs, the stacked icon left an awkward empty line once that text was removed. Bottom drawers were edge-to-edge sheets with custom per-sheet title rows, subtitles and a 32% scrim, with no visual separation from the page behind them. Settings rows also exposed ⓘ icons that opened long explanation dialogs, and drawer rows carried subtitle small print instead of naming consequences directly. After the preview round the owner asked to: move the dialog title beside its icon; base drawer motion on 上浮 (Rise), drop the other three candidates and extend it into three more elegant designs in the same family; and ship a test build directly.

## Decision

### Dialogs (`ui/components/AppDialog.kt`)

- One component for every centred dialog; the remaining Material `AlertDialog` call sites (sign-out, playlist create / delete, onboarding 18+ notice, library link / remove) were migrated to `AppDialog`.
- Visual spec: 24 dp corners, `surfaceContainerHigh` surface, 1 dp hairline border, 24 dp shadow, 50% scrim, max width 310 dp. The 40 dp circular icon sits in the same `Row` as the title (icon left, title right, vertically centred); with no icon the title sits alone.
- Buttons are capsules: ghost cancel, filled primary confirm, soft danger confirm (`error` at 16%), optional ghost neutral action (`neutralText` / `onNeutral`, e.g. 忽略此版本); a custom `confirmTint` renders a ghost button.
- Copy follows the self-explanatory rule: dialogue titles carry the object and consequence (「清空 N 条观看历史？」「删除播放列表「…」？」「彻底删除（含文件）？」「检查文件完整性（只读）」), bodies only keep necessary data (file name, release notes, failure reason) rather than paragraphs.
- Entry animation reuses the sheet motion frame with the current `LocalSheetMotionStyle`; exit is a 190 ms fade/scale; the window lingers 190 ms + 80 ms before dismissal so exit frames are drawn.

### Floating drawers (`AppBottomSheet`, `SheetComponents.kt`)

- `AppBottomSheet` now takes an optional `title` and `headerActions` and renders a unified header (handle, single-line title, optional trailing actions, circular close button). `VideoActionsSheet`, `ImageActionsSheet`, `LocalVideoActionsSheet`, `GlobalFilterSheet`, `DiagnosticsSheet` and `PlayerSourcesSheet` pass their titles; the latter was moved off its custom overlay onto `AppBottomSheet`.
- Drawer panel: inset 8 dp from left / right / bottom, 28 dp corners, shadow and hairline border, drawn with `graphicsLayer` (shape / clip / shadow / transform) instead of a `Surface` so the entry animation can morph corners.
- Shared `SheetGroup` / `SheetRow` rows: rounded 18 dp group on `surfaceContainer`, 36 dp circular icons, single-line titles, trailing status or chevron, danger tint; no subtitles.
- Hierarchy: while a drawer is open, the Activity content behind it recedes — scale 0.94 (origin top-centre), translate −4 dp, radius 22 dp, covered by a 42% black scrim drawn above the scaled content at the Activity root (`MainActivity`), driven by `SheetScrimState.alpha` mirrored from the drawer's scrim animatable. `sheetBackdropFrame(progress)` is the pure mapping.

### Sheet motion experiment (`ui/components/SheetMotion.kt`)

- `SheetMotionStyle`: `RISE(0)` 上浮 (default), `LIFT(1)` 浮影, `SWELL(2)` 漫起, `DRAW(3)` 提幕. `LocalSheetMotionStyle` is provided in `MainActivity` from repository flow `sheet_motion_style` (prefs + StateFlow, setters on `VideoViewModel`), exposed as the temporary Settings › Developer row 抽屉动效.
- `sheetMotionFrame(style, p)` (pure, tested in `SheetMotionTest`) returns translation, scale X/Y, corner radius, alpha, blur, shadow, content alpha and content translation:
- RISE 260 ms: 28 dp lift, 0.98→1, no blur.
- LIFT 320 ms: 44 dp lift, 0.97×0.94→1, 6 dp blur clearing, shadow 6→24 dp.
- SWELL 340 ms: 56 dp lift, 0.93×0.84→1, corners 34→28 dp, content fades / rises 12 dp with a 28% delay, easing `SmallSettleEasing` (one ~0.8% overshoot).
- DRAW 380 ms: 72 dp lift, 0.88×0.78→1, corners 44→28 dp, 8 dp blur clearing.
- `AppBottomSheet` animates `openProgress` with the chosen duration and easing (`LinearEasing` in frame terms: frames are linear maps, easing is applied by the animator), with transform origin bottom-centre. Drag-to-dismiss and predictive back keep a separate `dragFraction` (fraction of panel height) so they continue to follow the finger; closing from a drag continues along the drag direction instead of snapping back. Blur uses `graphicsLayer.renderEffect` with `BlurEffect` on API 31+ (ignored below).

### Copy and settings cleanup

- `AppEntryCard` no longer accepts `info` / `onInfo`; the ⓘ explanation dialogs in `SettingsCategoryPage` (including the super-resolution model description dialog) were removed. Affected settings state their effect in the title instead (for example 默认 R18（只显示 R18 并隐藏分级筛选）, 默认每次打开播放页启用超分, 横屏控制条边距（竖屏固定 16dp）) and temporary developer rows no longer carry explanatory subtitles.
- Super-resolution models keep their option labels; `SuperRes.desc` is no longer shown anywhere. Integrity-check running content is now just the indeterminate progress bar; confirm / running / result dialogs keep only necessary text.

## Alternatives considered

**Keep Material `AlertDialog` for the newer dialogs.** They use the platform dialog theme and could not match the unified container, icon-beside-title header or pill button language, which is exactly what the preview phase was meant to remove.

**Apply the motion only to drawers and leave dialogs on scale/fade.** The preview showed the same motion set on both surfaces; sharing `sheetMotionFrame` keeps dialogs and drawers consistent for the same setting and avoids a second animation spec.

**Slide drawers from fully off-screen for every style.** A full-height slide hides the floating-card character (8 dp gap, shadow, corner morph); the rise family starts slightly below the rest position so the card visibly lifts off the page while the page behind recedes.

**Animate with per-frame composition state.** All transforms are read inside `graphicsLayer` lambdas from `Animatable`s, so entry and drag frames only redraw the layer (no recomposition per frame).

## Consequences

The default (`RISE`) makes drawers and dialogs rise slightly and fade in, with exit 190 ms; the page behind drawers now scales and dims in the Activity root, which requires the scrim to live outside the scaled content (moved from `MainContent` to the root `Box`). `AppBottomSheet` call sites should pass `title` to get the unified header; a sheet without `title` has only the handle and close-less body (none remain). Removing the experiment later means deleting the `抽屉动效` row, the `sheet_motion_style` accessors, `SheetMotionStyle` / `LocalSheetMotionStyle` and three branches of `sheetMotionFrame`, then fixing the drawer to the chosen style. `SheetMotionTest` covers stored mapping, durations, easing overshoot bound, start / rest frames, per-style mid-flight signatures, shadow deepening and the backdrop frame. Material `AlertDialog` imports may remain unused in migrated files until a cleanup pass.
