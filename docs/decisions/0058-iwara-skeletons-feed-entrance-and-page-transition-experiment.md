# 0058 — Iwara skeletons, batch feed entrance and an experimental page-switch setting

Status: accepted

Superseded in part by 0059, 0060 and 0064: the page-switch style variants (`PageTransitionStyle`, `pageSwitchSpec(style, density)`), the `SkeletonRevealItem` entrance animation, `BatchTracker` and the pagination auto-scroll are removed; the skeleton kit, first-screen/footer skeleton rules and the whole-screen feed entrance stay as described here.

## Problem

Iwara feeds, the author page and the secondary lists showed a centered spinner or blank space until the first page arrived, then content popped in; only one trailing row of a paginated feed appeared to load, and card entrance used a single 24 px rise with `index % 8 × 30 ms`. The owner confirmed four previews: whole-screen sequential entrance for online feeds, skeleton placeholders on every Iwara section with a whole-card staggered reveal, a fixed top bar during page switches, and the page-switch variants kept only as a temporary developer-options experiment (A/B/C new, D existing).

## Decision

`IwaraSkeletons.kt` owns the skeleton kit: `SkeletonBox` draws a theme-aware base plus a diagonal white sweep whose progress comes from one `rememberInfiniteTransition` per `SkeletonShimmerHost` (read in the draw phase; system animator scale 0 renders static blocks). `skeletonPalette(dark, cardColor, onSurface)` is a pure function: dark mode keeps `#252932` with a 10% white sweep, while light mode derives a soft grey from `surfaceContainerHighest` toward `onSurface` (12%) with a 55% white sweep, so placeholders no longer render as dark blocks in the light theme. `SkeletonVideoCard`, `SkeletonImageCard`, `SkeletonPostCard`, `SkeletonAccountRow`, `SkeletonCommentRow`, `SkeletonPlaylistRow`, `SkeletonHistoryRow`, `SkeletonDownloadRow` and `SkeletonProfileHeader` mirror the real card spacing (video cards reuse `VideoCardSpec`). `SkeletonRevealItem` animates first-seen real items with a 180 ms fade and `scale 0.985→1`, staggered 24 ms per row (capped at 8 rows); seen keys are a process-level set cleared by `resetEntrancePlayed()` on stop.

Skeletons appear only when a list is empty, loading and has no error; refreshing or appending leaves existing content in place. First-screen skeletons are sized to fill a phone screen and overflow rather than leaving the lower half empty: `FeedSkeletonKind` first counts are 12 video, 15 image and 8 post cards, row lists render 12 playlist/account/comment rows (14 download rows, 10 history rows), and the pagination footer appends 4 video / 6 image / 2 post cards, 3 comment rows or 4 account rows. `InfiniteGrid` shows `SkeletonFeedGrid` on first load and appends `FeedSkeletonKind.footerCount` skeleton cards while paginating, and supplies the skeleton type per caller (video default, image and post overrides). The author page, favorites, downloads, following, relations, playlist list and detail, watch history and comments use the same kit for their first screen and (where paginated) footer.

`InfiniteGrid` now tracks batches with `BatchTracker` (`BatchInfo`: id, start index, append flag):
- after a first-load skeleton, the first batch uses the skeleton reveal style (`SkeletonReveal`, 180 ms, scale 0.985→1, 24 ms per row);
- every other batch uses the whole-screen sequential entrance (`FeedEntrance`): 45 ms per card in reading order, card 260 ms `alpha 0→1`, `12 dp` rise and `0.985→1`, cover 240 ms `6 dp` blur → clear and `1.03→1` through `LocalCardCoverReveal` (draw-phase progress; blur only on API 31+). The stagger is capped to one screenful (6 video / 9 image / 4 post cards) so off-screen items do not wait.
- an appended batch does not move the scroll position: new items appear below the current viewport. The earlier `animateScrollToItem(start)` auto-scroll to the new page's first item was removed because on device it pulled the feed down by itself while loading another page.

Page switching:
- `PageTransitionStyle` (in `Transitions.kt`) has `EXISTING = 0` (default), `PARALLAX = 1`, `SHARED_FADE = 2`, `SLIDE = 3`; `pageSwitchSpec(style, density)` implements the four content transitions (A/B/C mirror with direction; D is identical to `horizontalSlideSpec`).
- `IwaraRepository.pageTransitionStyle` stores the value (0..3) as a StateFlow and `VideoViewModel.pageTransitionStyleFlow` exposes it. The only UI is a temporary `SettingsChoice` row in `DeveloperContent`, visible only while 开发者模式 (`debugDetails`) is on; option D is labelled as the current slide.
- The main tab `AnimatedContent`, `LibraryScreen`'s mode switch and `IwaraExploreScreen`'s segment switch read the style. The main content top-bar `AnimatedContent` no longer slides: it cross-fades in place for 140 ms for every style, and the bottom bar and top-bar material stay fixed.

## Alternatives considered

**Keep the spinner and the old entrance.** The owner asked for placeholders in advance and for the whole visible screen to load in sequence; the old animation only made itself obvious on the last appended row.

**Show skeletons during every refresh and pagination.** That would hide fresh content behind placeholders on pull/refresh and flicker on fast cache hits; skeletons are limited to an empty list that is loading, with matching footer placeholders for pagination.

**Ship the new page transitions directly.** The owner asked for them to stay experimental for now: A/B/C live behind the developer-options toggle and D keeps the existing slide as the default and the comparison baseline. The real app still slides the top-bar content today; this change fixes it to a cross-fade in place as requested, including under D.

**One infinite transition per skeleton block.** Dozens of simultaneous animations would run per screen; one host-level transition shared as a `State` read in `drawBehind` keeps a single animation and no recomposition per frame.

**Apply the experimental page style to every `horizontalSlideSpec` call site (player details, dialogs, secondary overlays).** Out of scope for the main-tab/segment experiment; those call sites keep the existing slide, and the style can be wired there later if the experiment graduates.

## Consequences

The feed entrance is driven by item keys remembered in `seenItemKeys`; items already seen skip the entrance, and `resetEntrancePlayed()` clears both entrance and skeleton reveal keys when the app goes to the background. Pagination now scrolls to the start of the newly appended page; this is the confirmed feed behavior, but it is the most intrusive change to scrolling and should be revisited first if users dislike the snap. The developer-options row can be removed as one block once the experiment ends; the stored value then simply becomes unused and defaults to the redesigned default. First-paint skeletons use non-lazy `SkeletonFeedGrid` columns inside `InfiniteGrid` and lazy skeleton items inside `PagedGrid`/profile/overlay lists; both share the same card composables and shimmer host.
