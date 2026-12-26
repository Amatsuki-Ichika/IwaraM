# 0061 — Fixed three-column compact image grids

Status: accepted

## Problem

Image cards were laid out with `GridCells.Adaptive(120.dp)`, so a 360 dp-wide phone showed only two columns, while the image skeleton (approved in preview 08 and revisited in preview 11) shows a fixed three-column grid of compact 3:4 cards. The real cards also used `bodyMedium` (14 sp) titles and `labelSmall` stat text, making them taller than the skeleton blocks, and the author-page image grid used 10 dp gaps against the skeleton's 8 dp.

## Decision

`ImagesGrid`, the author page 图片 segment (`PagedGrid`) and `FavoriteImagesGrid` all use `GridCells.Fixed(3)`. `ImageCardOnline` keeps the same structure (3:4 cover with multi-image badge, 8 dp body padding, title → 4 dp → avatar/author → 6 dp → stats) but switches to compact type: a 12 sp semibold single-line title, the shared 18 dp `AuthorRow`, and a compact stat row with only likes and comments (11 dp icons, 10 sp / 13 sp labels, 6 dp top gap) so its height sits close to `SkeletonImageCard`; the age label moved onto the cover's bottom-left corner using the same `CardDateLabel` as video cards instead of wrapping inside the 3-column stat row. Author-page grids use `GRID_CARD_GAP` (8 dp) for both directions, matching `InfiniteGrid` and the skeleton builders.

## Alternatives considered

**Keep `Adaptive(120.dp)` and only restyle the cards.** Phones below 412 dp would still show two columns, so the skeleton (three columns) would still jump to a different arrangement on reveal — the mismatch the owner reported and asked to resolve in favour of the skeleton layout.

**Shrink every font through `LocalDensity` or a scaled typography.** That would affect unrelated text and make sizes device-dependent; explicit small styles on the image card keep the rest of the type scale untouched.

**Change only the main image feed, not favourites or the author image segment.** The same `ImageCardOnline` component is shared, and leaving some image grids at the old adaptive layout would make the same card appear in two different column counts across screens.

## Consequences

Every image grid now shows three columns regardless of width; on very narrow phones the cards get tighter (title ellipsis triggers earlier) but remain single-line and tappable. The compact stat row uses 10 sp labels, slightly smaller than the 11 sp `labelSmall` used by post cards. The author page image grid becomes denser with no horizontal scroll and the same 8 dp gap as its skeleton.
