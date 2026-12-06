# Bobrnikuj TV

Android TV / Google TV app that turns your private chomikuj.pl folders into a
couch-friendly library. Sign in once, browse Movies and Series with TMDB
posters and descriptions, download videos locally on the TV, and play MP4/MKV
with audio-track and subtitle selection.

![bobr beaver](app/src/main/res/drawable-nodpi/logo_beaver.png)

## Features

- Sign-in to chomikuj.pl with remembered credentials (AES-GCM via Android
  Keystore; password only ever sent to chomikuj.pl).
- Optional **build-time configuration**: fill `app/src/main/assets/bobrnikuj.properties`
  (`user`, `password`, `tmdb_api_key`) and rebuild to be signed in
  automatically. Empty values are valid — the app then shows the normal login
  screen and uses the TMDB key entered in Settings.
- Tabs: Movies (`Filmy` folder) and Series (`Seriale` folder → show → seasons
  → episodes). Season subfolders (`Season 1`, `Sezon 2`, `S01`) are detected;
  single-season shows list episodes directly.
- TMDB metadata: posters, backdrops, overviews, episode titles and stills —
  in English by default, Polish selectable; cached permanently per language.
  Matching is automatic and cached; no manual confirmation step is needed.
- Downloads: click to download, click again to cancel, single-active queue,
  resume via HTTP Range, progress badges, Downloads tab.
- Instant start: the last chomikuj snapshot is cached locally, so the library
  appears immediately. Each launch performs one background sync; the refresh
  button in the header updates the current chomikuj state on demand. TMDB
  metadata and artwork are fetched only for missing items and then read from
  permanent caches.
- Storage: before downloading the app checks `free < size + reserve` and opens
  a selection dialog with live "Needed / To free / Still missing" counters.
  Downloads auto-delete after N days (default 7), only locally — never on
  chomikuj.
- Playback: Media3 (ExoPlayer) — MP4 and Matroska/MKV, embedded subtitles
  (SRT/ASS), audio/subtitle track selection, position resume, ±10 s seek.
- Settings: language, retention, reserve size, TMDB API key, preferred audio
  language, sidecar subtitles toggle, sign-out.
- Future-proofed for a phone companion app (Android + iOS): the remote-control
  contract is specified in `docs/spec/companion-app.md`; repositories are
  split so the v2 TV server can reuse them.

## Szybki start (Windows)

```powershell
git clone https://github.com/Athulu/bobrnikuj-tv.git
cd bobrnikuj-tv

Copy-Item app\src\main\assets\bobrnikuj.properties.example app\src\main\assets\bobrnikuj.properties
# Uzupełnij user=, password= i tmdb_api_key= w utworzonym pliku.

$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat :app:assembleRelease

adb connect <IP_TELEWIZORA>:5555
adb install -r app\build\outputs\apk\release\app-release.apk
```

Prawdziwy `bobrnikuj.properties` jest ignorowany przez git. Można go też
pominąć — aplikacja pokaże wtedy ekran logowania, a klucz TMDB można wpisać
w Ustawieniach. Szczegóły instalacji na Chromecast/Xiaomi/Fire TV:
[INSTALL.md](INSTALL.md).

## Build

Requirements: JDK 17+ (Android Studio JBR works), Android SDK with platform
37 and build-tools 36, Gradle wrapper (9.5.0, cached distribution).

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat :app:assembleDebug      # debug APK
.\gradlew.bat :app:assembleRelease    # minified release APK
.\gradlew.bat :app:testDebugUnitTest  # unit tests
```

Output APKs land in `app/build/outputs/apk/{debug,release}/`. See
[INSTALL.md](INSTALL.md) for sideloading onto a Chromecast with Google TV.

## Build-time configuration

`app/src/main/assets/bobrnikuj.properties` is compiled into the APK. The real
file is **git-ignored**; the repository contains an empty template at
`app/src/main/assets/bobrnikuj.properties.example`:

```properties
user=
password=
tmdb_api_key=
```

- `user` + `password` → automatic sign-in at every startup.
- `tmdb_api_key` → default key when no key is saved in Settings (a key saved
  in Settings takes precedence). Both the v3 **API Key** and the v4 **API Read
  Access Token** are accepted.
- All values empty or the file missing → the app still compiles and behaves
  like a normal login flow.

**Security:** anything compiled into an APK can be extracted. Do not share or
publish an APK built with your real credentials.

## Project layout

```text
app/src/main/java/pl/bobrnikuj/tv/
|-- data/            chomikuj client, TMDB client, Room, settings, crypto,
|                    metadata + library repositories, image cache
|-- download/        queue, storage math, retention, cleanup worker
|-- playback/        Media3 player controller
|-- domain/          models, title normalization, episode parsing
`-- ui/              Compose TV screens and dark-brown theme
docs/spec/           living specification (product, requirements,
                     architecture, decisions, companion-app contract)
tools/seed/          chomikuj test-account seeding and cleanup scripts
```

## Test account seeding

`tools/seed/seed.js` creates (if missing) `Filmy` and `Seriale` on the
configured account, generates short ffmpeg clips, and uploads them through the
chomikuj partialUpload protocol. It only creates new objects;
`tools/seed/cleanup.js` deletes exactly what seed.js created.

```powershell
cd tools/seed
$env:CHOMIK_LOGIN = "..."; $env:CHOMIK_PASSWORD = "..."
node seed.js
```

## Legal / operational notes

- The chomikuj Mobile API is unofficial and may change; the client is isolated
  in `data/chomikuj` so protocol fixes stay local.
- Nothing is ever deleted on chomikuj by the app.
- The beaver mascot artwork lives in `artwork/logo-beaver-original.png` and is
  used for the launcher icon, TV banner and in-app branding.

## License

MIT
