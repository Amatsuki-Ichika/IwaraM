# 0070 — Release page buttons, short notes and flat README badges

Status: accepted

## Problem

The release body was the version's whole CHANGELOG section: the [Unreleased] section holds 60 entries and about 29,000 characters, so the release page was a wall of text and the APK and `.sha256` links sat far below the fold. The README badges used shields.io's default style (rounded corners with a top highlight) with a separate colour per badge instead of a flat two-tone scheme and rectangular download buttons. The in-app update dialog showed the first 400 raw characters of the release body, so a button row at the top would fill the dialog with Markdown image syntax. English documents also mixed Chinese UI labels into English prose.

## Decision

The release workflow builds a short update log in English. Its first line is two shields.io `for-the-badge` buttons, colour `4B67B4` and label colour `2B3245`: Android arm64 | Download and Checksum | .sha256, linking to the tag's APK and checksum assets. Next comes the release's short Added / Fixed / Changed list from `RELEASE_NOTES.md` (its versioned section when present, its `[Unreleased]` section for an RC without one, and the CHANGELOG section when `RELEASE_NOTES.md` has no entry). Last come the full-changelog link, the compare link to the previous stable tag and the one-line pre-release note. `RELEASE_NOTES.md` is a separate reference file because the detailed CHANGELOG entries stay the exhaustive record.

English documents and release notes use the English UI labels (Videos, Authors, Tags) and no Chinese unless the exact string is the subject (`docs/AGENTS.md`). Both READMEs use `flat-square` badges in the same two colours and add `for-the-badge` Android arm64 | Download and Checksum | .sha256 buttons linking to the latest release.

The in-app update dialog runs the release body through `formatReleaseNotes`: whole lines made only of image or link tokens (the button row) are dropped, heading marks, link syntax, blockquote marks, bold markers and backticks are removed, blank lines are collapsed and the text is truncated to 400 characters.

## Alternatives considered

**Keep the whole CHANGELOG section in the release body.** That was the previous behavior; the download links and assets sat below 60 long entries.

**Use a 3–6 line Highlights block instead of grouped Added / Fixed / Changed.** Shorter to write, but the chosen update-log layout keeps the familiar changelog grouping; `RELEASE_NOTES.md` carries it without condensing or dropping detailed CHANGELOG entries.

**Condense the CHANGELOG entries themselves.** The CHANGELOG is the exhaustive reference; rewriting 60 detailed entries would lose the limits, defaults and settings paths that record is meant to keep.

**Keep the default shields.io style or choose a colour per badge.** The default style is the older rounded, highlight-gradient look; `flat-square` info badges plus `for-the-badge` action buttons give one flat two-tone language while keeping colours customisable through `color` and `labelColor`.

**Put the buttons after the notes.** Visitors open the release page to download; the buttons belong first, and the dialog strips them instead.

**Leave the in-app dialog showing raw Markdown.** With the button link first, the dialog would spend most of its 400 characters on Markdown image syntax instead of the notes.

## Consequences

Every stable release and every RC now needs a `RELEASE_NOTES.md` entry to stay short; when it is missing the workflow falls back to the CHANGELOG section instead of failing. The CHANGELOG stays the detailed record and `RELEASE_NOTES.md` the short release text. `formatReleaseNotes` is pure logic covered by `ReleaseNotesTextTest`. The READMEs and release body depend on shields.io images; an outage shows alt text instead of badges. Older CHANGELOG entries and decision records still contain Chinese UI labels from before the English-stays-English rule and were not rewritten here.
