# 0045 — The author page lists online videos by default

Status: accepted

## Problem

The author page's video filter offered "All", "Online" and "Local". "All" merged downloaded local records into the online backbone: a matched online card was replaced by its local version, and unmatched local videos were inserted by date. The result was a third list whose card identity and order changed as online pages arrived, while "Online" already showed the author's complete catalogue. Users had to choose between two views that differed only in how downloaded videos were presented.

## Decision

The filter has two options: "All" (the online list, default) and "Local". "All" renders the online catalogue; a downloaded copy is still played from disk because the play path resolves a local file by iwara ID first, but the card remains the online entry. A local-only author — one with no online identity, so no online request is made — sees its local videos under "All" instead of an empty page. The merged ordering is removed.

## Alternatives considered

**Keep the merged "All" view.** Rejected: it duplicates the online catalogue with different card identities and row order, which is why the filter needed three options.

**Keep "Online" as the default label.** Rejected: after removing the merged view, the default is the author's complete list, and "Online" reads like a secondary filter next to "Local".

**Select "Local" automatically for local-only authors.** Rejected: the chip would then disagree with the page default, and the choice would change once the online state resolves.

## Consequences

Unmatched local videos are reachable only through "Local". The merged row ordering and its tests are gone; `AuthorRowSelectionTest` covers both filters and the local-only fallback. A future feature that needs to interleave local and online rows again must reintroduce it deliberately rather than as a filter side effect.
