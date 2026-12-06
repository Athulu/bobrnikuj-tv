# Architecture — Bobrnikuj TV

## Runtime topology

Single app on Android TV. `MainActivity` (Compose) → screens → repositories →
external systems (chomikuj.pl, TMDB). A future local HTTP server (v2) will sit
next to the repositories, reusing them unchanged.

```mermaid
flowchart LR
  UI["Compose TV screens"] --> Repo["Repositories"]
  Repo --> Ch["ChomikujSession\n(ChomikujClient)"]
  Repo --> TMDB["TmdbClient"]
  Repo --> DB[("Room DB")]
  Ch --> DL["DownloadManager\n(queue, .part, cleanup)"]
  DL --> FS[("app downloads dir")]
  Play["PlayerController\n(Media3)"] --> FS
  UI --> Play
```

## Components

- `data/chomikuj` — unofficial Mobile API v3: MD5 token signing,
  `Api-Key` header, retries, folder listing, download URL. `ChomikujSession`
  re-logs-in once on 401/403.
- `data/tmdb` — search/details endpoints, image URL helper, rate-limit mutex.
- `data/db` — Room: downloads, series/movie metadata (per language), episode
  metadata, playback state, match overrides.
- `data` — SettingsRepository (DataStore), CryptoStore (Keystore),
  MetadataRepository, LibraryRepository (tree building), ImageCache.
- `download` — DownloadManager (queue), StorageCalc/StorageMath (free-space
  math), RetentionPolicy, CleanupWorker (WorkManager).
- `playback` — PlayerController wrapping ExoPlayer with track helpers and
  position persistence.
- `ui` — Compose TV screens and theme.

## Data ownership

- Chomikuj owns library content; the app only mirrors listings and metadata.
- The app owns downloads, metadata cache, settings, credentials; deleting the
  app or the downloads dir loses nothing remote.

## External contracts

### Chomikuj Mobile API v3 (unofficial)

Base `https://mobile.chomikuj.pl`. Headers: `User-Agent:
android/3.8.4 (<uuid>; Google Pixel 6)`, `Token: md5(path + ?query + body +
SECRET)`, `Api-Key` after login.

| Endpoint | Use |
| --- | --- |
| `POST /api/v3/account/login {AccountName, Password}` | → `ApiKey`, `AccountId` |
| `GET /api/v3/folders?Parent=&page=` | paginated `Folders[]`, `Files[]`, `IsNextPageAvailable` |
| `GET /api/v3/files/download?FileId=` | → `FileUrl`; code 605 = blocked |

Errors: 401/403 auth (→ one auto re-login), 429/5xx retried with backoff.
Download stream: GET `FileUrl` with only the User-Agent header, `.part` +
Range resume.

### TMDB v3

Key from settings. Language follows UI (`en` default, `pl-PL`).

| Endpoint | Use |
| --- | --- |
| `GET /search/tv` | series match |
| `GET /search/movie` | movie match |
| `GET /tv/{id}` | overview, seasons |
| `GET /tv/{id}/season/{s}/episode/{e}` | episode name + still |
| `GET /movie/{id}` | movie details |

Images: `https://image.tmdb.org/t/p/{w342|w780|w300}{path}`.

### Phone companion contract (future, v2)

See `companion-app.md`. TV hosts HTTP on port 8844, mDNS
`_bobrnikuj._tcp.`, bearer-token pairing, REST + WebSocket events.

## Failure behavior

- Offline: library error state; downloaded items still play; metadata cache
  still renders.
- Session expiry: one auto re-login; on failure the app returns to the login
  screen.
- Download failure: row marked ERROR with reason; `.part` kept for resume.
- Disk full mid-download: same free-space dialog flow as pre-flight.

## Security

- Password: Keystore AES-GCM (CryptoStore), stored as base64 in DataStore.
- No credentials leave the device except to `mobile.chomikuj.pl` (HTTPS).
- APK sideloaded; release builds use minify + R8.
