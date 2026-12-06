# Delivery — Bobrnikuj TV

Each milestone ends in a demonstrable outcome.

- `M0` (DONE) Scaffold: Gradle KTS, Compose TV, brown theme, i18n, logo
  placeholder, chomikuj client + CryptoStore + login screen, seed tool.
- `M1` (DONE) Browsing: Movies / Series / seasons / episodes, TMDB metadata
  with per-language cache, offline cache.
- `M2` (DONE) Downloads: queue, click-to-cancel, badges, Media3 player
  (tracks, subtitles, resume).
- `M3` (DONE) Storage: free-space dialog with counters, retention cleanup,
  full settings with language switch.
- `M4` (DONE except on-device E2E) Ship: adb install docs, full `docs/spec/` +
  `companion-app.md`, manual test checklist (`docs/test-plan.md`), release
  build. On-device E2E awaits the user's Chromecast.
- `M5` (PLANNED, separate project) Phone companion per `companion-app.md` +
  TV remote-control server.

## Risks

- Unofficial chomikuj API may change → isolated client, update in one file.
- Chromecast storage is tiny (~3–3.5 GB free after setup) → retention +
  reserve + dialog manage it.
- TMDB requires a free API key → key entered in settings; app degrades to
  placeholders without it.
- Logo placeholder until AI-generated artwork is approved.

## Open questions

- None blocking. Logo artwork approval pending.
