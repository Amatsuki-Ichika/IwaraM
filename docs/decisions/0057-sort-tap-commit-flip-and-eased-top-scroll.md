# 0057 — Sort switches on the tap frame with a per-card flip, and scroll-to-top uses the list's own decelerating scroll

Status: accepted

## Problem

The local library waited for the sort menu's 450 ms closing spring before committing a new sort, so the list only updated after the menu had fully retracted. The owner asked for the list to react at the moment an option is tapped while the menu closes in parallel, and chose the "逐卡上翻" card transition for sort changes: visible cards flip up and out in sequence, the list returns to the top in the new order, and the top cards flip back in. A first draft of the scroll-to-top button also lifted the top three rows of cards into place after the scroll; the owner rejected that settle animation, so the button must simply decelerate to the top and stop. A later custom scroll driver — pre-jumping to item 24 and animating the remaining distance with a fixed 520 ms ease-out-quart curve — produced the wrong motion on device: the pre-jump is visible from deep lists, the fixed duration makes the starting speed grow with the distance (a burst across a dozen rows), and estimation drift had to be corrected by a final snap. The owner reported the back-to-top motion as wrong and it was replaced by the list's own scroll animation.

## Decision

`TopSortChip` (in `MainTopBar`) calls `VideoViewModel.chooseSort` on the tap and closes the menu in the same handler; the commit no longer waits for `onTriggerVisibleChange`. `chooseSort` echoes the new `SortState` into `UiState` immediately (so the chip label and arrow change on the tap frame) and emits `sortRequested`; `commitSort` still runs `recompute()` and emits `sortCommitted`.

`LibraryScreen` collects `sortRequested` with `collectLatest`:
- In the 视频 view, `SortFlipController` snapshots the visible card keys from `LazyGridState.layoutInfo` in display order and starts `SortFlipCard` on every grid item: cards whose key is in the snapshot flip out (`rotateX −16°`, `translationY −26 dp`, `alpha 1→0`, 190 ms, 12 ms per card). The grid list is frozen to the pre-switch list while they flip, and `commitSort()` is called immediately in parallel with the flip-out rather than after it, so the background recompute normally finishes inside the flip-out. After the longest stagger the collector waits for `VideoViewModel.recomputeTick` to pass the value captured before the commit, swaps the frozen list to it, calls `requestScrollToItem(0)` on the same frame, starts the flip-in for the first eight cards (`rotateX 12°→0`, `18 dp` rise, `alpha 0→1`, 220 ms, 12 ms per card), and clears the controller after the longest stagger. `recomputeTick` is a monotonic counter bumped by the recompute worker after every applied generation, so waiting does not depend on `UiState` emitting: when the re-sorted list is structurally equal to the old one (all-equal sort keys or an empty library), `MutableStateFlow` conflates it and an identity wait would hang forever. `requestScrollToItem(0)` forgets the stale `lastKnownFirstItemKey`, so LazyGrid cannot re-anchor the list to the old first card's new index (the reported "was at the top, ends up down below" defect) and the grid stays exactly at item 0. If a new request cancels the transition, a `finally` block restores the frozen list and finishes the controller so cards cannot remain hidden. Each `SortFlipCard` also remembers a started-round token for its out and in animatables; the layer reads an animatable only when that token equals the controller's current token (otherwise the progress is 0, via `sortFlipProgress`). A card's `out` animatable from an earlier switch stays at 1 after it faded out, and its `snapTo(0)` runs in the effect after the tap frame, so without the token guard returning visible cards drew transparent with the −26 dp / −16° transform for one frame at the moment the option was tapped — the reported tap-moment flash before the otherwise normal flip.
- In the 作者 and 标签 views there are no cards to flip: the screen calls `commitSort()` immediately and scrolls the active list to the top with `animateScrollToTop`.

`animateScrollToTop` (both `LazyGridState` and `LazyListState` overloads) calls the list's `animateScrollToItem(0)` directly. Compose's built-in animation teleports through a deep list in bounded steps (100 × slots per line) while carrying its spring velocity across the teleports, and lands on item 0 at scroll offset 0 — the resting position below the content padding — with a non-bouncing spring, so there is no visible pre-jump, no distance-proportional burst and no final snap. It does not add any per-card lift, scale, or stagger after reaching the top.

The sort menu keeps its existing opening and closing springs; the menu's closing animation and the list transition run in parallel and do not wait for each other.

## Alternatives considered

**Keep committing after the menu closes.** That was the reproduced defect: a 450 ms wait before anything on the page changed.

**Recompute before flipping the visible cards out.** The grid would immediately show the new order at the old scroll position, so the cards flipping out would already contain the new content and the flip would stop representing the old list.

**Wait for the flip-out to finish before committing, then call `scrollToItem(0)` right when `UiState` changes.** That was the first implementation and it was rejected: the recompute wait left a blank gap between the flip-out and the flip-in, and the scroll call ran before the new list was laid out, so LazyGrid's key anchoring moved the list to the old first card's new index (and left a non-zero offset with the scroll-to-top button showing). Freezing the old list, committing at the start and requesting item 0 in the swap frame removes both.

**Animate the reorder with FLIP placement slides (preview 06 A–D).** The owner selected 逐卡上翻 (preview 07 C) as the sort-switch transition; the FLIP variants were illustrations only and were not shipped.

**Lift the top rows into place after the scroll finishes.** The owner rejected this settle animation as unqualified; it was removed from both the preview and the implementation.

**Play the flip on author and tag views too.** Those views are rows and a chip cloud, not cards; only the video view has cards to flip. They commit and use the same top scroll.

**Pre-jump to item 24 and animate the rest with a fixed 520 ms easeOutQuart.** That was shipped for one round and reported as wrong motion: the pre-jump alone moves a screen in one frame, the easing forces a distance-proportional initial speed (far too fast from 24 items out), and the average-size distance estimate can end short, leaving a snap. Compose's `animateScrollToItem(0)` already bounds composition with velocity-preserving teleports and decelerates with a non-bouncing spring that respects content padding.

**Let each card keep its previous `out` value until its effect resets it.** The effect's `snapTo(0)` runs after the tap-frame composition, so a card that faded out in an earlier switch drew at `alpha 0` (dipped −26 dp, tilted −16°) for one frame when the next switch started; the owner pinpointed the flash to that tap moment rather than the flip itself. Gating the progress on a per-round token (mirroring the flip-in guard) leaves the flip motion unchanged and removes the frame.

## Consequences

The chip label, the card flip, and the menu close all begin on the tap frame; the recomputed list data lands when the flip-out finishes (about 200–300 ms in the video view), which is still well inside the old 450 ms menu close. `sortRequested` is the UI trigger; `sortCommitted` remains the pure "recompute happened" signal covered by `VideoViewModelSelectionEchoTest`. `SortFlipTest` covers the per-round progress gating that keeps a previous switch's finished animatable from flashing visible cards on the tap frame. `collectLatest` cancels an in-flight transition on a repeated tap (the menu normally closes after the first tap); the cancelled coroutine's `finally` restores the frozen list and ends the flip so the next transition starts from visible cards.

The back-to-top scroll uses Compose's `animateScrollToItem(0)` non-bouncing spring deceleration with its built-in velocity-preserving teleports, so any depth glides to the resting top without a pre-jump or a final snap.
