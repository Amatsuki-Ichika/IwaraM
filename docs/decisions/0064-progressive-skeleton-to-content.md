# 0064 — Progressive skeleton-to-content replacement in place

Status: accepted

## Problem

Skeletons approximated the real cards but not their slots: video card skeletons were ~6 dp shorter, image skeletons ~7 dp shorter, post skeletons had one title line and two body lines while real posts could render two title lines and up to three body lines, playlist / download / history skeletons used different line heights. On first load the skeleton overlay faded out while real cards played a per-row fade + 0.985→1 scale reveal; on pagination the footer skeletons vanished and new cards entered with a 45 ms sequential fade / 12 dp rise / cover-blur entrance. Covers and avatars showed a flat grey box until Coil finished. The owner asked for every loading page to behave like a seamless hand-off: skeletons appear in the exact final geometry, then real text replaces the skeleton as soon as data is ready and real images replace their skeleton blocks as they load, with no whole-card jumps or flashes.

## Decision

### Slot parity (`IwaraSkeletons.kt`, `VideoCard.kt`, `IwaraCards.kt`)

Skeleton composables now mirror their real counterparts slot-for-slot:
- `SkeletonVideoCard` uses a 20 dp title slot (`bodyMedium` line height), `VideoCardSpec` gaps, a 16 dp author row and a 15 dp tag row.
- `SkeletonImageCard` uses a 16 dp title slot, 4 dp gap, 18 dp author row, 6 dp gap, 13 dp stat slot with two 26×9 bars (the real stats row lost its time item), and 8 dp padding.
- `PostCard` now reserves two title lines and three body lines (using `minLines`/`maxLines`) and `SkeletonPostCard` mirrors those slots (2 title 20 dp slots, 18 dp author, 3 body 16 dp slots, 16 dp stats).
- `SkeletonAccountRow` mirrors `AccountListRow` (14 sp name + 12 sp handle in 20/16 dp slots, 40 dp avatar, 48×26 pill, 60 dp row); `SkeletonPlaylistRow` mirrors the 64 dp playlist card; `SkeletonHistoryRow` mirrors the 140 dp 16:9 thumbnail + 24/20/16 dp right column (and `HistoryRow` title is capped to one line so the row height equals the thumbnail-driven skeleton); `SkeletonDownloadRow` reserves the 24/16/48 dp rows of a successful download card.
- `SkeletonProfileHeader` mirrors the 80 dp author row and the two 48 dp-touch-height (40 dp visible) buttons.

### Progressive images and text

- Video covers (`VideoCardContent`), image covers (`ImageCardOnline`), history thumbnails (`HistoryRow`), card author avatars (`AuthorRow`, `AccountAvatar`, comments `Avatar`) render a same-sized `SkeletonBox` until Coil reports success (or error), then crossfade the image in over 180 ms on covers and drop the skeleton for small avatars. `SkeletonBox` uses the theme-aware palette and reads the list's existing shimmer host when one is active.
- Real text renders immediately when the item data arrives; because slots match, replacing the skeleton text bars does not move anything.
- Whole-card animations were removed from loading hand-offs: `SkeletonRevealItem` is now a pass-through wrapper (kept for keyed call sites), `InfiniteGrid` renders items directly without `SkeletonReveal` / `FeedEntrance`, the first-load skeleton is shown while loading and removed immediately when items exist (no 160 ms fade overlay), and `resetEntrancePlayed()` is a no-op kept for the existing onStop call. Pagination appends in place without scrolling the list; footer skeletons remain while `loading` is true and are replaced by real items at the same grid positions.
- Comment skeletons are rendered as cards matching `CommentItem` and use the list's 10 dp row spacing; `SkeletonBelowHeader` accepts a top padding so the author-page loading skeleton starts below the sticky bar + grid gap, matching the real grid's first row.
- The author video grid treats the first page as a skeleton while either profile resolution is loading or the author is already `READY` and its video list is loading with no rows yet, so UUID-backed authors no longer drop from the profile skeleton to a spinner for the first video page. Its `animateItem()` modifier sits on the lazy item root (passed through `SkeletonRevealItem`'s modifier) because `LazyLayout` reads item animation specs only from the root placeable.
- `InfiniteGrid` does not auto-scroll after a pagination append: the earlier batch tracker (`BatchTracker` / `appendStartInShown`) scrolled to the new page's first item once the append was detected, which pulled the feed down by itself while the user was still scrolling through the previous page. With in-place footer replacement the appended items already appear directly below the viewport, so the reading position stays where the user left it; the tracker and its helper are removed with the scroll.
- `SkeletonShimmerHost` always composes the same `CompositionLocalProvider { Box { content() } }` structure whether `enabled` is true or false, only swapping the shimmer state it provides to `null` when inactive. The host wraps the real grid in `InfiniteGrid` and the paged profile grids, and `enabled` flips on every pagination start / end; a separate bare `Box { content() }` branch for the disabled state changed the subtree's composition identity each time, so Compose tore down and rebuilt the `LazyGrid` and every visible card, resetting each card's cover-loaded state and replaying the skeleton-to-cover fade — visible as cards flickering every time loading began or ended.

## Alternatives considered

**Keep whole-card fade / scale reveals and only fix sizes.** With identical slot heights the reveal still hid the skeleton and faded a card in from blank, which is the flash the owner asked to remove; direct replacement with per-image crossfades reads as "text replaces text, image replaces image".

**Use `SubcomposeAsyncImage` or Coil placeholder drawables for every cover.** Coil's default crossfade was deliberately disabled for grid scrolling performance (ADR about feed entrance); a lightweight state flag plus `SkeletonBox` keeps shimmer/themed blocks and a 180 ms manual fade without enabling Coil crossfade for every card.

**Fix post cards by leaving them variable and letting the skeleton be approximate.** A variable height cannot be seamless; reserving two title lines and three body lines makes every post card equal height and matches the skeleton. Short titles / bodies now occupy blank reserved lines.

**Show pagination skeletons for a full page size.** Footer counts stay at the existing small number (video 4 / image 6 / post 2); real items replace the first footer slots and extend below — heights now match, so the visible replacement is seamless.

**Return a bare `Box` from `SkeletonShimmerHost` when shimmer is off.** The shorter tree looked equivalent because `LocalSkeletonShift` has a null default, but the changed call-site structure discarded the wrapped `LazyGrid` subtree on every loading toggle, which is what made cards blink; keeping one stable Provider + Box structure costs an idle composition local and nothing else.

## Consequences

Feed cards no longer use the sequential entrance animation; scrolling is calmer and loading stands don't flash. Post cards are taller and reserve empty title/body lines for short posts; history titles are single-line. Covers/avatars show static theme-aware skeleton blocks (not animated shimmer) when their list is no longer in `loading` state, because the host shimmer only runs while a load is active. `SkeletonRevealItem` parameters are retained for compatibility. `Json`-driven data still arrives per page, so "text ready" is per page; only images are progressively resolved within a page.
