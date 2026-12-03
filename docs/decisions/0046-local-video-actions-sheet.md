# 0046 — Local video actions are one four-action sheet

Status: accepted

## Problem

A local video could be managed from two places that behaved differently. Long-pressing a library card opened a sheet with manual ID matching, an integrity check, remove and permanent delete. The player's "More" button opened the online action sheet (favorite, playlist, download, comments, author) or was hidden entirely when the local video had no iwara ID, so the same file could not be matched, checked, removed or deleted while playing. The local sheet also carried a subtitle under every row, repeating what the title or the following confirmation already said.

## Decision

`IwaraOverlay.LocalVideoActions` is the single action sheet for a local file. It has four single-line actions — match or change the iwara ID, check file integrity, remove from the library, and delete permanently — plus a cancel row. Subtitles are not used; the action name is the complete label, and the consequences of remove versus permanent delete are stated in the confirmation dialog. Both the library card long-press and the player's "More" button push this overlay; the sheet and its confirmations are hosted by `IwaraOverlayHost`. The integrity row stays visible but disabled until an iwara ID is linked. A pure online video has no local file, so it does not show the "More" button; its existing favorite, download, comment and author controls remain where they are. Long-pressing an online card continues to open the online action sheet.

## Alternatives considered

**Keep the online action sheet on the player's More button.** Rejected: every action in it already exists elsewhere on the player screen, and it left local-file management unreachable while playing.

**Keep two hosts for the same sheet.** Rejected: the link, remove and delete confirmations would be duplicated, and the two copies would drift.

**Keep a subtitle on each row.** Rejected: the titles are unambiguous, and the only distinction that needs explaining — remove versus permanent delete — belongs in the confirmation, not in a permanent second line.

**Hide the integrity row until an iwara ID exists.** Rejected: the menu would change height and lose one of its four actions; a disabled row communicates the prerequisite without moving the others.

## Consequences

The player's "More" button no longer offers favorite, playlist, download, comment or author shortcuts; those stay on the player screen. The action state (link target, pending remove, pending delete) lives in the overlay host because the sheet itself leaves the stack when an action is chosen. A future fifth local action must be added to the shared sheet rather than to one entry point.
