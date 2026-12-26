# 0048 — Private video access is decided from the iwara friend list at list load

Status: accepted

## Problem

Private videos appear in every online list, but the list item only carries the `private` flag. The app could not tell whether the signed-in user may watch one: marking none of them let the user open the player and wait for a denial, while marking all of them labelled friends' videos as blocked even though friendship grants access. Mutual follows look like a usable approximation but are a different relationship on iwara, so treating them as friendship produced both false locks and false exemptions. The user asked for a marker that is correct at load time and does not appear on videos they can play.

## Decision

A video with `private = true` is classified when the list renders. The author is unmarked when it is the current user or when the id appears in the account's friend set. Any other author is marked blocked only when the friend list is complete, or when a play attempt has already been denied with 401/403, or when the list item has no cover, no `fileUrl` and no `embedUrl`. The third signal is a heuristic for items the API already returned without any playable source; it never overrides the owner or friend exemption.

`GET /user/{me}/friends` is the only oracle for friendship. Mutual follows are deliberately not used, at any level. The endpoint is paged until the server's `count` is reached, capped at 20 pages; if the cap is reached first, the list is marked incomplete and unknown authors are not treated as non-friends. A successful response whose `results` is null is a failed seed, not an empty friend list. The seed is best-effort: a failure leaves the friend state unset and retries after a cooldown, and no page waits for it.

Friend state and confirmed denials are account-scoped. Logout, account switch and session expiry clear them, and every write from a network callback is guarded by the session epoch so a late result from the previous account cannot repopulate them. Only accepted friends enter the friend set used for private-video access: outgoing friend requests waiting for acceptance live in a separate pending set (`pendingFriendStates`, persisted per account) and are never treated as friendship, so a pending request neither exempts the author's private videos nor marks the author as a friend. The seed merges the fetched friend ids into the account's friend map without clearing it: friends can only be added inside the app, so a friend added while the seed request was in flight must survive the late seed response (clearing would flip the author back to 添加好友 and re-lock their private videos for the session); a `/friends` edge explicitly marked pending is classified as pending rather than accepted.

## Alternatives considered

**Mutual follows as an approximation.** Rejected: on iwara a mutual follow and a friendship are separate relations. It would mark some playable private videos and unmark some blocked ones, which is worse than not classifying.

**Classify only after a 403.** This was the previous behavior: the user had to open the player to learn that a video is inaccessible. It also cannot decide the marker while the list is on screen, which is the requirement.

**Treat a missing or empty friend response as "no friends".** Rejected: one DTO or endpoint regression would lock every private video in every list, and the failure would look like a permission change rather than a bug.

**Fetch every friend page without a cap.** Rejected: accounts with large friend lists would pay an unbounded number of requests once per session. The cap keeps the cost predictable; the incomplete-list rule keeps the cap from producing false locks.

## Consequences

The cover marker is advisory. Playback remains authoritative: a denied attempt records the video in `blockedPrivateVideoIds` for the rest of the session, and a successful resolve removes it. A stale friend set can mislabel a video until the next seed or the next attempt, but it never prevents playback.

On accounts where the endpoint is unavailable, load-time classification stays conservative: only items with no playable source and already-denied videos are marked. Friends beyond the page cap are treated as unknown rather than blocked, so the marker can be missing but is not wrong.

The friend seed runs once per session and is not on any page's critical path; a slow or failed seed delays only the marker. The friend list is display data only; the player never preflights against it.
