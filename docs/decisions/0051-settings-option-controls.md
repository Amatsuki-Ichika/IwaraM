# 0051 — Settings options switch between segments and a dropdown by count

Status: accepted

## Problem

Settings cards used horizontally scrolling chip rows for every choice. Three- and four-option choices left ragged space on the right; the six resolution options and the ten super-resolution models hid choices off-screen. The user asked for up to four choices to become evenly spaced buttons and longer lists to become a dropdown.

## Decision

`SettingsChoice` is the only renderer for these settings options. `useSegmentedOptions(count)` returns true for 2–4; those choices use the full-width `PillSelector` with equal weights. Five or more use the standard `AppEntryCard` row with only the right-hand value and chevron clickable; that value/arrow area is the anchor, and it opens the shared `AnchorMenu`. Theme colour stays as six circular swatches because it is a colour preview; interface language keeps its existing three-segment control.

## Alternatives considered

**Keep horizontal chips for everything.** Preserves the old look, but long lists require horizontal scrolling and three or four options do not fill the row.

**Use M3 `SegmentedButton`.** Gives equal segments, but not the sliding primary-tint pill already used by language and browse tabs; a second segmented control would drift from that style.

**Always use a dropdown.** Compact for long lists, but a three-option theme mode would cost an extra tap and hide the choices.

**Use a full-screen sheet for long lists.** Too heavy for a resolution change; the dropdown keeps the settings page in place.

## Consequences

The four-option boundary is a product rule pinned by `SettingsOptionControlsTest`; adding a fifth option silently turns a segmented row into a dropdown. Dropdown labels are one line and ellipsize inside the 260 dp menu. Theme colour remains an exception, so the appearance page shows both selection affordances.
