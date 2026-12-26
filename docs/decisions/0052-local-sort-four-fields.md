# 0052 — Local library sorts by four fields with per-field direction memory

Status: accepted

## Problem

The local library had five views (全部 / 文件夹 / 作者 / 时间 / 标签) and an eight-entry sort menu made from paired modes (最新 / 最早, 名称 A→Z / Z→A, 数量 多→少 / 少→多, 下载时间 新→旧 / 旧→新). The user asked to remove the folder and date views, rename 全部 to 视频, split the remaining three views into equal thirds with the existing pill look, and replace the menu with four fields — 发布时间, 下载时间, 播放量 / 视频数, 点赞 — where the first selection of a field sorts newest / most first (descending), the checkmark slot shows an up or down arrow, and tapping the same row again flips the direction.

## Decision

`LibraryMode` is `VIDEO`, `AUTHOR`, `TAG`; the top pill row renders the local tabs through `MainTopBar.MorphPillRow` (`PillSpec` labels plus selected index): each slot's left / width / alpha comes from `slotGeom` — equal widths of `(widthPx − gapPx × (n − 1)) / n` with 8 dp gaps inside the 12 dp horizontal padding, and the unused fourth slot parked off the right edge at alpha 0. `FolderBucket`, `TimeBucket`, the folder and date views, `videoSection`'s time-bucket companion and `selectTime` are removed; the folder filter behind the player's path row stays through `selectFolder` and the active-filter chip. `SortState` holds the current `SortField` and the directions each field has been given. `choose` toggles the direction when the field is already current and otherwise switches to the field, defaulting an unrecorded field to descending (newest / most) and recording the direction. The default state is `PUBLISH_TIME` descending, matching the old 最新 default; a field whose direction was never recorded is descending. `SortField` is `PUBLISH_TIME`, `DOWNLOAD_TIME`, `COUNT`, `LIKES` (the menu order); 标题 is not a sort field. `VideoSorter` switches on field and direction: publish time keeps missing dates last in both directions, download time keeps the two-part file-mtime / addedAt comparator with unknown mtimes last, the count field sorts videos by `viewCount` (missing last) and author/tag buckets by their bucket count, and the likes field sorts videos by `likeCount` (missing last) and author/tag buckets by the sum of their videos' `likeCount` (`AuthorBucket.likes`, `TagBucket.likes`; missing likes count as zero). Author and tag buckets fall back to name ascending for publish and download time. Section markers in `videoSection` and `bucketSection` follow the field: month, day, first letter or count tier (count and likes both use the count tier). The trigger chip shows the current field's label; the count row reads 播放量 on the video tab and 视频数 on the author and tag tabs, and the fourth row reads 点赞. `AnchorMenuItem` accepts an optional selected icon and description; the sort menu passes `ArrowUpward` for ascending and `ArrowDownward` for descending. When the sort menu closes and the sort commits, `VideoViewModel.sortCommitted` emits; the tap-time commit and the sort-switch card transition are now specified in 0057 (the tap starts the transition in parallel with the menu close and the top scroll uses the same `animateScrollToTop` helper). Preview-time label echo does not scroll by itself.

## Alternatives considered

**Keep eight paired `SortMode` entries and hide the unused four.** The menu would still show direction in the label (新→旧, A→Z) and need a separate toggle control; the user asked for four rows whose direction lives in an arrow and the same-row tap.

**Keep 标题 as a sort field instead of 点赞.** The user explicitly replaced 标题 with 点赞; title ordering survives only as the alphabetical fallback and tie-break for buckets.

**Keep one shared direction for the current field.** Simpler state, but the user asked that the four fields each toggle their own state, and switching back to a field would lose its chosen direction.

**Default unselected fields to ascending.** The first version did; the user asked that the first selection of every field be its natural "newest / most" order instead (发布时间最新, 下载时间最新, 播放量最多, 点赞最多), so the unrecorded default is descending.

**Store sort state in SharedPreferences.** The old sort was session-only and the request did not ask for persistence; adding a preference would also need a migration for old values.

## Consequences

Sorting is a pure function of `SortState`, covered by `SortStateTest`, `VideoSorterTest` and `LibrarySectionTest`. The tag cloud now falls back to name ascending when 发布时间 or 下载时间 is selected; previously its fallback was count descending. Folder filtering remains reachable only from the player's path row. The local page has no time view, so date-bucket grouping code and its tests are gone. Bucket likes are computed in the same pass as bucket counts; videos without metadata likes contribute zero to their bucket's like total.
