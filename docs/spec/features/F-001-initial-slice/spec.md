# Feature F-001 — Initial slice (v1)

## Summary

The whole v1 as one slice: sign-in, library browsing, TMDB metadata, local
downloads with storage management, Media3 playback, settings.

## Acceptance scenarios

1. Fresh install → sign in once → app reopens into the library without
   asking for credentials.
2. Movies tab lists `Filmy/*.mp4|mkv` with posters; Series tab lists one card
   per series folder.
3. Series with season subfolders shows season chooser; single-season series
   lists episodes directly.
4. Click episode → downloads with progress; second click cancels and removes
   `.part`; click again re-downloads.
5. Downloaded episode plays with audio/subtitle switching (MKV), position
   resume.
6. Low free space → dialog lists downloaded files with sizes and live
   counters; confirming deletes selection and starts the download.
7. Retention 1 day (test clock) → file disappears on next cleanup run.
8. Language switch EN↔PL re-renders UI and re-fetches descriptions.

## Boundaries

- In: everything in requirements.md marked DONE.
- Out: sidecar .srt fetching (setting only), remote control implementation,
  USB storage, store distribution.
