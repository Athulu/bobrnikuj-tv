# INSTALL — Bobrnikuj TV na Chromecast z Google TV (i każdym Android TV)

Aplikacja jest instalowana ręcznie (sideload) — nie ma jej w Google Play.
Poniżej dwie drogi: ADB z komputera (zalecana) i pendrive przez hub USB-C.

## Kompatybilność urządzeń

| Urządzenie | Wsparcie | Uwagi |
| --- | --- | --- |
| Chromecast z Google TV (4K / HD) | ✅ pełne | główny cel projektu; Android 12 / 10 |
| Xiaomi TV Box S (2. gen i starsze) | ✅ pełne | Google TV / Android TV 11, ARM64 — instalacja jak wyżej |
| Xiaomi TV Stick 4K / Mi TV Stick | ✅ pełne | Android TV 11, 8 GB pamięci — te same kroki |
| Amazon Fire TV Stick (Fire OS 7/8) | ✅ z zastrzeżeniami | Android 9/11 pod spodem, apka nie używa usług Google; po instalacji może być widoczna dopiero w Ustawienia → Aplikacje → Zarządzaj zainstalowanymi aplikacjami (albo przez launcher stron trzecich) |
| Najnowsze Fire TV na **Vega OS** | ⚠️ ograniczone | nowy system Amazona nie wspiera (pełnego) sideloadu APK — sprawdź model; starsze sticki z Fire OS działają |

Aplikacja jest wieloarchitekturowa (arm64-v8a + armeabi-v7a + x86_64) i wymaga
tylko Androida 8.0+, więc obejmuje wszystkie wymienione urządzenia.

### Specyfika Fire TV (Fire OS)

1. Włącz **Developer Options** (Ustawienia → My Fire TV → About → 7× klik w
   nazwę urządzenia) oraz **ADB debugging** i **Apps from Unknown Sources**.
2. `adb connect <IP>:5555` i `adb install -r app-debug.apk` (albo aplikacja
   Downloader ze sklepu Amazona).
3. Jeśli ikony nie ma na ekranie głównym, otwórz: Ustawienia → Aplikacje →
   Zarządzaj zainstalowanymi aplikacjami → Bobrnikuj TV → Uruchom.

### Specyfika Xiaomi TV Box / TV Stick

Identycznie jak dla Chromecasta (rozdziały niżej). Mi Box/TV Stick to
certyfikowany Android TV z `adb` i opcją „Nieznane źródła" w ustawieniach —
ikona pojawia się normalnie w rzędzie aplikacji.

## Wymagania

- Chromecast z Google TV (4K lub HD) albo inne urządzenie z Android TV /
  Google TV **8.0 lub nowszym**,
- komputer w tej samej sieci Wi-Fi (dla drogi ADB),
- zbudowany plik APK: `app/build/outputs/apk/debug/app-debug.apk`
  (budowa: `.\gradlew.bat :app:assembleDebug`),
- klucz TMDB (opcjonalny) z darmowego konta na themoviedb.org.

## Konfiguracja przy kompilacji (auto-login i klucz TMDB)

Plik `app/src/main/assets/bobrnikuj.properties` jest kompilowany do APK.
Prawdziwy plik jest **ignorowany przez git** — w repozytorium jest tylko
szablon `bobrnikuj.properties.example`. Skopiuj go pod nazwę bez `.example`,
jeśli tworzysz projekt od nowa:

```powershell
Copy-Item app\src\main\assets\bobrnikuj.properties.example app\src\main\assets\bobrnikuj.properties
```

Zawartość:

```properties
user=
password=
tmdb_api_key=
```

- **user + password** — aplikacja loguje się automatycznie przy starcie.
- **tmdb_api_key** — domyślny klucz, jeśli w Ustawieniach nie zapisano innego.
  Działa zarówno **API Key (v3)**, jak i **API Read Access Token (v4)** —
  wklej dowolny z nich w to samo pole.
- **Puste wartości są w porządku** — APK się skompiluje, a aplikacja pokaże
  zwykły ekran logowania i użyje klucza wpisanego ręcznie w Ustawieniach.
- Konto zapisane wcześniej na urządzeniu (np. po ręcznym logowaniu na inne
  konto) ma pierwszeństwo przed plikiem konfiguracyjnym. Po wylogowaniu
  aplikacja wróci do konta z `bobrnikuj.properties`.

Po uzupełnieniu pliku zbuduj APK ponownie (`.\gradlew.bat :app:assembleDebug`).

> Uwaga: dane wkompilowane w APK da się z niego wyciągnąć. Nie publikuj i nie
> udostępniaj APK z prawdziwym hasłem do chomika.

## Droga A — ADB przez Wi-Fi (zalecana)

### 1. Włącz tryb dewelopera na TV

1. Na Chromecaście otwórz **Settings → System → About**.
2. Kilknij **7 razy** pozycję „Android TV OS build" — zobaczysz komunikat
   „You are now a developer".
3. Wejdź w **Settings → System → Developer options**.
4. Włącz **USB debugging** oraz **Network debugging** (nazwy mogą się różnić:
   „Network debugging", „Debug over Wi-Fi"). Zapamiętaj adres IP wyświetlony
   przy Network debugging.

### 2. Połącz się z TV

Na komputerze:

```powershell
$env:PATH += ";$env:LOCALAPPDATA\Android\Sdk\platform-tools"
adb connect <IP_TV>:5555
adb devices
```

Jeśli `adb connect` zapyta na TV o autoryzację debugowania — zatwierdź ją
pilotem (zaznacz „Always allow").

### 3. Zainstaluj aplikację

```powershell
adb install -r D:\projects\bobrnikuj-tv\app\build\outputs\apk\debug\app-debug.apk
```

Jeśli instalacja zwróci błąd o braku zgody na instalację z nieznanych źródeł:

1. Na TV otwórz **Settings → Apps → Security & restrictions → Unknown
   sources** (albo **Device preferences → Security**).
2. Zezwól na instalację z nieznanych źródeł dla aplikacji „Shell"/„System".
3. Powtórz `adb install -r ...`.

### 4. Uruchom

- Na TV otwórz rząd aplikacji → **Bobrnikuj TV** (ikona z bobrem).
- Zaloguj się na chomikuj.pl — dane są zapamiętane i szyfrowane na urządzeniu.
- (Zalecane) Ustawienia → wpisz klucz **TMDB API key**, żeby ładowały się
  plakaty i opisy.

## Droga B — pendrive / hub USB-C (bez komputera w sieci)

1. Skopiuj `app-debug.apk` na pendrive (FAT32/exFAT).
2. Podłącz pendrive do Chromecasta przez hub USB-C.
3. Zainstaluj menedżer plików z Google Play (np. „File Commander") i w
   **Settings → Apps → Security & restrictions → Unknown sources** zezwól
   temu menedżerowi na instalowanie aplikacji.
4. Otwórz APK w menedżerze plików → zainstaluj.

## Pierwsze uruchomienie — checklista

1. **Zaloguj się** — login i hasło do chomikuj.pl. Apka zapamięta je
   (szyfrowanie przez Android Keystore) i zaloguje automatycznie po restarcie.
2. **Klucz TMDB** — Ustawienia → „TMDB API key". Bez niego działa
   przeglądanie i odtwarzanie, ale bez okładek/opisów.
3. **Foldery** — apka pokazuje foldery `Filmy` i `Seriale` z głównego
   katalogu konta (dopasowanie po nazwie).
4. **Odtwarzanie** — kliknięcie pobiera plik na TV (kolejka widoczna w
   zakładce Downloads), drugie kliknięcie anuluje. Dopiero po pobraniu plik
   się otwiera. MKV ma dialogi ścieżki audio i napisów.
5. **Miejsce** — Chromecast 4K ma tylko ~8 GB (realnie ~3–4 GB wolnych).
   Apka pilnuje rezerwy i sama proponuje usunięcie starych pobrań. Domyślnie
   pobrane pliki znikają po 7 dniach (zmiana w Ustawieniach).

## Aktualizacja

v1 nie ma auto-update. Zbuduj nowy APK i:

```powershell
adb connect <IP_TV>:5555
adb install -r D:\projects\bobrnikuj-tv\app\build\outputs\apk\debug\app-debug.apk
```

Ustawienia, dane logowania i pobrane pliki przeżywają reinstall.

## Przydatne polecenia ADB

```powershell
adb devices                     # czy TV jest widoczne
adb disconnect                  # rozłączenie
adb shell am start -n pl.bobrnikuj.tv.debug/pl.bobrnikuj.tv.MainActivity   # start aplikacji
adb logcat --pid=$(adb shell pidof -s pl.bobrnikuj.tv.debug)               # logi aplikacji
adb shell df -h /data           # wolne miejsce na urządzeniu
adb shell pm list packages | findstr bobrnikuj                              # czy jest zainstalowana
adb uninstall pl.bobrnikuj.tv.debug                                         # odinstalowanie (kasuje też dane)
```

## Rozwiązywanie problemów

| Objaw | Rozwiązanie |
| --- | --- |
| `adb connect` się nie łączy | TV i komputer w tej samej sieci; włączone Network debugging; spróbuj ponownie po restarcie TV. |
| „INSTALL_FAILED_USER_RESTRICTED" | Zezwól na nieznane źródła dla Shella (patrz krok 3A) i powtórz. |
| „Download blocked" w aplikacji | Serwer chomikuj odmówił linku pobierania — kliknij ponownie (retry). |
| Pusta biblioteka | Konto musi mieć foldery `Filmy` / `Seriale` w katalogu głównym. |
| Brak okładek | Wpisz klucz TMDB w Ustawieniach i odśwież bibliotekę. |
| Znikają pobrane filmy | To retencja (domyślnie 7 dni) — zmień w Ustawieniach. |
| Sesja wygasła | Apka sama loguje ponownie zapamiętanymi danymi; przy problemie wyloguj i zaloguj się. |
