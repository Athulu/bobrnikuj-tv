# Product — Bobrnikuj TV

## Problem

chomikuj.pl stores private movie/series libraries, but the web and mobile
clients do not work well on a TV and cannot stream videos directly. The user
wants a 10-foot TV app on Chromecast with Google TV 4K that browses their own
folders, downloads videos locally, plays them (MP4/MKV with audio track and
subtitle selection), and manages the limited device storage automatically.

## Users and actors

- **Viewer (primary):** the owner of the chomikuj account, sitting on a couch
  with a remote.
- **Future phone companion:** a second-screen app (Android + iOS) controlling
  the TV over the local network — spec only, not implemented in v1.

## Goals / success criteria

- One-time sign-in; credentials remembered and reused after session expiry.
- Two tabs (Movies, Series); series show one entry that drills into seasons
  and episodes.
- TMDB metadata (posters, overviews, episode titles) fetched in the UI
  language, cached permanently.
- Click = download; second click while downloading = cancel; downloaded =
  play.
- MP4 and MKV playback with audio/subtitle track selection and resume.
- Downloads auto-delete after N days (default 7, configurable), only locally.
- When free space is insufficient, a selection dialog with live counters lets
  the user delete downloaded files to make room.
- Works on Chromecast 4K (~4.4 GB usable) and any Android TV 8.0+ device.

## Non-goals (v1)

- No streaming/remote playback — downloads only.
- No remote control implementation (contract documented only).
- No external USB storage support.
- No content management on chomikuj (no upload/delete/rename).
- No Play Store distribution (sideload APK), no auto-update.

## Success metrics

- Fresh install → login → browse with posters in under 2 minutes.
- Download of a 1 GB file on typical Wi-Fi completes with visible progress;
  resume works after a network drop.
- Storage dialog appears only when `free < size + reserve`.
