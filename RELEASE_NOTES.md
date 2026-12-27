# Release notes

Short, user-facing update notes for the GitHub Releases page, grouped as Added / Fixed / Changed in the style of the CHANGELOG. The release workflow uses the matching version section here (the `[Unreleased]` section for a release candidate without a versioned section) and falls back to the CHANGELOG section when this file has no entry. Keep the full per-change record in [CHANGELOG.md](CHANGELOG.md); write this file in English with the English UI labels (Videos, Authors, Tags).

## [Unreleased]

## [0.3.1]

### Fixed

- English labels no longer clip or wrap awkwardly: top-bar tabs, segmented settings such as Landscape, super-resolution menus with long model names, playback setting values and the author page counts now fit their text.

## [0.3.0]

### Added

- A redesigned four-step first-run guide — Welcome, video folder (optional), Iwara sign-in (optional) and Confirm — with push-and-flow page transitions, a shared sign-in card and a finish that enlarges the top icon to the centre and opens into the app through the play triangle.
- Local library: Videos / Authors / Tags tabs and a four-field sort (Published, Downloaded, Views / Video count, Likes) that remembers each field's direction.
- Skeleton placeholders across every Iwara section, author page, favorites and list screen, replaced in place as data arrives.
- Friend button on author pages, private and embedded video badges, a landscape control-margin slider, and a cold-start mark that matches the system splash icon.

### Fixed

- Sort choices take effect on the tap; feed paging appends in place without pulling the list down or flickering cards.
- Predictive back, sort label, account-switch and player bugs fixed.

### Changed

- Pop-up menus, search bars, pill indicators, dialogs and bottom drawers share one motion language with velocity-driven blur.
- Press feedback on buttons, pill selectors, cards and rows is a slight press tilt instead of a Material ripple.
- Settings choices of up to four options use equal segments; longer lists open from a dropdown row.
