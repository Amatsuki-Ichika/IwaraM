# 0047 — Opening a video over an author page stacks a new player page

Status: accepted

## Problem

The player has one instance. When an author page opened from the player covers it and the user taps a video there, the same instance was re-sequenced above the author page. The page was still shifted left by the covered-page offset, so it slid back from the left instead of entering like a page; and because the instance now played the new video, closing the player and then the author page lost the video that had been underneath.

## Decision

Before a new video replaces the player's context, the host checks whether the player sits below a page in the overlay stack (`playerHiddenBehindOverlay`). If it does, the host snapshots the video, online extras, related list and last sampled position into `SavedPlayback`, then opens the new video as a fresh page above the overlay: the slide starts from off-screen right, and the player page snaps its covered offset on entry instead of animating it. When the second player closes, its exit finishes first; the host then re-applies the snapshot to the single player and keeps the page mounted off-screen under the author page, so the player composes and prepares while hidden. When no page above the snapshot's sequence remains (`savedPlayerUncovered`), the page is placed in its original layer without a remount, so it is revealed already prepared when the covering page's exit finishes. Online sources are re-resolved when the snapshot is re-applied because a signed URL may have expired; local sources resume directly at the saved position.

## Alternatives considered

**Keep one instance and re-sequence it.** Rejected: it produces the left-side entry and destroys the underlying video.

**Render two live player instances.** Rejected: two decoders stay resident, and the single-instance player is woven through back handling, layer sequencing and the entry animation; the snapshot keeps one live instance per visible page.

**Restore only when the covering page pops.** Rejected: the first player would compose and prepare exactly as the author page leaves, so the reveal could show its loading state; pre-mounting off-screen as soon as the second player's exit finishes moves that work behind the author page.

## Consequences

The overlay stack is still the navigation authority; `SavedPlayback` is host state, not a second navigation stack, and at most one snapshot exists. Every video entry point that can run above the player must call `onBeforeNewPlayback` before overwriting the player context. The restored page resumes at the sampled position; a video switched many times while covered always restores the last snapshot before the new page was opened. The pre-mounted page is placed at rest in the same frame as the pop (a draw-shift override keeps it from appearing off-screen for a frame), and the page's own covered offset is rebuilt for every entry, so a new page starts with no covered shift instead of animating the previous entry's offset out on its first frame. Navigating away from the stack (a tag tap that returns to the feed) drops the snapshot and the pre-mounted page instead of revealing them.
