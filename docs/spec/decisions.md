# Decision log — Bobrnikuj TV

- `DEC-0001` Native Android TV (Kotlin + Compose for TV + Media3). Alternatives
  (Flutter, React Native) have weaker TV ecosystems. Status: accepted.
- `DEC-0002` TMDB for metadata (Polish descriptions, episode stills, free key).
  Filmweb has no API; OMDb is English-only. Status: accepted.
- `DEC-0003` Download-then-play only. chomikuj download links are HTTP files,
  not streaming manifests, and transfer is unreliable for seeking. Status:
  accepted.
- `DEC-0004` App-private downloads dir (`getExternalFilesDir`) — no storage
  permissions needed, wiped with uninstall. Status: accepted.
- `DEC-0005` Retention default 7 days (1–90), reserve default 500 MB. Status:
  accepted.
- `DEC-0006` Room per-language metadata keys; no automatic refresh. Status:
  accepted.
- `DEC-0007` Phone companion deferred; HTTP+mDNS contract reserved
  (`companion-app.md`), repository split enforced so the future server reuses
  the same logic. Status: accepted.
- `DEC-0008` AGP 9.3.1 + Gradle 9.5.0 + built-in Kotlin (KGP 2.4.21 on the
  buildscript classpath) + KSP 2.3.12 + Room 2.8.5; compileSdk 37, targetSdk
  35, minSdk 26. Status: accepted.
- `DEC-0009` Brand: "Bobrnikuj TV", beaver mascot, dark-brown palette
  (`#17110D` background, `#C98B54` accent). Placeholder vector art until
  AI-generated artwork is approved (original design, not a copy of the
  chomikuj trademark).
- `DEC-0010` Custom OkHttp-based image cache instead of Coil to keep the
  dependency graph small and avoid version conflicts. Status: accepted.
