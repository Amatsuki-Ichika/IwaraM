# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Changed

- The README now opens with a promotional banner built from real screenshots of the app — the Local library, the video player and the sort menu, in English and Simplified Chinese — replacing the outdated device screenshots.

- Documentation no longer describes the interface as Material 3: the README feature list, contributor conventions, licence notice and README banner feature copy now name the actual themes and bilingual UI instead.

## [0.3.1] - 2026-12-27

This release fixes English-language label clipping and wrapping across the top bar, playback settings, pop-up menus and the author header.

### Fixed

- English layouts no longer clip or crush labels: the top-bar pill labels shrink slightly to fit their slot and stay clear of the pill edges, segmented settings shrink labels such as Landscape instead of showing an ellipsis, the playback settings keep the landscape margin hint as a subtitle and give the super-resolution model value more room, pop-up menus widen for long option names such as Anime4K Restore S + Upscale S (clamped to the screen width), and the author header keeps the Profile button on the name row so the Following / Followers / Videos counts no longer wrap one character per line.

## [0.3.0] - 2026-12-26

This release is a motion and polish pass: a redesigned four-step first-run guide with a shared sign-in card, one unified motion language for menus, pills, text, pages and dialogs, skeleton loading and the reworked local library, plus a broad sweep of player, paging and overlay fixes.

### Added

- The first-run guide is now four steps — Welcome to IwaraM (interface language), Choose your local folder, Sign in to Iwara and Confirm and start — and the download folder, Default R18 and Show tags on cards pages are removed (those settings keep their defaults and stay in Settings). The video folder and sign-in steps are optional: the primary button reads Skip until a folder is chosen or sign-in succeeds and becomes Next through the Flow label transition, while the top-right Skip that skips the whole guide still opens the 18+ dialog and now appears only on Welcome. Pages push and flow: the incoming page slides in from 34 dp along the travel direction over 470 ms with a 7 dp blur clearing, the outgoing page leaves over 260 ms, and hero, heading and controls enter on a 42 ms stagger; the stepper fills the current segment over 460 ms, the flat folder fan pops four solid-tonal cards out on a 55 ms stagger, icons and the check badge pop in once, and the guide carries no halo circles, tagline or hint copy. The guide's icons are the packaged launcher icon (whose mark is centred by visual weight rather than its bounding box). Get started (or confirming Skip) first enlarges the page's top icon into the centre of the screen while the backdrop fades to black, then plays the same sequence as the cold-start splash — the white mark merges into the play triangle with motion-blur trails, holds for a beat and then the play-triangle hole opens into the main screen.

- Signing in to Iwara is redesigned as one shared component used by the guide's Sign in to Iwara step and the Me tab: a person icon that becomes the account avatar (the bundled default avatar when none is set) with a check badge, a filled card with two filled fields (focus border and tint, password visibility toggle, IME Next / Done), an error chip using the friendly error text, a filled button with a spinner and a Flow label, and a signed-in card with the avatar, username and Sign out. The Me tab shows the same form above its Settings entry.

- Bottom drawers enter with one fixed standard motion (emphasised curve 0.2, 0, 0, 1 over 420 ms; exit 190 ms): the panel fades in at a slight 20° backward tilt (top edge leaning into the screen) under a far perspective distance so the rotation is barely perceptible and never reads as a flat panel flipping up, then gently rotates upright into place while shadow deepens; entrance, exit, scrim and page-recede progress share the same curve. Its blur is velocity-driven: the panel is sharp at rest and only blurs while moving fast, clearing as it slows. The temporary 抽屉动效 style picker and the 抽屉曲线 (Sheet curve) / 抽屉时长 (Sheet duration) settings and their stored preferences are removed; Settings › Developer keeps only 开发者模式 and 运行状态 / 日志.

- The author page friend button now has three states with the same colour pair as Follow: 添加好友 (person-plus icon, filled primary) sends a friend request; while the other user has not accepted yet it shows 待办 (two-people icon with a small clock badge at the lower-right, surface-toned disabled), and once accepted it shows 好友 (plain two-people icon, surface-toned disabled, no check badge; friends cannot be removed from the app). Follow shows a plus icon and switches to a check when followed. Sending a request writes only the pending state (kept per account across restarts) and no longer marks the author as a friend or unlocks their private videos; the friend-list seed parses the raw `/friends` JSON for pending flags, status strings, null acceptance timestamps and extra request arrays, probes candidate pending-request endpoints only while developer mode is on, and opening a pending author's page refreshes the friend list so acceptance updates the button to 好友.

- Predictive back is fixed to 分移 Split with the 标准 Standard curve and 320 ms standard duration: the page slides out at full width with a 20 dp lifted corner while the underlying page shifts 18% of the screen width and dims to 22%. The temporary 预测返回 / 返回曲线 / 返回时长 rows in Settings › Developer and their stored preferences are removed.

- Pill indicator motion is now the single 浮掠 Glide animation, still 260 ms: the indicator never fades out or shrinks mid-flight and lands fully opaque; it travels fast-out and uses directional velocity-driven motion blur — sharp when stationary or moving slowly, blurred horizontally only during the fast part of a horizontal move (vertically for vertical travel), and sharp again as it slows into place. The four selectable styles, the 药丸切换 (Pill switch) setting and their stored preferences are removed. Pill segment taps no longer apply the per-segment press deformation, so the selection reads as the indicator motion alone. Fixed pill selectors, the top pill row and the home glass bottom bar share one drag-select indicator module: pressing and dragging horizontally moves the highlight under the finger across segments with a 4 dp dead zone and a light haptic, committing the hovered segment on release; the detector runs before child click handling so drags are not swallowed by segment taps, while vertical gestures are left to list scrolling. The 底栏形变 (Bar morph) option and its four styles are removed; the bottom bar's drag stretch is restored to the longstanding glass-bar behaviour (spring-followed horizontal/vertical shift, bottom-anchored horizontal stretch with vertical squash, and content lag) while keeping the new press deformation: pressing or holding the bar shrinks it around the centre and tilts the touched side into the screen.

- Every animated motion blur now follows velocity instead of a fixed time or progress curve, through one shared conversion: blur is zero at rest and at slow speeds, grows with the current instantaneous speed and caps at a maximum. Besides the pill indicator and drawer, this covers the unified text Flow transition, the anchor menu expansion/collapse and the compact search slot, so none of them stay blurred while nearly stationary (the resting collapsed search slot is sharp as well).

- Press feedback on buttons, icon buttons, text/outlined buttons, switches, checkboxes, chips, clickable surfaces/cards and custom clickable rows, cards, glass buttons and swatches is now a spatial deformation instead of a Material ripple: on press the surface shrinks slightly and tilts a few degrees so the touched side presses into the screen (not a downward squash or sink), with a slightly deeper tilt for presses nearer an edge or corner, and returns smoothly on release without wobbling. Material ripple indication is disabled theme-wide; fixed pill-selector and top-pill-row segments are the exception and keep only their indicator motion.

- Opening a drawer always shrinks the page behind it to 0.94 with 22 dp corners while the surrounding area is filled with the app background colour instead of black; the temporary 抽屉时缩小底页（背景填充） switch is removed. The top-bar colour band also spans the full screen width behind the receding page and reaches down through the whole measured top-bar content — the app bar row, pill row, search / sort row and any extra chip rows — so its exposed side margins beside the search bar match the top bar instead of showing the background.

- The local library now has three equal-width tabs — Videos, Authors and Tags — keeping the existing sliding pill look; the Folders and Time tabs are removed and All is renamed Videos. The sort menu is now Published, Downloaded, Views (shown as Video count on the Authors and Tags tabs) and Likes: choosing a field sorts newest / most first the first time (Published newest, Downloaded newest, Views most, Likes most), the selected row shows an up or down arrow where the checkmark used to be, tapping the same row again flips the direction, and each of the four fields remembers its own direction. The default stays Published newest-first. Title is no longer a sort field.

- Paging to the next page appends the new items below the current position without moving the scroll position: footer skeletons turn into real cards in place, so the feed keeps the user's reading position instead of pulling the list down to the new page's first item.

- Iwara sections now show isomorphic skeleton placeholders while the first page loads — video, image and post feeds, search results, the author profile, favorites, downloads, following and follower lists, playlists and playlist detail, watch history and comments — with a theme-aware base and diagonal shimmer (dark keeps the deep base with a 10% white sweep; light uses a soft grey derived from the card with a 55% white sweep). Every skeleton matches its real card or row slot-for-slot in height and spacing (video, image and post cards; account, playlist, history, download and comment rows; the two-button author header). First-screen skeletons fill a screen and overflow (12 video, 15 image and 8 post cards; 10–14 rows in the row lists), and pagination appends matching skeleton cards instead of a spinner. Loading is progressive and seamless: when a page arrives its skeleton slots turn into real content in place with no whole-card fade, scale or rise — text appears immediately in the same slots, and each cover, thumbnail or avatar keeps a same-sized skeleton block until its image finishes loading, then crossfades in, so nothing jumps or flashes blank.

- Page switching is fixed to 轻移 · 标准 · 标准: the outgoing page shifts 14 dp in the opposite direction, scales to 0.992 and fades out in 110 ms, then the incoming page slides back from 14 dp and fades in over 250 ms after an 80 ms delay, and every page paints an opaque background so the outgoing and incoming pages can no longer show through each other. The temporary page-switch style / speed / curve rows in Settings › Developer and their stored preferences are removed.

- Top-bar text changes now share one unified 流焦 Flow transition: the title (Local / Iwara / Me), the pill labels and the sort-chip label sweep the old text out along the switch direction with horizontal motion blur while the new text focuses in from the other side; width follows the new text, and the sort-chip label is clipped to a capsule of full chip height so the old text disappears at the left of the caret without a rectangular blur box.

- The top pill row now morphs between the three local tabs (Videos / Authors / Tags) and the four Iwara segments (Subscribed / Videos / Images / Posts): the first three slots compress and shift left, the fourth slides in from the right, the selected-pill highlight glides between the two selections, and each label changes through the unified Flow transition; Me hides the row. The morph uses a fixed 360 ms and its own curve.

- Cold start now plays a short brand animation: the white |M▶ mark slides into its hollow play triangle while the triangle centers, the M dissolves through sampled motion blur, and the home fades in through the triangle before the zoom finishes. The launcher icon is now a vector drawable with the same square black-and-white design, replacing the 1050×1034 PNG; its rounded corners are true Bézier fillets, so the mark stays smooth at every size. On Android 12+ the system launch window shows the same white mark on black, so a cold start begins with the mark instead of a black pause, and the handover no longer dims it: the launch icon is held through the start of the app-window fade, then the merge begins right at the handover so the system transition's last-frame jump falls inside the motion, instead of the visible fade between the system icon and the app window seen on device.

- Settings › Playback has a "Landscape control margins" slider that moves the fullscreen player's controls away from (or closer to) the left and right screen edges, for phones with curved corners or wide cutouts.

- Private and embedded videos are marked on their covers in every online list with larger, icon-bearing badges; a locally downloaded copy shows no such mark because it plays from disk. The private lock is decided when the list loads: the app seeds your iwara friends once per session and leaves your own and friends' private videos unmarked, while private videos from non-friends and play attempts actually denied with 401/403 show the lock; mutual follows are deliberately not treated as friendship. Embedded videos show their platform icon and name, YouTube covers are fetched from the video id, and other platforms get a platform-tinted placeholder instead of an empty grey cover; tapping one opens it in the external app.

### Fixed

- Switching the local library's sort no longer flashes the grid blank at the moment the sort option is tapped: a card's flip-out animatable from the previous switch (still at its faded-out value) was read again on the tap frame before the effect reset it, so returning visible cards drew transparent for one frame; each card now ignores its animation progress until the current round has started.

- Closing any centre dialog now plays its exit transition instead of snapping in one frame: the card fades and drops back while the 50% background dim fades out together over 190 ms. The shared dialog window now runs the exit from inside its own composition when the caller's state clears and removes it, so every dialog gets the same exit; dialogs that replace each other (confirm → progress → result) keep the background dim steady across the overlap.

- All scrollbars are rebuilt on the real scroll pixels of the laid-out cells (local library, online feeds, author page, comments, playlists, Me, relation and history lists): the continuous thumb uses the actual content padding, row/item spacing, header height and cell rows, so it starts at 0 and reaches exactly 1 at the bottom, its length is viewport ÷ content height (no longer jumping by a whole item as list rows enter or leave), and tapping or dragging the track lands on the cell and in-cell offset under the finger instead of an estimated position. The author page's scrollbar layout wrapper now reports the sidebar's measured width, so it stays on the right edge in all three segments instead of drawing at the left edge.

- Choosing a longer sort label in the top bar (2 characters → 4, such as 点赞 → 发布时间) no longer clips the new text inside the old pill width and then snaps wider when the menu closes: the closing anchor menu now follows the trigger control's live measured rect each frame and keeps its trigger copy composed while the menu is open so the Flow width transition runs in sync with the real chip from the same frame.

- Loading the next page while scrolling an online feed no longer pulls the list down by itself: the automatic scroll to the new page's first item after a pagination append is removed, so new items and replaced footer skeletons appear in place below the viewport and the reading position stays put.

- Loading more pages on the Iwara feeds no longer makes the visible video cards flicker: the skeleton shimmer host now keeps one stable composition around the grid whether shimmer is on or off, so starting or finishing a load no longer tears down and rebuilds the lazy grid and its cards (which reset each cover's loaded state and replayed the skeleton-to-cover fade).

- Opening another video from an author page that covers an existing player no longer flashes the new player at its resting position for a frame before sliding in: the page's transform layer now also turns on when the outer entry / exit slide fraction is non-zero (including the one-frame draw-shift override used while the new player is still hidden behind the author page).

- Tapping the title or blank area of a bottom drawer's header no longer closes the drawer through to the backdrop (including while the drawer is entering or being dragged), input dialogs (match iwara ID, create playlist) now move above the soft keyboard instead of being covered by it, and deleting sources from the player's sources drawer plays the drawer exit animation first.

- The top bar's sort and rating chips no longer disappear and become untappable in the collapsed resting state on narrow rows or large font scales: only the search pill's expand / collapse slide fades them out temporarily.

- An open anchor menu's rows are no longer blocked by an invisible copy of the trigger control near the card centre: the trigger copy stays composed for the label-width transition only while it is visible and otherwise sits behind the menu panel.

- Centre dialogs now respect their 310 dp maximum width on wide screens instead of stretching across the screen.

- The author page's video grid now shows the skeleton cards while its first page of videos loads even for UUID-backed authors (previously only during profile lookup, then a spinner), and its new-row `animateItem` animation is attached to the lazy item root again; the online feed's skeleton section no longer treats clearing the global filter as a pagination append and scrolling away from the top.

- A failed library recompute after a sort change now still advances the recompute counter, so the list can no longer stay frozen in its flip-out state; the search placeholder no longer gets alpha and blur applied twice during expand / collapse; and a friend added while the startup friend seed was still in flight is no longer cleared by the late seed response.

- The back-to-top button and sort-change scroll no longer show wrong motion: the manual 24-item pre-jump and fixed 520 ms ease-out-quart driver are removed in favour of the list's own `animateScrollToItem(0)`, which decelerates smoothly from any depth and rests on item 0 below the content padding.

- Predictive back now keeps a consistent release feel and resting position: the player's exit slide continues from the frozen gesture progress to the end instead of adding the slide fraction directly (which reached off-screen early and then paused), a finger held still before release no longer flings with stale velocity, cancelled gestures on overlay pages, the player, settings and category pages settle back over the chosen duration instead of snapping, reopening settings or a category mid-exit starts from zero, and the player video renders through a TextureView so scale, rounded corners and curtain clipping during predictive back no longer let the video bleed outside the transforming page.

- Centre dialogs now dim the status-bar area together with the rest of the screen: the 50% scrim is drawn on the Activity's edge-to-edge root layer (mirrored from the dialog progress) instead of inside the dialog window, so the notification-bar background is darkened too. The dialog entrance is the original 上浮 Rise motion (28 dp lift, 0.98→1 scale, fade in, 260 ms); pressing system back on the sign-out confirmation no longer crashes (the dialog's back callback property no longer collides with `ComponentDialog.onBackPressed()`, which had recursed into the dispatcher).

- The author page scrollbar's top edge now aligns with the top edge of the video card area and follows it as it moves: the track starts at the sticky pill / sort bar's bottom edge, moves up together with the bar while the bar is still scrolling, and stays under the bar once it locks at the top, so it is neither cut in the middle by the sticky bar nor offset up into the author info.

- Image cards no longer let the age label wrap into a vertical stack of characters: the age now sits at the bottom-left of the cover using the same date label component and styling as video cards, and the compact stats row shows only likes and comments.

- Blurred elements no longer get cut into a rectangular box: the search capsule's expand / collapse motion blur now uses a stadium-shaped blur edge treatment, the search field's content blur is unbounded, and the top-bar pill labels and sort-chip label use unbounded blur so their halo is shaped by the pill / capsule or stopped at the caret boundary instead of the text's tight rectangular layer; the sort-chip label's clip box keeps the full 32 dp capsule height so blur is not sliced flat at the top and bottom.

- Skeleton placeholders now follow the light theme instead of drawing the dark-mode blocks: the light palette derives its base from the card colour toward the on-surface colour (a soft grey slightly darker than the card) with a 55% white shimmer, while dark mode keeps the original deep base and 10% white shimmer.

- Switching between the local and Iwara top bars no longer flashes the search button and sort chip: the search / sort / rating row is now one persistent composition instead of a whole-bar cross-fade, the sort label cross-fades in place while its chip width eases to the new label, and the rating chip stays put. The sort chip's label is clipped to the left of its caret, so when the label gets shorter the extra text fades out before the arrow instead of overlapping it.

- Switching the local library's sort no longer flashes a blank list and lands scrolled down after the cards flip out: the new order is computed while the visible cards flip out, the list stays frozen until the swap frame, and the swap requests item 0 with LazyGrid's stale first-key anchor cleared, so the new top row stays at the top.

- The cold-start handover now matches the system splash icon on every screen shape: on Android 12+ the app measures the white mark the system actually draws in the splash icon view (not the larger icon view container, which made the animation mark about 1.4× too big on Android 16) and draws the first Compose frame and animation at that size and position, with the platform's 108 dp adaptive-icon layer model as fallback; the fixed screen-width fraction is only used without a system icon.

- Choosing a different sort or rating option now updates the chip label immediately instead of waiting for the background list recompute, so the closing menu lands on the new pill width and the trigger copy can no longer wrap a longer label (such as 名称 A→Z) onto multiple lines inside the old capsule; trigger labels are kept single-line.

- The rating filter's list re-filter now lands after the closing menu animation instead of during it: the chip label still updates on the tap, while the heavy list state write no longer stalls the main thread mid-close, so every close plays for the same length regardless of the chosen option.

- The landscape control-margin slider no longer moves the portrait fullscreen controls: portrait keeps the larger of the 16 dp base and any side cutout, and only landscape reads the setting.

- The player's top-bar round buttons paint their background from the first frame and reuse the last captured video frame when the controls reappear, instead of showing icon-only buttons for a moment.

- In English, a denied private video now shows the "become friends with the author" explanation instead of the generic playback-URL error.

- A video that has a local copy plays that file even when the API also marks it as embedded, matching the "Local" badge on its card; before, the tap opened the browser instead.

- Private-video marks stay correct for accounts with long friend lists: the app pages until the server's total, and a list that is incomplete, unavailable or unreadable leaves unknown authors unmarked instead of treating them as non-friends.

- Switching accounts no longer carries over the previous account's friend list or confirmed private-video denials.

- The in-app update dialog now strips Markdown headings, links, bold markers and whole download-button image lines from the release body before showing its first 400 characters, instead of exposing raw Markdown.

### Changed

- All centre dialogs and bottom drawers now share one design. Centre dialogs use a 24 dp-radius card with a hairline border, put the 40 dp icon beside the title instead of above it, and use pill buttons (filled primary confirm, soft danger confirm, ghost cancel and an optional neutral action), with a 50% scrim drawn at the Activity root so the status-bar area dims as well; the Material AlertDialogs for sign-out, playlist create / delete, the 18+ notice and library link / remove were migrated to the same component, and confirmation dialogs moved their consequence into the title instead of a paragraph. Bottom drawers are full-width panels flush with the screen bottom (top corners 28 dp, square bottom corners, no border, so they read as continuing below the screen), entering with one blurred low-angle 仰翻 motion and settling upright, with a single-line title and circular close button, grouped rounded action rows without subtitles, and the page behind recedes to 0.94 with a 4 dp upward shift, 22 dp corners and a 42% scrim over an app-background fill. Actions inside a drawer that open a centre dialog (match iwara ID, remove / delete confirmation, integrity check) now let the drawer's exit animation finish before the dialog appears instead of flashing straight over. Settings no longer show ⓘ explanation dialogs — affected rows state the behaviour in their titles (for example 默认 R18（只显示 R18 并隐藏分级筛选）) — the source-file sheet moved onto the same drawer component without its explanatory paragraphs, and delete / remove actions name their consequence directly (「从库中移除（保留文件）」「彻底删除（含文件）」).

- Online image grids — the Iwara 图片 segment, the author page 图片 segment and favorite images — now use a fixed three-column layout of compact 3:4 cards matching their skeletons: a 12 sp semibold single-line title, an 18 dp avatar author row, a compact 11 dp stat row with a 6 dp gap, and 8 dp grid gaps (previously `Adaptive(120 dp)`, which showed only two columns on a 360 dp phone, with larger card text). The age moved onto the cover's bottom-left corner like video cards. Author page video / image / post grids now share the same 8 dp gap as their skeletons.

- On the author page, the author info (with follow / friend buttons) remains the grid's full-width first item that scrolls away, while the segment pills and source / sort row are once again a separate sticky overlay: only at the very top are author info and the bar shown together; after the info scrolls out the bar locks at the top and only the content moves beneath it. Switching segments preserves the locked or top state, and the header skeleton mirrors the two-button row without drawing a duplicate pill row.

- Following and follower list rows now match their skeleton size: the Profile action is a 48×26 dp pill instead of a 48 dp-tall text button and the name uses 14 sp type, so the card keeps the same 60 dp height as the placeholder and no longer jumps when the skeleton reveals.

- On the Me page, sign-out moved from a full row in the account card to a single icon at the far right of the avatar row, and tapping it now opens a confirmation dialog before signing out.

- The Local page top bar shows only the Local title; the small 共 N 个视频 count beside it is removed.

- Choosing a sort option now takes effect on the tap itself while the menu closes in parallel: the chip label and arrow update immediately, the visible video cards flip upward out of view one after another (12 ms apart), the list jumps to the top and reorders, and the top cards flip back down; the Authors and Tags views commit at once and scroll to the top. The scroll-to-top button and the sort-change scroll use the list's own decelerating scroll (`animateScrollToItem(0)`), which glides to the resting top without a pre-jump, a fixed-duration burst or a final snap, and without any extra card lift or settle animation.

- Every top-bar search bar (Local and Iwara) now expands and collapses with the same spring morph as the small menus: the 44 dp circle grows into the full-width pill with one small overshoot and a 7 dp whole-surface motion-blur pulse, the placeholder sharpens in, and the sort/rating chips fade out beneath the growing pill and return when it collapses.

- Entering the player no longer delays the video until the slide-in animation ends: the player view mounts and playback prepares immediately, with the cover masking only until the first frame arrives. Page transitions and tab switches freeze the main glass backdrop instead of re-recording it every frame, the player view is pre-warmed once, and local-library recomputation is conflated and serialized off the main thread, so entering the player, switching pages and refreshing stutter less.

- Settings choices with up to four options are now full-width equal segments, while longer lists (resolutions and super-resolution models) open from a normal settings row with the value and chevron on the right, like a switch row; theme colours stay as swatches.

- The "Default resolution" playback setting is now "Online resolution".

- All pop-up menus — player quality/SR, settings dropdowns, sort/source chips and download actions — now grow out of the pressed control on a spring: the panel grows from the control's rect with its fill fading in, keeps capsule corners while it expands, then settles into the card's 16 dp corners; the menu content is laid out once at its final size, scales with the panel and is the only layer given content blur, while the panel's whole-surface blur follows its motion speed and clears at rest; the control's own copy (container and badge included) shrinks and fades into the panel, and closing reverses that spatial sequence and swaps which element is the target: the menu panel retracts from the card into the control with the mirrored centre dip and corner change while its surface blur rises and its content fades (the absorbed source), and the control's copy enters as the target with the opening menu's spring overshoot pop and 7 dp motion blur pulse, springing back from the absorbed position slightly past the control centre and settling onto it; the closing progress runs the same forward spring (fast first, then a single small overshoot and a slow settle) stretched to the same total length as the opening instead of being compressed into the 185 ms it takes the opening spring to first reach full progress, and an interruption during the opening joins the same curve from the frame that was on screen without stalling or rushing; the closing landing rect follows the trigger control's live measured rect each frame, so a trigger whose label width animates during the close carries the panel and its copy along without changing the close's pace. The morph is anchored to the control's visible rect rather than its 48 dp touch area, so chip menus no longer carry an invisible band above the capsule; menu rows ignore taps until the menu has settled. The popup keeps its shadowed window inside the screen so the copy cannot drift, and the real control stays until its copy is on screen, then swaps with the copy in a single frame — overlapping the two would brighten the translucent chip container — while the now-transparent popup window is removed two frames later, so neither handover blinks or leaves a second pill.

- Deleting a locally playing video from the player now ends playback, returns to the previous page and then deletes it, instead of refusing with "exit the player first". The player's top-bar round buttons use a more transparent background.

## [0.2.4] - 2026-12-05

Local video actions and update settings are simpler, the author page filter is one list, and a broad sweep of download, library, session and overlay bugs is fixed.

### Fixed

- The stacked player page no longer flashes a sliver of itself before sliding in: its covered-page offset is reset on the entry frame itself, so opening a video from an author page and returning to the saved video both start fully off-screen.

- The video saved underneath an author page now sits at its resting position while covered, so dragging the author page back reveals the player instead of the home feed, and the player no longer appears in one jump when the author page closes.

- During a predictive-back swipe, the page underneath the dragged player or author page now follows the finger instead of staying shifted and dimmed until release.

- Opening a video from an author page that sits above the player now stacks a new player page on top instead of re-using the covered one: it enters from the right like any page, and closing it and the author page returns to the previous video at its saved position.

- The file-integrity check no longer deletes videos imported into the library. It verifies only files it can confirm this app downloaded; an imported file, or one whose download record cannot be confirmed, is reported as unverifiable and left untouched, while a damaged download is still replaced once.

- Signing out while a token refresh is in flight no longer restores the previous account: a late refresh, profile load or playlist load is dropped, and a stored access token without a refresh token is never restored.

- A repeated download tap no longer starts a second worker on the same video, and an automatic integrity repair that cannot start in the background leaves a failure card instead of crashing the app.

- The beta update channel now receives later release candidates of the same version instead of stopping at the first one.

- In fullscreen the playing file stays protected from deletion, the source-management sheet opens above the whole page instead of inside the 16:9 video box, and a CDN URL rejected with 403/404/410 is retried a bounded number of times.

- Comments stay attached to their own video, image or post when several panels are open; author pages no longer crash when a page repeats an item; a tag tapped in a playlist or the player always searches online; and the replies label is fully bilingual.

- Download repairs now report what actually happened: a replace job no longer claims success when the broken file could not be deleted, a resume whose quality disappeared fails with a message instead of appending a different rendition, and a cancel issued while the signed URL is still being resolved (including during auto-resume or after permanently deleting the video) is honoured. Paused partials keep their file address, deleting a just-finished download no longer triggers a re-download that brings it back, and an automatic repair consumes its one-per-video budget only when the file is actually broken.

- A library folder whose permission was revoked, was deleted or now lists no videos reports a clear warning with a re-select hint instead of "scan complete" with a stale count; picking a different folder during a running scan now rescans with the new folder.

- A profile refresh discovered after a server-side session revocation no longer flips the UI back to signed-in or erases the expiry notice.

- The player stays paused through the 1003 "detaching surface" recovery instead of starting audio, the seek bar exposes accessibility semantics and a 48 dp touch target, and the super-resolution auto-disable reason survives the automatic rebuild. Player progress timestamps follow the in-app language.

- Comments load past the first 32, the empty-search "Show all content" hint actually reloads the results, Images/Posts ask a signed-out user to sign in, playlist create/delete failures show the error, changing the author-page sort during a load applies, follower lists paginate, a tag tapped on a page over the player opens the filtered feed, and a late like or resolve result no longer leaks onto the next video.

- Update checks distinguish "no eligible release" (shown as up to date) from a network failure, record the check time either way so automatic checks keep their interval, ignore a result that arrives after a channel switch, and fail over to the secondary domain on a connect timeout.

- The local library says "no matching content" when search or filters hide everything instead of asking to import a folder; tag-cloud scrolling freezes the glass backdrop like every other list; folder, month and author bucket labels follow a system-language change.

- "Protect screenshots" now also covers bottom sheets and dialogs, and the diagnostics buffer no longer records search queries, tag names or author handles.

- The author-page scrollbar seek lands under the finger inside the header band and the bar is not drawn when its geometry is unavailable; bottom tabs and pill selectors announce which item is selected; dragging a bottom-sheet handle while it closes can no longer strand the sheet; a vertical swipe over the opacity slider scrolls the page.

- Manually linking a video to an iwara ID can no longer resurrect a row deleted in the meantime, scans write fetched metadata in batches instead of re-querying the whole library per file, and malformed API responses with null list elements no longer crash playlist, library or player screens.

- Download failure text and restored failure cards now follow the in-app language instead of freezing the language used when the download failed; a corrupt download-history file is backed up rather than silently overwritten by the next completed download.

- Watch-history covers survive removing the video from the library: a cover still referenced by a history row is not deleted with the library entry. A failed file deletion shows a bilingual message instead of raw platform text.

- The Me tab scrollbar sits on the right edge and freezes the glass backdrop while dragged, and library section markers stay correct after a re-sort or refresh.

- Theme color swatches preview the palette the app will actually use under a forced Light or Dark theme, and turning Developer mode on or off changes resolve-error detail immediately.

- The super-resolution degraded fallback fills the whole output frame, a failed model configure releases the buffers it had already allocated, and related-video prefetch picks the first uncached candidate instead of stopping when the first one is cached.

- Update downloads accept only HTTPS URLs on GitHub's release hosts, including every redirect hop, with the checksum held to the same rule.

- Watch progress is written as a single atomic update, so an older snapshot can no longer roll the saved position back or recreate a removed history row.

### Changed

- The author page's video filter is now "All" (the online list, the default) or "Local"; the separate mixed local/online view is gone. A local-only author still sees local videos under "All" instead of an empty page.

- Automatic update checks and their frequency now share one card: the switch alone turns checking off, and the launch/daily/weekly choices expand below it with the same animation as other collapsible settings.

- Local video actions now use one four-action sheet from both the library card long-press and the player's "More" button: match iwara ID, check file integrity, remove from the library, and delete permanently. The sheet uses single-line actions with no subtitles, and a pure online video no longer shows the button.

- Onboarding, settings, dialogs and update screens drop explanatory subtitles that restate the title or repeat the confirmation text; the remaining essential details moved into the titles.

- The orange and teal light-theme primaries are slightly darker so their text and filled buttons meet WCAG AA contrast; the other palettes are unchanged.

- Playlist and comment changes always use the primary API domain, so they no longer report success when the secondary host silently ignores the request.

- The unreachable "Ignore this version" card is gone from Settings; the update dialog's Ignore button remains the single working path.

## [0.2.3] - 2026-11-22

Downloads are verified, resumable and checkable, the app can update itself, and the player, scrollbars and overlays get their finishing pass.

### Added

- A finished download is verified silently: the file's length and MP4 box structure are checked, a damaged file asks for one automatic re-download, and the second failure only notifies.

- Long-press the downloaded button on the player, a local library card or a home card action sheet to check a file on demand: a confirmation explains the read-only check, an indeterminate progress dialog stays up while it runs, and the result names the problem in plain language.

- Local library cards list a red "Permanently delete" next to "Remove from library"; it asks for a second confirmation and deletes the file together with its record.

- Downloads that were queued or running when the app closed resume on the next launch; Settings > Storage > Auto-resume downloads turns this off.

- Settings > About > Updates checks GitHub Releases for stable or beta updates, manually or automatically, verifies the APK's SHA-256 and installs it, with a frequency and an ignore-version option.

- An 18+ declaration on the last first-run page keeps "Get started" disabled until "I am 18 or older" is checked; Skip shows the same notice, and it is asked once.

- A "Protect screenshots" switch under Settings > General > Privacy (default off) blanks screenshots, recordings and the recent-apps preview.

### Changed

- Dialogs and long-press action sheets open in their own windows, so a dialog or sheet is always drawn above the player, the floating navigation bar and the drawer scrim; the local-card sheet is now modal with a visible scrim.

- Single-column sheets size themselves to their content up to the filter sheet's height, instead of always reserving 88% of the screen and leaving empty space under a short action list.

- The default glass opacity is 70% instead of 80%.

- The player's back and overflow buttons are separate floating glass buttons that follow the theme instead of a forced dark circle: white with dark icons on the light theme, dark with light icons on the dark theme. They shrink to 38 dp, and in frosted mode they use the same glass recipe as the floating navigation bar and sample the current video frame instead of a still cover.

- The player top bar no longer shows the debug diagnostics button; the diagnostics sheet is still under Settings.

- Opening an author from the player pushes the author page above the player instead of closing it: back returns to the still-loaded video, an already open author page is reused rather than duplicated, and playback pauses while the page covers it.

- The player title fades out with the controls.

- The search field keeps its query and expanded results across tabs without focusing itself or opening the keyboard, and leaving the field while editing commits the search instead of dropping it.

- Up to two downloads run in parallel, falling back to one with a backoff when the server answers 429/403; each transfer uses a 256 KB buffer.

- Online playback starts after 1 s and keeps a 15 s minimum, 60 s maximum buffer ahead, keeps up to 16 connections and reuses signed URLs prefetched while the player opens.

- Local library cards open an action sheet (set iwara ID, check integrity, remove from library, permanently delete) instead of the ID dialog directly.

- Author pages now have a continuous scrollbar with the author's name in the drag bubble, like other feeds.

- Scrollbars start below the search bar, and dragging the thumb lands the list under the finger without jank or a snap-back.

- While a scrollbar thumb is held, cards draw as same-height placeholders; releasing restores covers, badges, authors and tags.

- Scroll positions and loaded pages survive switching tabs, Iwara segments and searches; returning no longer jumps to top or refetches.

- Predictive back works on overlay pages, sheets and the player again, and follows the finger on Android 14+.

- Download cards are compact: title, status and progress share a line, redundant labels are gone, and buttons are smaller.

- Card tags stay on one line; a trailing +N chip counts hidden tags, so cards keep equal height.

- Scrolling no longer re-records the frosted backdrop every frame; recording pauses while the list moves and resumes when it stops.

- The player still slides in over 320 ms, but the video area shows the cover until the first frame; the player is created after the slide and the cover fades out.

- Fullscreen player controls inset from the cutout, navigation bar and gesture area with 48 dp touch targets.

- The R18 badge's contrast rises from about 3.3:1 to about 5.3:1.

- Version codes are now `major * 1,000,000 + minor * 1,000 + patch`, so 0.2.100 and 0.3.0 no longer collide and updates compare the right release.

- The download list keeps the 20 most recently finished downloads and no longer drops queued tasks; tasks merge by video id instead of duplicating.

- Opening a page from a long-press sheet now slides it in over the sheet, matching every other overlay push.

### Fixed

- The integrity check dialog can no longer be covered by the player or the floating navigation bar, and it keeps the check private while running: the scrim and back press do not dismiss it, and a damaged result offers a "View downloads" shortcut.

- The local library long-press sheet is no longer translucent, click-through and cut off by the floating navigation bar; it uses the shared bottom sheet host and the mockup's row style, and its confirmation dialogs use the shared dialog window.

- Removing a local video from the library no longer deletes its record when the file itself cannot be deleted; the row stays and an error is shown.

- A download counts as complete only when the received bytes match the server's total; truncated transfers keep their partial file and retry.

- Seeking a streamed video rejects a partial response that starts at the wrong offset, and plain `http` download links are upgraded to `https`.

- Opening an author from Following no longer fails intermittently: handles are normalized, requests are limited and retried once, and the page shows a retryable error.

- A transient network error now retries inside the same download with a visible 3 s / 10 s / 30 s countdown instead of failing the task.

- Settings > About shows the update settings instead of a duplicate version card.

- Local covers no longer disappear after the cache is cleared: generated covers live in private storage, old cache covers carry over, and a rescan regenerates missing files.

- The back-to-top button on author, profile and playlist pages now matches the library's bottom bar in height and frosted fill in both themes.

- Dragging a scrollbar thumb now counts as scrolling for the frosted backdrop, so a fast drag no longer stutters.

- Downloads interrupted by an app close now actually resume on the next start.

- An indexed file shorter than the recorded total is resumed instead of being treated as a finished download.

- A library scan no longer deletes entries when the folder provider fails; an undetermined answer keeps the row and retries next scan.

- Re-fetching metadata no longer resurrects a deleted video or overwrites the file name, cover path or modification time a download just wrote.

- Long download names are shortened to 120 characters and 200 bytes, keeping the video id and extension.

- The download list no longer hides the seventh and later queued tasks.

- Library scans stop at 12 levels deep.

- Session tokens are no longer stored as bare plaintext; when the keystore cannot encrypt, the app writes a marked degraded value and Settings > General shows a warning.

- Switching light/dark while the player is fullscreen no longer leaves the screen unlocked or the system bars visible.

- Switching between two local files of the same video no longer resets playback; the watch-history key follows the video, not the file path.

- Unplugging headphones now pauses playback instead of continuing out of the speaker.

- The player's predictive back gesture now checks whether back is enabled, so a page with back disabled no longer consumes it.

- The notification permission is requested after the first-run guide, and skipped when already granted or when the system will not show it again.

- Starting in dark mode no longer flashes a white window; the window background follows the theme.

- The player no longer recreates on a font-size, display-density or screen-size change, so playback keeps its position.

## [0.2.2] - 2026-11-03

### Added

- The app is bilingual. Every screen, dialog, status message, notification and error text is
  available in Simplified Chinese and English, and Settings > General > Language switches between
  following the system, Chinese and English. Switching takes effect immediately, including the
  library's month, root-folder and unknown-author labels, which are recomputed without rescanning.

- A first-run guide explains the language choice, the library folder, the download folder and the
  main preferences before the app opens for the first time. It can be replayed from
  Settings > About > Show the first-run guide again.

- Audio decoding now falls back to a bundled FFmpeg decoder. It covers AAC (including Main),
  AC-3, E-AC-3, DTS, TrueHD, MLP, MP3, FLAC, ALAC and PCM mu-law/A-law, and is preferred over
  platform decoders, which still handle the formats it does not: a stream the device's decoder
  claims to support but then rejects is decoded in software instead of failing. This uses Jellyfin's
  prebuilt media3 FFmpeg decoder artifact and moves AndroidX Media3 from 1.4.1 to 1.5.0.

### Changed

- The project is now licensed under the GNU Affero General Public License v3.0 instead of the MIT
  license. The README defaults to English with a Simplified Chinese translation, and shows the app
  icon and screenshots of the local library, the player and the first-run guide.

### Fixed

- Playback no longer stops at the first decoder that fails to initialise. The player enables
  ExoPlayer's decoder fallback, so a video whose preferred decoder fails — or that has no hardware
  decoder on the device — is retried on the next platform decoder, including Android's software
  decoders, instead of failing outright.

## [0.2.1] - 2026-10-28

### Added

- The local library shows one entry per video instead of one per file. A video downloaded in
  several qualities used to appear as several cards; rows are now folded by Iwara id (files whose
  id could not be parsed always stay separate), and the highest quality is the one that plays by
  default.

- The player's quality chip lists the copy on disk, so a second quality can be played without
  leaving playback, and the same menu opens 「管理源文件…」. Removing sources asks for a selection
  first: the disk file is kept unless 「同时删除磁盘上的文件」 is switched on, deleting every source
  warns that the entry will leave the library, and a file the system refuses to delete is reported
  instead of silently ignored.

### Fixed

- Switching accounts no longer leaks the previous account's data. Logging out, a session expiring,
  or signing in as someone else now clears the account-scoped state held in memory —
  subscriptions, favorites, playlists, the comment pane, and the follow/like snapshots — instead of
  leaving it on screen while the new account's pages were appended onto the old account's lists.

- The offline playlists cache is stored per account instead of in one shared slot, so launching
  without a network can no longer show the playlists of whoever was signed in before.

- A manually pasted access token is decrypted when the repository starts. The startup path used to
  read the raw preference, which after token encryption is `v1:` ciphertext; had the manual-token
  entry point been reintroduced, every authenticated metadata request would have carried the
  ciphertext as its bearer token and failed.

- Player error recovery actually resumes playback. The rebuild path took the "should I keep
  playing" flag from `isPlaying`, which is already false by the time the error callback runs, so
  the 7001 (effect pipeline) and 1000 (frame queue) recoveries rebuilt the player paused — with the
  error panel cleared, that looked like an unexplained silent stop.

- The 1000 frame-queue recovery honours its two-attempt cap. The counter was reset inside the
  prepare effect, which the recovery path itself re-enters, so every rebuild refunded its own
  budget and a video that kept hitting the error could rebuild the player instance forever.

- The playback page shows the author's avatar. It built the URL with the video-thumbnail template
  instead of the avatar template, so the avatar slot rendered empty.

- Opening a streamed (not downloaded) video seeds the follow state for its author, so an already
  followed author no longer shows as 「关注」 and the first tap does not silently follow them again.

- Cancelling a queued download actually cancels it. The cancel button only removed the record,
  the list entry and any partial file; the job stayed in the service queue, so the worker started
  it once the previous download finished and re-registered it as running — the task came back.

- A download that waited in the queue no longer fails because its signed URL expired. The URL is
  minted when the task is created and carries an `expires` timestamp; the download service now
  checks it when the task reaches the front of the queue and re-resolves the address for the same
  video and quality instead of failing with an HTTP error.

- Download notifications keep the video title in the notification shade, but the lock-screen
  (`VISIBILITY_PRIVATE`) variant is fully redacted. Titles in a lock-screen preview disclose what
  the user is watching; the shade is only visible on an unlocked device.

- The "已加入下载队列" toast appears only after the task was actually queued; previously it was
  shown before the detail request and quality lookup ran, so a failure produced a success message
  followed by an error.

- Destroying the download service now stops the read loop instead of letting it finish the file.

- The library stops trusting rows whose file is gone. A scan only ever added or updated rows, so
  deleting a video in a file manager left its row behind: the online card still showed 「已下载」,
  opening it failed, and downloading the same video again inserted a second row for the same
  Iwara id — after which "find the local copy" could pick the dead one. A scan now prunes rows it
  did not find on disk, and only after confirming the file really is absent.

- Re-downloading a video whose local file was deleted replaces the old row instead of adding a
  second one for the same Iwara id.

- A cancelled scan no longer leaves the library page stuck on 「正在检索」. The progress state is
  cleared when the service is destroyed or hits the foreground-service time limit, and a scan that
  cannot open its folder now reports the failure instead of finishing with 「检索完成」.

- The player's quality and super-resolution menus no longer open off-screen. Placement used to be
  pinned to "always downward" with a hard 120 dp height floor, so a chip near the bottom edge (and
  any fullscreen window) pushed the menu past the screen border. The menu now opens into the side
  that actually fits (upward from the bottom bar), right-aligns with the chip, keeps itself inside
  the window and scrolls internally when the content is taller than the space. It also animates:
  fade plus a slight scale from the chip corner on open, and a quicker fade-out on close.

## [0.2.0] - 2026-10-25

### Changed

- Settings pages tightened vertically: list edge padding and card/section gaps 12 dp → 8 dp,
  in-card vertical padding 14 dp → 10 dp, title-to-control gap 12 dp → 8 dp, and the opacity
  slider row min height 44 dp → 32 dp. Top bar, switch rows and chips keep their sizes (touch
  targets preserved). The material preset row now sits above the opacity slider (pick the mode
  first, then fine-tune). Note: `AppEntryCard` is shared, so the 「我的」 page tightens with it.

- Defaults for **new installs** (existing installations keep their saved values): material
  opacity 78% → 80%, material preset 半透明 (translucent) → 磨砂 (frosted liquid glass), and
  fullscreen orientation 自动 (follow system) → 智能识别 (pick landscape/portrait from the
  video's aspect ratio).

- **Breaking:** the application ID changed from `io.github.amatsukiichika.iwaramanager` to
  `io.github.amatsukiichika.iwaram` (Kotlin package renamed to match). Android treats this as a
  different app: existing installations cannot update in place and must uninstall first, and
  local data (library index, watch history, settings) does not carry over. Downloaded media in
  user-chosen folders is unaffected.

### Added

- Settings → General → 「本地库」 gains a "隐藏未匹配的视频" (hide unmatched videos) switch:
  when on, the library grid hides local videos that never resolved to an Iwara id (filename
  could not be parsed and none was assigned manually). Videos that have an id but whose metadata
  has not been fetched yet still show - that state is transient (right after a download or while
  retrying on a bad network). Hidden entries are counted into the "N hidden" empty-state line.
  Author buckets and author pages are unaffected.

### Fixed

- Secondary pages (overlay stack, player, settings and its category pages) stuttered when a
  swipe-back gesture was released: the exit animation used a fixed 320 ms tween with a
  zero-initial-slope easing and inherited none of the finger's momentum. Release velocity is now
  estimated from the back-gesture progress stream, and the exit tween covers only the remaining
  distance at a duration derived from that velocity with a fast-out easing, so the page keeps
  gliding at the speed the finger left it at.

- The detail pane's scroll-back-to-top animation when switching to a recommended video never
  actually played: clearing the previous video's recommendations collapsed the list below the
  viewport, so LazyColumn clamped the scroll position straight to 0. The previous video's
  recommendations are now kept until the new list arrives (guarded against stale responses),
  keeping the list tall and the animation visible.

## [0.2.0-rc.1] - 2026-10-24

### Security

- Encrypt stored Iwara session tokens (refresh/access) and the manually pasted access token with
  an AndroidKeyStore AES-256-GCM key before they reach SharedPreferences. Legacy plaintext values
  migrate to ciphertext on startup; when KeyStore is unavailable the app degrades to the old
  plaintext behaviour, and a lost key is treated as logged out rather than falling back.

### Changed

- Target Android 16 (`targetSdk` 36). Edge-to-edge and predictive back were already in place;
  the dataSync foreground services now implement `onTimeout()` so downloads pause gracefully
  when Android 15+ enforces the 6-hour/24h limit, resuming via the existing 「继续」 flow.

- Upgrade the network stack: Retrofit 2.11 -> 3.0 and OkHttp 4.12 -> 5.5.1.

- Add Room secondary indexes (schema v3): `videos.iwaraId` for download dedup lookups,
  `(videos.metaFetched, videos.iwaraId)` for the pending-metadata scan, and
  `video_tag_cross_ref.tagId` for the tag JOIN - all previously full table scans.

- Housekeeping: ignore `.zcode/`, drop `validateDistributionUrl=false` from the Gradle wrapper
  properties (restoring default distribution URL validation), log SAF persistable-permission
  failures, stop the download service via the framework startId protocol once the queue drains
  (instead of leaving an idle service resident), and reuse thread-safe `DateTimeFormatter`s for
  the download-list and relative-time date labels.

### Fixed

- Rethrow `CancellationException` in the online feed pager and view-model catch blocks instead of
  surfacing it as a load error / diagnostic log noise when a screen is left mid-request.

## [0.1.0] - 2026-10-24

First public release.

### Added

- **Online browsing** — trending and latest feeds, tag browsing, search, author pages.
- **Local library** — import and scan media folders, fetch metadata from the site, then
  browse the result grouped by folder, author, date or tag, with search and sorting.
- **Playback** — ExoPlayer-based player with fullscreen, swipe-to-seek, double-tap to seek,
  quality selection and resume from the last watched position.
- **Super resolution** — optional Anime4K shader models running on the GPU.
- **Downloads** — background download service with resume support.
- **Watch history** — automatic history entries with resume playback.
- **Favourites and playlists** — browse and manage the account's favourites and playlists.
- **Content filter** — global include/exclude rules over titles and tags, plus an R18
  visibility toggle.
- **Material 3 UI** — light and dark themes with a choice of accent colours, and an optional
  frosted-glass treatment for the bars.
- **Crash log capture** — uncaught exceptions are written to a file for troubleshooting.

[Unreleased]: https://github.com/Amatsuki-Ichika/IwaraM/compare/v0.3.1...HEAD
[0.3.1]: https://github.com/Amatsuki-Ichika/IwaraM/compare/v0.3.0...v0.3.1
[0.3.0]: https://github.com/Amatsuki-Ichika/IwaraM/compare/v0.2.4...v0.3.0
[0.2.4]: https://github.com/Amatsuki-Ichika/IwaraM/compare/v0.2.3...v0.2.4
[0.2.3]: https://github.com/Amatsuki-Ichika/IwaraM/compare/v0.2.2...v0.2.3
[0.2.2]: https://github.com/Amatsuki-Ichika/IwaraM/compare/v0.2.1...v0.2.2
[0.2.1]: https://github.com/Amatsuki-Ichika/IwaraM/compare/v0.2.1-rc.2...v0.2.1
[0.2.1-rc.2]: https://github.com/Amatsuki-Ichika/IwaraM/compare/v0.2.0...v0.2.1-rc.2
[0.2.0]: https://github.com/Amatsuki-Ichika/IwaraM/compare/v0.2.0-rc.2...v0.2.0
[0.2.0-rc.2]: https://github.com/Amatsuki-Ichika/IwaraM/compare/v0.2.0-rc.1...v0.2.0-rc.2
[0.2.0-rc.1]: https://github.com/Amatsuki-Ichika/IwaraM/compare/v0.1.0...v0.2.0-rc.1
[0.1.0]: https://github.com/Amatsuki-Ichika/IwaraM/releases/tag/v0.1.0
