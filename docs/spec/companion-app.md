# Companion app spec — "Bobrnikuj Pilot" (future, Android + iOS)

This document is the complete contract for the future phone app and the TV
server. Nothing in this document is implemented in v1; the TV repositories are
structured so the server can be added without UI changes.

## TV-side server (v2, on the TV app)

- Embedded HTTP server on TCP **8844**, bound to the Wi-Fi interface only.
- Discovery: mDNS/NSD service `_bobrnikuj._tcp.` with TXT fields
  `name=<friendly name>`, `ver=1`.
- Pairing: the TV shows a 6-digit token in Settings ("Remote control"). The
  phone sends it once; the TV returns a bearer token stored on both sides.
  All subsequent requests require `Authorization: Bearer <token>`.
- State push: WebSocket `GET /api/v1/events` (auth via query param `?token=`)
  emitting JSON events: `library.updated`, `download.updated`,
  `player.state`.

## REST API

| Method | Path | Body / response |
| --- | --- | --- |
| GET | `/api/v1/state` | `{freeBytes, downloads, playing:{refKey,positionMs,durationMs,isPlaying}}` |
| GET | `/api/v1/library?kind=movies\|series` | library cards incl. poster URLs |
| GET | `/api/v1/library/series/{key}/seasons` | seasons + episodes with metadata |
| POST | `/api/v1/downloads` | `{fileId}` → 202; storage preflight same as on TV |
| GET | `/api/v1/downloads` | queue with progress |
| DELETE | `/api/v1/downloads/{fileId}` | delete local file |
| POST | `/api/v1/player/play` | `{refKey}` — play downloaded item |
| POST | `/api/v1/player/command` | `{action: pause\|resume\|seek\|stop, positionMs?}` |
| POST | `/api/v1/pair` | `{token}` → `{bearer}` |

Errors: `401` invalid token, `404` unknown item, `409` storage dialog pending
(phone should prompt the user to free space on the TV), `423` download blocked
by server.

## Phone app (Android + iOS)

- Recommended: Flutter (single codebase) with native plugins for
  mDNS/Bonjour discovery and WebSocket; native Kotlin/Swift is an acceptable
  alternative. UI must match the TV's dark-brown palette.
- Screens: device list (auto-discover), library browser (reuses TV data via
  proxy — the phone never talks to chomikuj directly), downloads with
  progress, remote: play/pause/seek + "play on TV", pairing flow.
- Security: token stored in platform keychain; discovery requires the TV and
  phone on the same subnet.
- Out of scope: phone-side login to chomikuj, phone-side playback.
