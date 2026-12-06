# Requirements — Bobrnikuj TV

Statuses: DONE / IN-PROGRESS / PLANNED. Every requirement has one observable
outcome.

## Functional

- `FR-AUTH-001` (DONE) Sign-in with remembered credentials. Acceptance:
  restarting the app does not ask for the password; expired session
  re-authenticates automatically once.
- `FR-I18N-001` (DONE) English default UI; Polish selectable in Settings.
  TMDB metadata re-fetches in the new language for visible content.
- `FR-LIB-001` (DONE) Library root = folders `Filmy` and `Seriale` matched by
  name; other account content ignored. Pagination handled.
- `FR-LIB-002` (DONE) Refresh and offline tolerance: cached metadata and
  downloaded items remain usable without network.
- `FR-SER-001` (DONE) Series card → details (backdrop, overview) → season
  choice → episode list with numbers/titles/stills.
- `FR-SER-002` (DONE) Filename parsing: `S01E02`, `S1E2`, `1x02`,
  `Episode 2`, leading number; fallback natural-sort numbering.
- `FR-SER-003` (DONE) Movies tab lists mp4/mkv files from `Filmy`.
- `FR-MET-001` (DONE) TMDB metadata with permanent per-language cache.
- `FR-MET-002` (DONE) Manual "Change match" re-picks the TMDB title; the
  override is stored.
- `FR-MET-003` (DONE) Missing metadata degrades to placeholders.
- `FR-DL-001` (DONE) Click behavior toggle: start / cancel / play / retry.
  Single-active FIFO queue with progress on cards and Downloads tab.
- `FR-DL-002` (DONE) Dedupe by fileId; resume via HTTP Range from `.part`;
  expired links re-resolved and retried once.
- `FR-DL-003` (DONE) "Downloaded" only after completion; `.part` hidden from UI.
- `FR-STR-001` (DONE) Pre-download check `free < needed + reserve` opens the
  free-space dialog: candidates with sizes, live counters "Needed / To free /
  Still missing"; confirm enabled only when deficit is covered.
- `FR-STR-002` (DONE) Confirm deletes selected local files and starts the
  pending download.
- `FR-CLN-001` (DONE) Daily WorkManager + on-start cleanup of expired files and
  orphaned `.part` older than 24 h. Local only.
- `FR-CLN-002` (DONE) Retention setting (1–90 days, default 7), manual
  "Delete all / Delete expired".
- `FR-PLY-001` (DONE) Media3 playback: play/pause, ±10 s seek, OSD, resume
  from saved position.
- `FR-PLY-002` (DONE) MKV/MP4 audio and subtitle track selection, saved per
  title; preferred audio language from settings applied once.
- `FR-PLY-003` (PLANNED) Sidecar `.srt` downloaded next to a video (setting
  exists; fetching is deferred to a follow-up).
- `FR-PLY-004` (DONE) Friendly errors: download blocked (605), expired
  session, network failure.
- `FR-SET-001` (DONE) Settings: language, retention, reserve, TMDB key, audio
  language, sidecar toggle, sign-out.
- `FR-RMT-001` (PLANNED) Phone companion contract documented in
  `companion-app.md`; TV server and apps are future work.

## Non-functional

- `NFR-PERF-001` Library loads without jank: listings run off the main thread.
- `NFR-STOR-001` Downloads never fill the disk below the configured reserve.
- `NFR-SEC-001` Password encrypted at rest (Keystore AES-GCM); sent only to
  chomikuj.pl.
- `NFR-COMPAT-001` minSdk 26, targetSdk 35, ABIs arm64-v8a / armeabi-v7a /
  x86_64.
- `NFR-A11Y-001` All focusable elements have visible focus states; no
  touch-only controls.
