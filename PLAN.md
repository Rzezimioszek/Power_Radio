# Power Radio – plan aplikacji

Aplikacja Android do słuchania polskich stacji radiowych dostępnych w internecie (Radio 357, RMF FM, Eska, Polskie Radio, Zet, TOK FM i inne).
Działa na **telefonie**, **Android TV / Google TV** i w **Android Auto**. Główne funkcje to **tryb Always-On Display (AOD)** oraz **odtwarzanie przy wyłączonym ekranie**.

---

## 1. Stos technologiczny

| Obszar | Wybór | Uzasadnienie |
|---|---|---|
| Język | Kotlin | standard na Androida |
| UI telefon | Jetpack Compose + Material 3 | nowoczesny, wspólny kod z TV |
| UI TV | Compose for TV (`androidx.tv:tv-material`) | obsługa fokusu i pilota (D-pad) |
| Odtwarzanie | **Media3**: ExoPlayer + `MediaLibraryService` + `MediaSession` | jedno źródło prawdy dla telefonu, TV, Auto, Bluetooth, ekranu blokady i powiadomienia |
| Formaty | MP3/AAC (Icecast/Shoutcast), HLS (`media3-exoplayer-hls`) | tak nadaje większość polskich stacji |
| Metadane „teraz gra” | ICY metadata (ExoPlayer `IcyInfo`) + opcjonalnie API nadawców | tytuł i wykonawca w UI, w Auto i na ekranie blokady |
| DI | Hilt | |
| Sieć | Ktor Client lub Retrofit + kotlinx.serialization | |
| Baza lokalna | Room (stacje, ulubione, historia) | działa offline, szybki start |
| Ustawienia | DataStore | |
| Obrazy | Coil 3 | logotypy stacji |
| Min SDK | 26 (Android 8.0) | target: najnowszy SDK |

### Struktura modułów (Gradle)

```
Power_Radio/
├── app/                 # jedna aplikacja (APK/AAB) dla telefonu i TV
│   ├── mobile/          # ekrany telefonu
│   └── tv/              # ekrany TV (osobna Activity z LEANBACK_LAUNCHER)
├── core/
│   ├── model/           # Station, NowPlaying, Genre...
│   ├── data/            # repozytorium stacji: Room + źródła zdalne
│   ├── player/          # PlaybackService (MediaLibraryService), drzewo przeglądania
│   ├── ui/              # wspólne komponenty Compose: NowPlayingPane, StationRow, AOD
│   └── aod/             # tryb Always-On / ekran wygaszony, DreamService
└── stations/            # stations.json (lista kuratorowana), skrypty walidujące URL-e
```

**Jeden APK** dla telefonu i TV: w manifeście `android.software.leanback` i `android.hardware.touchscreen` z `required="false"`. Activity `TvMainActivity` ma `LEANBACK_LAUNCHER` i baner TV. Android Auto nie wymaga osobnej aplikacji, bo korzysta z `MediaLibraryService`.

---

## 2. Architektura odtwarzania (serce aplikacji)

```
 UI telefonu ─┐
 UI TV ───────┼──► MediaController ──► PlaybackService (MediaLibraryService, foreground)
 Android Auto ┘                          ├── ExoPlayer (audio focus, WAKE_MODE_NETWORK)
                                         ├── MediaSession (powiadomienie, ekran blokady, BT)
                                         └── Library tree: Ulubione / Popularne / Gatunki / Miasta / Szukaj
```

- `PlaybackService` działa jako **foreground service** (`foregroundServiceType="mediaPlayback"`), więc gra dalej po wyłączeniu ekranu, zablokowaniu telefonu czy przejściu do innej aplikacji.
- `setWakeMode(C.WAKE_MODE_NETWORK)` trzyma CPU i Wi-Fi przy wyłączonym ekranie.
- `setHandleAudioBecomingNoisy(true)` zatrzymuje odtwarzanie po odłączeniu słuchawek.
- **Automatyczne wznawianie po zerwaniu strumienia**: przy błędzie sieci ponawiamy z rosnącym odstępem (backoff), a każda stacja może mieć kilka zapasowych URL-i (`streams[]`).
- Prefetch metadanych i logotypów, żeby Auto i TV od razu miały okładki.
- Opcjonalnie: wyłącznik czasowy (sleep timer) i budzik radiowy.

---

## 3. Android Auto

- Wystarczy `MediaLibraryService` oraz w manifeście `com.google.android.gms.car.application` z `automotive_app_desc.xml` (`<uses name="media"/>`).
- Android Auto **nie pozwala na własne UI**. Aplikacja dostarcza drzewo przeglądania, a Auto rysuje je szablonami:
  - `Ulubione` (lista, pierwsza zakładka)
  - `Popularne`
  - `Gatunki` → (Rock, Pop, Dance, Informacje, Talk, Klasyczna…)
  - `Regionalne` → (miasta / województwa)
- Wyszukiwanie głosowe: obsługa `onSearch` / `onAddMediaItems` („Hej Google, włącz Radio 357 w Power Radio”).
- Ograniczenia Auto: maksymalnie około 4 zakładek na najwyższym poziomie, krótkie listy, siatka dla logotypów (`CONTENT_STYLE_GRID`).
- Testy: **Desktop Head Unit (DHU)** z Android SDK.
- (Na później) Android Automotive OS: ten sam serwis i osobny wariant manifestu.

---

## 4. Tryb Always-On Display i wyłączony ekran

Rozróżniamy trzy tryby:

### 4.1 „AOD” – ekran przyciemniony z minimalnymi informacjami
Pełnoekranowa Activity/Composable:
- czarne tło `#000000` (na OLED piksele są wtedy wyłączone, więc pobór prądu jest minimalny),
- duży zegar, nazwa stacji, tytuł utworu, opcjonalnie mały, przygaszony logotyp,
- `FLAG_KEEP_SCREEN_ON` i `window.attributes.screenBrightness = 0.01f` (bardzo niska jasność tylko dla tej Activity),
- **ochrona przed wypaleniem**: co około 60 s treść przesuwa się o kilka pikseli (pixel shifting), kolor tekstu to przygaszona szarość,
- tryb immersyjny (ukryte paski systemowe),
- dotyk lub dowolny klawisz pilota wraca do pełnego UI,
- opcjonalnie: wejście w AOD automatycznie po X sekundach bezczynności podczas odtwarzania lub po podłączeniu ładowarki.

Dodatkowo implementujemy **`DreamService` (wygaszacz ekranu)** z tym samym widokiem. Na TV i na telefonie podczas ładowania system może sam go uruchamiać, a użytkownik wybiera „Power Radio” jako wygaszacz.

### 4.2 Telefon – całkowicie wyłączony ekran
- To naturalnie wspiera foreground service: przycisk „Wyłącz ekran” w aplikacji. Zwykła aplikacja nie może sama zgasić ekranu (wymagałoby to uprawnień administratora urządzenia lub usługi dostępności, czego nie robimy). Dlatego:
  - opcja A (domyślna): przycisk przenosi do AOD z jasnością 0 i czarnym ekranem, a dalej użytkownik blokuje telefon przyciskiem zasilania i radio gra,
  - opcja B (opcjonalna, za zgodą): `AccessibilityService.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)` (API 28+), czyli prawdziwe zablokowanie i wygaszenie ekranu jednym kliknięciem.
- Sterowanie przy zgaszonym ekranie: powiadomienie multimedialne, ekran blokady, przyciski słuchawek/BT.
- Prośba o wyłączenie optymalizacji baterii (tylko z wyjaśnieniem; niektórzy producenci, np. Xiaomi czy Huawei, agresywnie zabijają serwisy).

### 4.3 TV – „tylko dźwięk” (ekran wyłączony)
Na Android TV to najtrudniejsza część, bo zachowanie zależy od producenta:
- **Tryb „czarny ekran”** (działa wszędzie): pełnoekranowy czarny widok bez żadnych elementów, `FLAG_KEEP_SCREEN_ON`. Na telewizorach OLED to praktycznie wyłączony ekran.
- **Wyłączenie podświetlenia**: wiele telewizorów (Sony, TCL, Philips, Hisense) ma systemową funkcję „Wyłącz obraz / Picture off / Tylko dźwięk”. Spróbujemy wywołać ją intentem do ustawień producenta, jeśli jest dostępny, a w przeciwnym razie pokażemy instrukcję.
- Standby telewizora zwykle usypia system i zatrzymuje dźwięk. Foreground service z `mediaPlayback` na części urządzeń gra dalej po wygaszeniu, ale **nie jest to gwarantowane** i wymaga testów na konkretnych modelach.
- Przyciski pilota (Play/Pause, kanał ±) działają przez `MediaSession` także w trybie czarnego ekranu, a kanał ± przełącza stację.

---

## 5. UI

### 5.1 Telefon
```
┌──────────────────────────┐        ┌──────────────────────────┐
│ Power Radio      🔍  ⚙   │        │  ⌄                    ⋮  │
│ [Ulubione][Wszystkie][…] │        │                          │
│ ┌──┐ Radio 357           │  tap   │        ┌────────┐        │
│ └──┘ Rock / Talk     ♥   │ ─────► │        │  LOGO  │        │
│ ┌──┐ RMF FM              │        │        └────────┘        │
│ └──┘ Pop             ♡   │        │   Radio 357              │
│ ┌──┐ Eska                │        │   Artysta – Tytuł        │
│ └──┘ Dance           ♡   │        │                          │
│ …                        │        │   ◄◄     ▶ / ❚❚     ►►   │
├──────────────────────────┤        │   ♥   ⏲ sleep   🌙 AOD   │
│ ▶ Radio 357 · Artysta…   │ mini   │   ⏻ Wyłącz ekran         │
└──────────────────────────┘ player └──────────────────────────┘
```
- Lista stacji: zakładki Ulubione, Wszystkie, Gatunki i Regionalne oraz wyszukiwarka.
- Mini-player na dole, a po kliknięciu pełny ekran odtwarzania.
- ◄◄ / ►► przełączają poprzednią i następną stację z bieżącej listy.

### 5.2 TV – lista po lewej, odtwarzanie po prawej
```
┌───────────────────────────┬────────────────────────────────────────────┐
│  POWER RADIO              │                                            │
│  [Ulubione] [Wszystkie]   │               ┌────────────┐               │
│  ───────────────────────  │               │    LOGO    │               │
│  ▸ Radio 357        ♥     │               └────────────┘               │
│    RMF FM                 │                 Radio 357                  │
│    Eska                   │             Artysta – Tytuł                │
│    Radio ZET              │                                            │
│    Polskie Radio Trójka   │          ◄◄       ▶ / ❚❚       ►►          │
│    TOK FM                 │                                            │
│    Antyradio              │      ♥ Ulubione   🌙 AOD   ⏻ Czarny ekran   │
│    …                      │                                            │
└───────────────────────────┴────────────────────────────────────────────┘
        ~35% szerokości                       ~65% szerokości
```
- Prawy panel to **ten sam komponent `NowPlayingPane`**, co pełny ekran odtwarzania na telefonie (wspólny moduł `core/ui`), tylko w innym układzie.
- Nawigacja pilotem: fokus na liście, OK uruchamia stację, strzałka w prawo przenosi fokus do przycisków odtwarzania.
- Fokus na stacji pokazuje podgląd w prawym panelu (bez uruchamiania), a OK ją odtwarza.
- Wejście w AOD lub czarny ekran po N minutach bez interakcji pilotem.
- Tło prawego panelu: rozmyty, przyciemniony kolor z palety logotypu (Palette API).

### 5.3 Responsywność
Ten sam układ dwupanelowy na **tabletach i składanych telefonach** w poziomie (`WindowSizeClass.Expanded`). Za darmo dostajemy wtedy widok „jak na TV”.

---

## 6. Skąd brać stacje dla Polski

Proponuję **model hybrydowy**: własna, kuratorowana lista jako źródło główne plus katalog społecznościowy jako uzupełnienie.

### 6.1 Źródło główne: własny `stations.json` (kuratorowany)
Najważniejsze stacje (~50–150) z ręcznie zweryfikowanymi URL-ami strumieni:

```json
{
  "version": 12,
  "updated": "2026-12-19",
  "stations": [
    {
      "id": "radio357",
      "name": "Radio 357",
      "group": "Niezależne",
      "genres": ["rock", "talk"],
      "region": "PL",
      "logo": "https://…/logos/radio357.png",
      "homepage": "https://radio357.pl",
      "streams": [
        { "url": "https://…/radio357.aac", "codec": "AAC", "bitrate": 128 },
        { "url": "https://…/radio357.mp3", "codec": "MP3", "bitrate": 128 }
      ],
      "metadata": { "type": "icy" }
    }
  ]
}
```

- Plik leży w repozytorium (np. GitHub, osobne repo `power-radio-stations`), a aplikacja pobiera go z raw/CDN z `ETag` i ma **kopię wbudowaną w assets** jako fallback offline.
- Aktualizacja listy **nie wymaga wydania nowej wersji aplikacji**.
- **Skrypt CI** (GitHub Actions, raz dziennie) sprawdza każdy URL (HTTP status, `Content-Type`, nagłówki `icy-*`) i otwiera issue, gdy strumień przestaje działać.
- Pole `streams[]` z kilkoma adresami pozwala na automatyczny fallback (AAC, potem MP3, potem inny serwer).

Startowa lista (do zebrania i weryfikacji URL-i):
- **Niezależne**: Radio 357, Radio Nowy Świat, Radio Kampus
- **RMF (Grupa RMF)**: RMF FM, RMF MAXX, RMF Classic, plus kilkadziesiąt kanałów tematycznych RMF ON
- **Eurozet**: Radio ZET, Antyradio, Meloradio, Radio ZET Chilli, Radio ZET Gold
- **Time S.A. / ZPR Media**: Eska (ogólnopolska i lokalne), Eska Rock, VOX FM, Radio Plus, Eska2
- **Agora**: TOK FM, Złote Przeboje, Rock Radio, Radio Pogoda
- **Polskie Radio**: Jedynka, Dwójka, Trójka, Czwórka, PR24, Polskie Radio Kierowców, rozgłośnie regionalne
- **Inne**: Radio Maryja, Chillizet, Open.fm (kanały tematyczne), Radio Wawa, Radio Kolor

### 6.2 Źródło uzupełniające: Radio Browser API (darmowe, otwarte)
[radio-browser.info](https://www.radio-browser.info) to społecznościowa baza z kilkoma tysiącami polskich stacji, z której korzysta wiele aplikacji open source.
- Lista serwerów: zapytanie DNS `all.api.radio-browser.info` i losowy wybór serwera (tak zaleca dokumentacja).
- Polskie stacje: `GET /json/stations/bycountrycodeexact/PL?hidebroken=true&order=clickcount&reverse=true`
- Wyszukiwanie: `GET /json/stations/search?name=…&countrycode=PL`
- Wymagany sensowny `User-Agent` (np. `PowerRadio/1.0`). Przy odtworzeniu stacji wysyłamy `GET /json/url/{stationuuid}` (licznik kliknięć, dobra praktyka).
- Dane bywają nieaktualne lub zduplikowane, dlatego w UI jest to sekcja **„Odkrywaj / Wszystkie”**, a nie lista główna. Deduplikacja z listą kuratorowaną odbywa się po domenie strumienia i nazwie.

### 6.3 API nadawców (opcjonalnie, dla lepszych metadanych)
Część nadawców ma publiczne (nieoficjalne) endpointy JSON z listą kanałów i informacją „teraz gra”: np. RMF ON udostępnia listę stacji i playlisty, Polskie Radio ma własne API ramówki, a Open.fm i Eska mają endpointy w swoich odtwarzaczach webowych.
- Są **nieudokumentowane i mogą się zmienić**, więc tylko jako adaptery „best effort” za interfejsem `NowPlayingProvider`, z fallbackiem do ICY.
- Wykorzystanie: okładki albumów, nazwa audycji i prowadzącego (np. ramówka 357 czy Trójki).

### 6.4 Kwestie prawne
- Do użytku prywatnego publiczne strumienie są w porządku.
- Przy publikacji w Google Play: **logotypy to znaki towarowe**, a niektórzy nadawcy (np. RMF) w regulaminach ograniczają odtwarzanie poza własnymi playerami. Bezpieczniej jest używać logotypów z Radio Browser (`favicon`) lub zapytać nadawców, a nie wbudowywać ich w APK. Nazwa „Power Radio” nie może sugerować powiązania z nadawcami.

---

## 7. Model danych (Room)

```kotlin
data class Station(
    val id: String,              // "radio357" lub "rb:<uuid>"
    val name: String,
    val source: Source,          // CURATED | RADIO_BROWSER | USER
    val genres: List<String>,
    val region: String?,
    val logoUrl: String?,
    val streams: List<StreamUrl>,
    val isFavorite: Boolean,
    val favoriteOrder: Int?,
    val lastPlayedAt: Instant?
)
```
Do tego możliwość **dodania własnej stacji** z URL-em (`source = USER`).

---

## 8. Etapy realizacji

| Etap | Zakres | Efekt |
|---|---|---|
| ✅ **0. Szkielet** | projekt Gradle, moduły, Hilt, Compose, CI build | aplikacja się buduje |
| ✅ **1. Odtwarzacz** | `PlaybackService` z Media3, 5 stacji na sztywno, powiadomienie, gra przy zgaszonym ekranie | MVP audio |
| ✅ **2. Dane** | `stations.json` (kuratorowany) + Room + Radio Browser, ulubione, wyszukiwanie | pełna lista PL |
| ✅ **3. UI telefonu** | lista, mini-player, pełny ekran odtwarzania, metadane ICY | gotowe na telefon |
| ✅ **4. Android Auto** | drzewo przeglądania, wyszukiwanie głosowe, testy (MediaBrowser na emulatorze; DHU/auto — do zrobienia) | działa w aucie |
| ✅ **5. UI TV** | `TvMainActivity`, układ lista/odtwarzacz, fokus, baner, pilot | gotowe na TV |
| ✅ **6. AOD i wyłączony ekran** | tryb AOD, pixel shifting, `DreamService`, czarny ekran TV, opcjonalnie blokada przez Accessibility | kluczowy feature |
| 🟡 **7. Szlif** | ✅ sleep timer, ✅ polskie gatunki, ✅ podpisywanie i materiały do Sklepu Play; ⬜ budzik, motywy, widżet ekranu głównego, testy na różnych TV | wersja 1.0 |
| ✅ **1.1** | wybór krajów w „Odkrywaj” (telefon, TV, Auto), 19 regionalnych stacji Eska | stacje zagraniczne |
| ✅ **1.2** | poprawki z opinii — lista niżej | opinie użytkowników |

### Wersja 1.2 — z komentarzy użytkowników

| Stan | Co | Kto prosił |
|---|---|---|
| ✅ | Automatyczny start ostatniej stacji po połączeniu wybranego urządzenia Bluetooth (sprawdzone na Pixelu z głośnikiem Bluetooth; w aucie jeszcze nie) | Piotr Stokłosa, Tomasz Mika |
| ✅ | Okładki utworów (iTunes Search API) w odtwarzaczu, powiadomieniu i Android Auto; wyłączane w ustawieniach albo przez „Logo stacji” w menu wizualizacji, działa od razu | Paw Man, Tomasz Mika |
| ✅ | Własna kolejność ulubionych (przeciąganie, na TV strzałki) i układanie A–Z | Jacek Majewski |
| ✅ | Losowa stacja z bieżącej listy | Maria Kawalec |
| ✅ | Wyłącznik czasowy — jest od 1.0 | Maria Kawalec |
| ✅ | Stacje: Eska Łódź, Eska Trójmiasto, Eska2 Łódź, Radio Szczecin Extra, Red7, Radio Manhattan, Studenckie Radio Żak (lista w wersji 4) | Wojciech Zawadzki, Tomasz Mika, Radio Red7.pl, Artur Pobutkiewicz i inni |
| ✅ | Stacja: Radio Life4Club (lista w wersji 5) | wiadomość od Life4Club |
| ✅ | Equalizer 10-pasmowy: 8 gotowych ustawień, suwaki (telefon), przedwzmocnienie z ogranicznikiem, osobne ustawienie dla stacji; na TV tylko gotowe ustawienia | użytkownik |
| ✅ | Wizualizacje: słupki i fala w miejscu okładki, 6 efektów na pełnym ekranie (kod gotowy; na Pixelu sprawdzone: 60–120 kl./s; zgranie z dźwiękiem przez Bluetooth OK; na Chromecaście HD sprawdził użytkownik) | użytkownik |
| ✅ | Sterowanie telewizorem z telefonu (jak Spotify Connect): stacje, pauza, głośność, wyłącznik, korektor, wizualizacje, AOD i czarny ekran (sprawdzone na emulatorze: dwie kopie aplikacji na dwóch ekranach; na Pixelu z Chromecastem HD sprawdził użytkownik 31.12.2026) | użytkownik |
| ⬜ | Zdjęcie wykonawcy, gdy nie ma okładki (katalog Apple go nie udostępnia — potrzebne inne źródło) | Paw Man |
| ✅ | Android Auto i powiadomienie: „wykonawca – utwór” pod nazwą stacji; po przerwie dłuższej niż 30 s (także rozmowa albo wyjście z auta) stacja łączy się od nowa zamiast grać ze starego bufora (sprawdzone na emulatorze i przez użytkownika) | użytkownik |
| ⬜ | Android Auto: sprawdzić w aucie otwieranie menu z karty odtwarzania i uwagi z testów | użytkownik, Bobowa_2026 |
| ⬜ | Regionalne VOX FM | Bobowa_2026 |

Adresy regionalnych Esek potwierdza strona miasta (`streamId` w źródle `https://<miasto>.eska.pl`). Eska2 Łódź (1100)
wynika z numeracji nadawcy (1xxx = Eska2, 2xxx = Eska w tym samym mieście), bez potwierdzenia na stronie.

Dźwięk do korektora i wizualizacji pochodzi z toru ExoPlayera (`SoundProcessor`), nie z systemowych `Equalizer`
i `Visualizer`: korektor brzmi tak samo na każdym urządzeniu, a wizualizacja nie wymaga zgody na mikrofon. Efekty są
własne (OpenGL ES 2), bez kodu i presetów z MilkDropa/projectM. Nic nie błyska całym ekranem w rytm muzyki.

Sterowanie z telefonu to własny protokół w sieci domowej (`app/.../remote/`), bez Google Cast i bez serwerów. TV ogłasza się
przez NSD (`_powerradio._tcp`, port 47357, a gdy zajęty — losowy) i przyjmuje ramki JSON po TCP. Pierwsze połączenie potwierdza
6-cyfrowy kod z ekranu TV (ECDH P-256; 3 błędne próby blokują parowanie na minutę), kolejne — zapisany klucz (HMAC).
Ograniczenia: polecenia nie są szyfrowane, więc ktoś w tej samej sieci może podejrzeć, co gra; aktywny podsłuch w chwili
parowania mógłby odgadnąć kod; telefon nie włączy zamkniętej aplikacji ani wyłączonego TV (serwer działa, gdy aplikację
widać lub gra, i 10 minut potem); wizualizacje i AOD wymagają aplikacji na ekranie TV. Połączenie zamyka się minutę po
schowaniu aplikacji w telefonie — TV gra dalej.

`targetSdk` jest obniżony z 37 do 36: przy 37 Android 17 wycisza dźwięk uruchomiony z tła, więc start po Bluetooth
byłby niemy. Od 37 sterowanie telewizorem wymagałoby też zgody na dostęp do sieci lokalnej. Zanim Sklep Play zacznie wymagać 37, trzeba znaleźć inną drogę (np. Companion Device Manager).

---

## 9. Ryzyka i otwarte pytania

1. **Wygaszanie ekranu TV** zależy od producenta i trzeba je przetestować na Twoim telewizorze (jaki model lub system: Google TV, Android TV, Fire TV?).
2. **Stabilność URL-i**: nadawcy zmieniają adresy strumieni (szczególnie RMF i Time S.A.). Odpowiedzią są codzienny skrypt CI i fallbacki.
3. **Optymalizacja baterii** u producentów telefonów (dontkillmyapp.com) wymaga ekranu z instrukcją.
4. Czy aplikacja ma trafić do **Google Play**, czy jest do użytku prywatnego? To wpływa na logotypy, API nadawców, AccessibilityService (Play wymaga uzasadnienia) i wymagania Android Auto (przegląd jakości).
5. Czy potrzebny jest **Chromecast** (wysyłanie strumienia na głośniki)? Łatwo go dodać przez Media3 Cast.
