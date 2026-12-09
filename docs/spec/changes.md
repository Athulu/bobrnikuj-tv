# Spec changelog — Bobrnikuj TV

- 2026-12-06 Initial specification (bootstrap). Sources: user requirements,
  chomik-explorer API client, Android TV guidelines, Compose for TV and Media3
  documentation.
- 2026-12-06 Rebranding chomik-tv → bobrnikuj-tv, EN/PL language switch,
  metadata refresh on language change, click-to-cancel downloads, transfer
  status removed from UI, companion app = spec only.
- 2026-12-06 Bug-fix audit (non-obvious paths): local-path MediaItem fix,
  per-title audio/subtitle restore, position save on dispose via app scope,
  cleanup protection for playing file and active `.part`, no read timeout on
  download stream, 416 restart, unique target names, enqueue race guard,
  unique series keys + namespaced TMDB overrides, series not-found state,
  empty free-space dialog message, single re-login mutex.
- 2026-12-06 Build-time configuration (`assets/bobrnikuj.properties`:
  user/password/tmdb_api_key, empty values allowed); rebranded artwork from
  the supplied beaver image (launcher icon, TV banner, login logo); redesigned
  home screen: high-contrast pill navigation, Netflix-style 16:9 tiles,
  beaver placeholders, TMDB-key-triggered metadata refresh, lower-focus-cost
  rendering for low-power boxes.
- 2026-12-06 Instant-start architecture: library snapshot cached in
  `files/library_cache.json`, metadata hydrated from Room before any network,
  one chomikuj sync per launch + manual refresh button, missing-only TMDB
  fetches, persistent image cache with full artwork/episode-still prefetch.
  Tab switching now selects on focus (no OK), Settings is a right-side gear,
  free-space text removed from the header, season chips scroll horizontally
  without wrapping, series metadata auto-loads, launcher icon crops the bottom
  instead of the head.
- 2026-12-06 Navigation + settings polish: real Navigation Compose back stack
  (player → series → previous home tab/scroll), seasons switch on D-pad focus,
  "Change match"/"Back" buttons removed from series detail, settings rebuilt
  into consistent label-left/control-right rows with high-contrast accent
  focus, red sign-out moved to the final row, library cache cleared on logout.
- 2026-12-06 Player polish: playback always resumes at the saved position
  (resume prompt removed), custom title/track bar follows PlayerView's
  controller visibility, subtitles use transparent background + black outline,
  selected/focused audio & subtitle rows use the accent highlight; in-player
  Back buttons removed (remote Back only).
- 2026-12-06 Series/player navigation refinement: entry focus goes to the
  highest downloaded episode of the highest downloaded season (Season 1 when
  nothing is downloaded); seasons switch on focus; track chooser is a compact
  focus-trapped dialog; exactly one audio/subtitle override is active (fixes
  English→Polish switching and overlapping cues); top player bar hides in sync
  with the native controls; Back hides controls/dialogs first and exits only
  from the hidden state.
- 2026-12-07 TV navigation polish: episode rows use border-only focus without
  scaling; the player has one gear that opens a compact combined audio/subtitle
  panel; the native Media3 settings gear is hidden; hidden-player OK opens the
  controls and pauses; Back hides dialogs/controls first and then returns to the
  exact episode; focus wraps through header tabs, movie/series grids, seasons
  and episodes.
- 2026-12-07 Navigation edge rules: the right edge of the Movies grid switches
  to Series (left edge to Downloads); Series edges switch to Downloads/Movies.
  Season edges are blocked, while Left/Right on an episode switches to the
  adjacent season with the same episode number (or episode 1). Back from the
  player returns to the exact selected episode/movie. Downloads are compact
  two-card rows with a separate red trash tile and no focus scaling.
- 2026-12-07 Player back robustness: the player now renders OUTSIDE NavHost, so
  Back has a single handler (dialogs → hide controls → close) and closing
  restores the previous screen with its saved state and focus target. Tab-edge
  switching focuses the target header tab first to stop the Movies↔Series
  flicker, and track chooser rows no longer scale on focus.
- 2026-12-07 Back hardening: the player view itself intercepts the Back key,
  only the focused header item is highlighted orange (selected-but-unfocused
  items use an accent outline/text), and the last selected tab/movie/episode is
  persisted outside the composition so Back always restores the exact focus.
- 2026-12-07 Remote compatibility: the Activity now routes Back/OK/arrow keys
  to the player while it is open, so OEM remotes (Mi Box) work even when no
  view owns focus; the player view keeps focus after the controller hides.
- 2026-12-07 Back priority fix: 250 ms debounce inside the player plus a 600 ms
  global guard after closing swallow bounced Back events from TV remotes, so a
  second Back can no longer finish the activity. The native Media3 settings
  gear is re-hidden on player events, the duplicate top-right time is removed,
  and Downloads rows navigate Left→Series / Right→Settings.
- 2026-12-07 Back final approach: MainActivity.dispatchKeyEvent intercepts the
  Back key before the window, views, Compose or the back dispatcher can see it,
  and routes it to the player. The selected header tab keeps an accent border
  and text while unfocused, and Movies/Series grids focus their first item on
  launch so no extra remote press is needed.
- 2026-12-07 Back state machine (implemented): one press = one step
  (dialog → hide controls → close), auto-repeat suppressed via ACTION_UP
  tracking, Back codes {4, 111, 97} recognized, onBackPressed + dispatcher
  callbacks + 1200 ms post-close guard, diagnostic logging under tag
  BobrnikujKeys. Selected tabs are always accent-filled; a branded splash
  replaces the login screen while stored/config credentials are checked, and
  session expiry re-authenticates in the background without signing out.
- 2026-12-07 ROOT CAUSE of Back "exiting the app" (found via on-device adb
  test): closing the player crashed with "Player is accessed on the wrong
  thread" because saveState/release ran on Dispatchers.Default. Fixed by
  hopping to Dispatchers.Main.immediate / main Handler in PlayerController.
  Verified live on MiTV_AFMU0: Back hides controls, second Back returns to the
  episode list with focus restored, app stays running; OK reopens and pauses.
- 2026-12-07 Verified on-device: the native Media3 gear is hidden reliably by
  content-description (the id-based lookup missed it) on a 500 ms re-hide loop;
  OK semantics are now stop=keep controls visible, play=hide controls
  immediately. Confirmed live: logs show pause/play branches and Back returns
  to the episode list with focus intact, no crash.
- 2026-12-07 ROOT CAUSE of the "controls flash back after OK→play" flicker:
  Media3 `PlayerView` auto-shows the controller on playWhenReady/playback-state
  changes (`auto_show` default). Fixed with `controllerAutoShow=false` plus
  fully explicit show/hide, a forceHidden re-hide guard and a 500 ms stomp
  loop. The native controller also no longer treats pause as "show
  indefinitely", so the show timeout is managed explicitly: 0 while paused
  (controls stay), 5000 ms while playing. Verified live on MiTV_AFMU0:
  OK→play hides controls at once and they stay hidden; OK→pause keeps them
  visible.
- 2026-12-07 BACK on non-player screens fixed for Android 13+: androidx.core
  no longer routes KEYCODE_BACK to onBackPressed on API 33+, and this TV's
  WindowOnBackInvokedDispatcher is not wired, so Back was silently swallowed
  (series detail never popped). MainActivity now routes Back to the
  OnBackPressedDispatcher (NavHost pop) and finishes the activity at the app
  root. Verified live: series detail → Home, Home → app exit.
- 2026-12-07 Downloads focus restoration: `lastPlayedDownloadId` survives the
  player, so Back from the player returns focus to the exact downloaded row
  that was playing; entering the Downloads tab otherwise focuses the first
  row (no dead focus / extra remote press). Verified live on MiTV_AFMU0.
- 2026-12-09 Screen awake during playback: TV devices drop into their Ambient
  screensaver when the screen timeout expires and video rendering does not
  count as user activity. The player now holds FLAG_KEEP_SCREEN_ON on the
  activity window only while playback is running and releases it on
  pause/end/close (official recommendation for Android TV video playback).
