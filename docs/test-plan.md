# Test plan — Bobrnikuj TV

## Automated

- Unit (JVM, `./gradlew :app:testDebugUnitTest`): episode parsing, title
  normalization, retention math, storage deficit math. 15 tests, all green.
- Future: integration tests of the chomikuj client against the seeded account
  (login, listing, small download), Room DAO tests, Compose focus tests.

## Manual — 10-foot checklist (on the Chromecast)

1. Fresh install (`adb install -r app-debug.apk`) → sign in once → force-stop
   and reopen → lands directly in the library (no password prompt).
2. Movies tab shows `Gladiator (2000)`, `Inception (2010)`, `Dune (2021)` with
   TMDB posters (after entering a TMDB key in Settings).
3. Series tab shows `Breaking Bad` and `Chernobyl`. Breaking Bad → two season
   chips; Chernobyl → episodes directly.
4. Click an episode → card shows progress → click again → download cancels
   (`.part` removed) → click again re-downloads → card badge "Downloaded".
5. Play the episode: OK toggles play/pause, left/right seek ±10 s, back exits.
   Position resumes after reopening.
6. Play `Dune (2021).mkv`: Audio track dialog shows Polish/English; subtitles
   dialog shows two tracks + Off; selection sticks for that title.
7. Storage: set reserve high (e.g. 3000 MB) in Settings, then start a
   download → free-space dialog appears with live counters; selecting a file
   and confirming starts the download automatically.
8. Retention: set 1 day → use the in-app "Delete expired" after the file
   expires (or wait for the daily worker) → file disappears; verify nothing
   was deleted on chomikuj.
9. Language: switch English ↔ Polski in Settings → all UI text and TMDB
   descriptions follow the selection.
10. Offline: disable Wi-Fi → downloaded items still play; library shows an
    error state with Retry.

## Device matrix

- Chromecast with Google TV 4K (primary).
- Emulator Android TV AVD API 33 (storage-dialog scenarios with a small disk).
- Any Android TV 8.0+ device (compatibility smoke test).
