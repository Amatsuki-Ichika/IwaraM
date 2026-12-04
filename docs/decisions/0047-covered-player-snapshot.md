# 0047 — Opening a video over an author page stacks a new player page

Status: accepted

## Problem

The player has one instance. When an author page opened from the player covers it and the user taps a video there, the same instance was re-sequenced above the author page. The page was still shifted left by the covered-page offset, so it slid back from the left instead of entering like a page; and because the instance now played the new video, closing the player and then the author page lost the video that had been underneath.

## Decision

Before a new video replaces the player's context, the host checks whether the player sits below a page in the overlay stack (`playerHiddenBehindOverlay`). If it does, the host snapshots the video, online extras, related list and last sampled position into `SavedPlayback`, then opens the new video as a fresh page above the overlay: the slide starts from off-screen right, and the player page snaps its covered offset on entry instead of animating it. When no page above the snapshot's sequence remains (`savedPlayerUncovered`), the snapshot is restored with its original sequence, so it is drawn under the page that is leaving and is revealed when that page's exit finishes. Online sources are re-resolved on restore because a signed URL may have expired; local sources resume directly at the saved position.

## Alternatives considered

**Keep one instance and re-sequence it.** Rejected: it produces the left-side entry and destroys the underlying video.

**Render two live player instances.** Rejected: two decoders stay resident, and the single-instance player is woven through back handling, layer sequencing and the entry animation; the snapshot keeps one live instance per visible page.

**Restore on player close instead of on pop.** Rejected: the player must stay on top while it slides out to reveal the author page, so the restore belongs to the moment its covering page leaves, not to the close.

## Consequences

The overlay stack is still the navigation authority; `SavedPlayback` is host state, not a second navigation stack, and at most one snapshot exists. Every video entry point that can run above the player must call `onBeforeNewPlayback` before overwriting the player context. The restored page resumes at the sampled position; a video switched many times while covered always restores the last snapshot before the new page was opened. Restoring is synchronous with the pop and mounts the page at rest in that same frame, because a delayed mount would be revealed by the leaving page as a flash of the page underneath. Navigating away from the stack (a tag tap that returns to the feed) drops the snapshot instead of restoring it. The page underneath a player keeps its position: the player does not trigger the covered-page shift or dim, because that motion under a sliding full-screen page reads as a flicker.
