# 0055 — Player entry loads immediately and transitions freeze the backdrop

Status: accepted

## Problem

Entering the player slid the page in over 320 ms while the video surface was created only after the slide settled (0022), so playback and the first frame waited for the animation to finish — a feature cost the user rejected: video loading on player entry must not be delayed. Basic operations still stuttered: the main glass backdrop re-recorded the full screen every frame during page transitions and tab switches, the library ViewModel processed every Room emission and started a parallel recompute per change, and the first player open inflated a fresh `PlayerView` on the entry frame.

## Decision

The player mounts `PlayerView` and prepares the media as soon as the page is composed, during the slide; the cover stays over the video area only until the first rendered frame and then fades. `entrySettled` and `videoSurfaceEnabled` are removed, superseding 0022's deferred surface. `PlayerScreen`'s `pageExposed` flag (which enables the transform / clip layer) also includes a non-zero outer `slideFraction`. When a new player is stacked above an author page that covers an existing player, `MainActivity.openPlayer` sets the one-frame `playerDrawShift` override to 1 synchronously before the layer token changes; without reading the slide fraction the first composition would draw the new page at its resting position full-screen (because `pageAnimating` is only set by the entry effect) before it jumps off-screen to slide in. The main-content backdrop recording gate also stops while `cover` is moving between 0 and 1 (page cover transitions) and for a 340 ms window after the main tab changes (the slide transition); the bars keep sampling the last recorded frame, the same freeze used while scrolling in 0019. `VideoViewModel` conflates `observeVideos()` and `observeTags()`, computes the source grouping and iwara-id set on `Dispatchers.Default`, and serializes every list recompute through one background worker fed by a `StateFlow` generation signal so rapid emissions collapse to the latest generation instead of running in parallel. `PlayerViewPool` prewarms one idle `PlayerView` once after startup, hidden behind the cold-start splash, so the first player open reuses an already inflated view.

## Alternatives considered

**Keep deferring the video surface until the slide settles (0022).** Removes surface attach from the animation frame but delays playback by the slide duration, which the user rejected.

**Create ExoPlayer only after the first frame.** Delays loading for a frame and still leaves the main cost; rejected for the same reason.

**Throttle or remove the glass backdrop during transitions instead of freezing it.** Removing drops the glass effect visibly; throttling still records some frames. Freezing keeps the last frame, the pattern already used for scrolling.

**Move list recomputation to Room queries.** The filters also depend on in-memory state (global filter, hidden unmatched, rating), so the existing background recompute stays; serializing and conflating it removes the waste without changing results.

## Consequences

Playback starts earlier and the cover fades on the first frame, at the cost of mounting the surface during the slide; the slide is a pure translation, so the frame budget is protected by the frozen backdrop rather than by deferring content. The main backdrop stays frozen for the 340 ms tab window and while pages cover or uncover; if a device is slow enough that recording cannot restart in time after a transition, the first live frame appears one frame later. Recompute results can lag the latest emission by one worker pass; the generation check still discards stale results, and the existing selection echo tests keep the immediate chip feedback.
