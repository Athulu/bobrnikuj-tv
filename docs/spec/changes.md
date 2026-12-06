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
