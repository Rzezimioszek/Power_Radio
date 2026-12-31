# Power Radio

Polskie radio internetowe na Androida: telefon, Google TV i Android Auto. Plan i etapy: [PLAN.md](PLAN.md).

## Moduły

| Moduł | Zawartość |
|---|---|
| `core:model` | `Station`, `Stream`, `Track` (czysty Kotlin) + parser tytułów ICY, polskie nazwy gatunków (`Genres`) |
| `core:data` | `StationRepository`: baza Room (katalog, ulubione, historia), synchronizacja listy kuratorowanej, klient Radio Browser |
| `core:player` | `PlaybackService` (Media3 `MediaLibraryService`), ponawianie i zapasowe adresy, metadane „teraz gra”, drzewo Android Auto (`StationLibrary`), wyłącznik czasowy (`SleepTimer`) |
| `core:ui` | motyw, `NowPlayingPane` (pełny ekran na telefonie / prawy panel na TV), `StationLogo` (Coil), `AmbientDisplay` (AOD) |
| `app` | `MainActivity` (telefon), `TvActivity` (Google TV), `PlayerViewModel`, `PlaybackConnection`, tryby ekranu (`screen/`) |

## Tryby ekranu

- **AOD** (`AmbientActivity`) — czarne tło, zegar, stacja i utwór w przygaszonej szarości, przesunięcie treści co minutę
  (ochrona przed wypaleniem), jasność 2%. Na telefonie zostaje też nad ekranem blokady.
- **Wyłącz ekran / Czarny ekran** — nic nie świeci. Telefon gaśnie potem sam po czasie systemowym (radio gra dalej);
  na TV obraz zostaje czarny, bo uśpienie telewizora zwykle wyłącza też dźwięk.
- **Po bezczynności** (Ustawienia ekranu) — gdy radio gra: AOD albo czarny ekran po 1–30 min. Domyślnie: TV — AOD po 5 min,
  telefon — wyłączone.
- **Wygaszacz ekranu** (`AmbientDreamService`) — ten sam widok co AOD jako systemowy wygaszacz „Power Radio – zegar i stacja”.
  Na Google TV, jeśli ustawienia nie pokazują wygaszaczy innych aplikacji:
  `adb shell settings put secure screensaver_components io.github.rzezimioszek.power_radio/io.github.rzezimioszek.powerradio.screen.AmbientDreamService`.

Klawisze multimediów i głośności działają w każdym trybie; kanał ± na pilocie przełącza stacje.

## Android Auto

Auto rysuje własny interfejs z drzewa przeglądania serwisu (`StationLibrary`):
**Ulubione**, **Polecane**, **Ostatnie** (siatki logotypów) i **Gatunki** (stacje kuratorowane i z Radio Browser; po dodaniu
zagranicznych krajów folder nazywa się **Kraje i gatunki**).
Działa wyszukiwanie i polecenia głosowe („włącz Trójkę w Power Radio” — pierwsze trafienie wyszukiwania;
samo „włącz Power Radio” — ostatnia stacja). Wybranie stacji z folderu ustawia cały folder jako kolejkę,
więc przyciski na kierownicy przełączają w jego obrębie. Obok sterowania: serce i wyłącznik czasowy.

Test drzewa tak, jak widzi je Auto (starszy `MediaBrowser`), na emulatorze:

```bash
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest
```

W samochodzie bez publikacji: Android Auto → ustawienia → 10× „Wersja” (tryb dewelopera) →
⋮ → Ustawienia dla deweloperów → **Nieznane źródła**. Na komputerze: Desktop Head Unit z SDK Managera
(Android Auto → „Uruchom serwer jednostki głównej”, `adb forward tcp:5277 tcp:5277`, `desktop-head-unit`).

## Wyłącznik czasowy

15 min – 1,5 godz. z przycisku w odtwarzaczu (telefon i TV). Odlicza serwis, więc działa przy zgaszonym
ekranie; ostatnie 30 s wycisza, potem pauza. Ręczna pauza odwołuje wyłącznik. W powiadomieniu i w aucie
przycisk wyłącznika przełącza kolejne warianty (15 → 30 → 45 → 60 → 90 → wyłączony).

## Sterowanie telewizorem z telefonu

Ikona telewizora w telefonie pokazuje urządzenia z otwartą aplikacją w tej samej sieci Wi-Fi. Pierwsze połączenie potwierdza
kod z ekranu TV. Własny protokół w sieci lokalnej (`app/.../remote/`), bez Google Cast i serwerów;
szczegóły i ograniczenia w [PLAN.md](PLAN.md).

## Budowanie

```bash
./gradlew assembleDebug testDebugUnitTest :core:model:test
```

Wymaga JDK 21 i Android SDK (ścieżka w `local.properties`).

Wydanie do Sklepu Play (podpisany AAB): [docs/play-store/README.md](docs/play-store/README.md)
— klucz tworzy `tools/utworz-klucz.sh`, pakiet do wysłania `tools/wydanie.sh`
(testy, lint, podpisany AAB w `release/`), stronę polityki prywatności `tools/polityka-html.py`.

## Stacje

- **Polecane** — lista kuratorowana [`stations/stations.json`](stations/stations.json). Ten sam plik jest
  wbudowany w aplikację (kopia offline) i — po ustawieniu `powerradio.stationsUrl` w `gradle.properties`
  na jego adres raw — pobierany zdalnie co 6 h (z ETag). Aplikacja przyjmuje plik tylko z wyższym `version`.
- **Odkrywaj** — polskie stacje (i z krajów dodanych przyciskiem „Kraje…”, do 1000 na kraj) z [radio-browser.info](https://www.radio-browser.info), odświeżane raz na dobę,
  bez duplikatów listy kuratorowanej.

### Dodawanie stacji do listy kuratorowanej

1. Dopisz wpis do `stations/stations.json` i **zwiększ `version`**.
2. Adresy w `streams` podawaj w kolejności preferencji — kolejne są zapasem przy awarii. Tylko HTTPS.
   Strumienie HLS oznacz `"format": "hls"`. Identyfikator nie może zaczynać się od `rb:`.
3. `logo` (opcjonalne) — obrazek po HTTPS, najlepiej kwadratowy, z domeny nadawcy.
4. Sprawdź: `python3 stations/check_streams.py` (to samo robi codziennie GitHub Actions i zakłada issue przy awarii).
