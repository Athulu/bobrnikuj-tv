# Constitution — Bobrnikuj TV

Project-wide engineering principles. Every change must stay compatible with
these rules.

1. **TV first.** The app targets Android TV / Google TV (API 26+). Every screen
   must be usable with a D-pad remote at 3 m distance: large text, clear focus
   states, no touch-only interactions, no portrait-only layouts.
2. **Dark, warm palette.** Dark browns from `ui/theme/Theme.kt` only; no ad-hoc
   colors in screens.
3. **Chomikuj isolation.** All chomikuj.pl protocol details live in
   `data/chomikuj/`. Nothing outside may depend on the wire format. The API is
   unofficial and can break — keep it replaceable.
4. **Never delete remote data.** The app only ever removes local files.
   Chomikuj delete endpoints are not used in production code.
5. **Credentials are encrypted.** Passwords are stored only through
   `CryptoStore` (Android Keystore AES-GCM) and sent only to chomikuj.pl.
6. **Downloads are explicit and local-first.** Nothing plays until it is fully
   downloaded; downloaded files are marked and auto-expire per settings.
7. **Metadata is cached forever** (per language). Once fetched, content works
   offline; refresh only on user request.
8. **English-first i18n.** All user-visible strings live in
   `res/values/strings.xml` (English default) with `values-pl/` translations.
9. **Repository/ViewModel split.** Domain logic lives in repositories so the
   future remote-control server (phone companion) can reuse it.
10. **Kotlin + Compose TV.** Compose for TV components (`androidx.tv.*`) for
    interactive elements; no fragments, no XML screens.
