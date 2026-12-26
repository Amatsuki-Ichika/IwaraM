# 0053 — Search bars expand with the anchor-menu spring

Status: accepted

## Problem

The local-library and Iwara top-bar search slots grew from a 44 dp circle into the full-width pill with a plain 260 ms width tween, while the app's small menus expand with the `AnchorMenu` spring morph. The user asked for every search bar to use the same transition as the button menu expansion.

## Decision

`SearchSlotMotion` is a pure frame model that reuses `AnchorMenuMotion` directly: the open width follows `AnchorMenuMotion.openProgress` (the same 450 ms spring with one roughly 2.7% overshoot), the whole-surface blur is `AnchorMenuMotion.surfaceBlur` (7 dp peak at 60 ms, gone by 190 ms), content blur is `AnchorMenuMotion.openContentBlur`, and closing follows `AnchorMenuMotion.closeProgress` from the open progress already elapsed, so an interrupted opening closes continuously. The width factor is clamped at zero on close so the spring's tail overshoot cannot shrink the circle below 44 dp and clip the icon. `CompactSearchSlot` drives the frame from `withFrameNanos` and starts at the target frame on first composition, so tab switches and rotation restores do not replay the animation. The sort and rating chips move into a `trailing` slot rendered beneath the pill: while the search expands or collapses their alpha follows the gap between the pill's right edge and their left edge, and they lose pointer input until the animation settles. In the collapsed resting state they stay fully opaque and tappable regardless of the geometry (`searchSlotChipAlpha`), so a narrow row or a large font scale cannot hide the chips or swallow their taps. The collapsed transparent tap layer covers only the slot left of them. `SearchPill` gains content alpha, content blur and an interactive flag; the magnifier icon is the anchor and stays unfaded. The filter sheet's two search fields stay full-width and have no expansion transition.

## Alternatives considered

**Keep the width tween and add only a blur pulse.** Cheaper, but the expansion would still use a different time curve from the menus, which is what the user asked to unify.

**Open the search field as a separate Popup like `AnchorMenu`.** A popup would take the text field out of the top bar's layout and fight the IME and focus handling that `CompactSearchSlot` already manages.

**Scale the pill from its centre.** It would move the magnifier icon sideways during the animation; keeping the icon at the left anchor and growing to the right matches the menu growing from its trigger corner.

## Consequences

Both top-bar search slots share one motion, covered by `SearchSlotMotionTest`, which asserts the frame values equal `AnchorMenuMotion`'s. On Android 12 and below `Modifier.blur` has no effect and only the spring and fades remain, as with `AnchorMenu`. Chips remain composed while the search is open (alpha zero) instead of being removed; they are small and keep their menu state across expand and collapse.
