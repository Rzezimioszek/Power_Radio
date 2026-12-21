# Publikacja w Sklepie Google Play — krok po kroku

Power Radio **1.0.0** (versionCode 100), identyfikator **`io.github.rzezimioszek.powerradio`**
(nie można go zmienić po pierwszej publikacji).

## Co jest gotowe

| | |
|---|---|
| ✅ Wersja wydaniowa | buduje się z R8, sprawdzona na emulatorze (lista, odtwarzanie, AOD, widok TV, przyciski sesji) |
| ✅ Podpisywanie | `tools/utworz-klucz.sh` (klucz) + `tools/wydanie.sh` (testy, lint, AAB, kontrola podpisu, kopia w `release/`) |
| ✅ Teksty | [opis-w-sklepie.md](opis-w-sklepie.md) — nazwa, krótki i pełny opis, „Co nowego” |
| ✅ Formularze | [bezpieczenstwo-danych.md](bezpieczenstwo-danych.md) — bezpieczeństwo danych, usługa na pierwszym planie, ocena treści, grupa docelowa, Auto i TV, znaki towarowe |
| ✅ Grafiki | `grafiki/icon-512.png`, `grafiki/feature-1024x500.png`, zrzuty telefonu `01…04` (1080 × 2160), zrzuty TV `tv-01…02` (1920 × 1080); baner TV jest w aplikacji |
| ✅ Zdalna lista stacji | `powerradio.stationsUrl` w `gradle.properties` wskazuje na `stations/stations.json` w repozytorium GitHub |
| ⬜ Polityka prywatności | treść gotowa, **brak danych wydawcy** → krok 1 |
| ⬜ Repozytorium i strona | → krok 2 |
| ⬜ Klucz, konto, Konsola | → kroki 3–9 (wymagają Ciebie: hasła, logowanie, opłaty, zgody) |

---

## Krok 1. Polityka prywatności

1. W [polityka-prywatnosci.md](polityka-prywatnosci.md) wpisz wydawcę i e-mail (miejsca „uzupełnij”;
   te same dane co w polityce GK2) i datę „Obowiązuje od” = dzień publikacji.
2. Wygeneruj stronę:

   ```bash
   python3 tools/polityka-html.py
   ```

   Powstaje `docs/polityka-prywatnosci.html`.

## Krok 2. Publiczne repozytorium na GitHubie

Potrzebne do dwóch rzeczy: strony z polityką (GitHub Pages) i zdalnej listy stacji
(aplikacja pobiera `stations/stations.json` — zmiany stacji bez nowego wydania).

1. Na github.com utwórz **publiczne** repozytorium **`Power_Radio`** (bez README — pliki są lokalnie).
   Inna nazwa → popraw `powerradio.stationsUrl` w `gradle.properties` **przed** krokiem 4.
2. Wyślij projekt (klucze i `local.properties` są w `.gitignore`):

   ```bash
   git add -A
   git commit -m "Power Radio 1.0.0"
   git branch -M main
   git remote add origin https://github.com/Rzezimioszek/Power_Radio.git
   git push -u origin main
   ```

3. Repozytorium → Settings → **Pages** → Source: *Deploy from a branch*, gałąź **main**, katalog **/docs** → Save.
4. Po minucie sprawdź w przeglądarce:
   - `https://rzezimioszek.github.io/Power_Radio/polityka-prywatnosci.html` — ten adres wpiszesz w Konsoli,
   - `https://raw.githubusercontent.com/Rzezimioszek/Power_Radio/main/stations/stations.json` — lista stacji.
5. Workflow `.github/workflows/stations.yml` będzie codziennie sprawdzał strumienie i zakładał issue przy awarii.

## Krok 3. Klucz przesyłania (jednorazowo)

```bash
./tools/utworz-klucz.sh
```

Skrypt pyta o nazwę wydawcy i hasło (niewidoczne), tworzy `~/klucze/powerradio-upload.jks`
i `keystore.properties`. **Zrób kopię** pliku klucza na nośnik zewnętrzny i zapisz hasło w menedżerze haseł.
(Przy podpisywaniu przez Google Play utratę klucza przesyłania da się naprawić wnioskiem o reset, ale trwa to kilka dni).

## Krok 4. Pakiet do wysłania

```bash
./tools/wydanie.sh
```

Uruchamia testy i lint, buduje `app-release.aab`, sprawdza podpis i odkłada kopię
`release/PowerRadio-1.0.0-100.aab`. Ten plik przesyłasz do Konsoli.

Polecane przed wysłaniem (sprawdza drzewo Android Auto i wyłącznik czasowy na emulatorze):

```bash
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest
```

## Krok 5. Aplikacja w Konsoli Play

Konto deweloperskie to samo co dla GK2 (bez nowej opłaty). <https://play.google.com/console>
→ **Utwórz aplikację**:

- nazwa: `Power Radio – polskie radio`
- język domyślny: **polski (pl-PL)**
- aplikacja / **bezpłatna**
- zaakceptuj deklaracje (zasady programu, przepisy eksportowe USA)

## Krok 6. Zawartość aplikacji (Panel → „Skonfiguruj aplikację”)

| Sekcja | Co wpisać |
|---|---|
| Polityka prywatności | `https://rzezimioszek.github.io/Power_Radio/polityka-prywatnosci.html` |
| Dostęp do aplikacji | Wszystkie funkcje dostępne bez ograniczeń |
| Reklamy | Nie zawiera reklam |
| Ocena treści | kwestionariusz wg [bezpieczenstwo-danych.md](bezpieczenstwo-danych.md#ocena-treści-kwestionariusz-iarc) |
| Grupa docelowa | 13+ lub 18+ (tamże) |
| Bezpieczeństwo danych | wg [bezpieczenstwo-danych.md](bezpieczenstwo-danych.md#bezpieczeństwo-danych-data-safety) |
| Uprawnienia usług na pierwszym planie | **Odtwarzanie multimediów** + opis (tamże); jeśli Konsola poprosi o film — nagraj ekran telefonu (włączenie stacji → zgaszenie ekranu → sterowanie z powiadomienia) i wstaw link do niepublicznego filmu w YouTube |
| Aplikacja rządowa / finansowa / zdrowotna | Nie |
| Identyfikator wyświetlania reklam | Nie używa |

## Krok 7. Strona w sklepie (Rozwój → „Główna strona aplikacji”)

- **Nazwa, krótki opis, pełny opis** — skopiuj z [opis-w-sklepie.md](opis-w-sklepie.md).
- **Ikona**: `grafiki/icon-512.png`, **grafika**: `grafiki/feature-1024x500.png`.
- **Zrzuty telefonu**: `grafiki/zrzuty/01-lista.png` … `04-aod.png` (w tej kolejności).
- **Kategoria**: Muzyka i dźwięk; e-mail kontaktowy (widoczny publicznie).

## Krok 8. Google TV i Android Auto

Ustawienia → **Ustawienia zaawansowane → Formaty**:

- **Android TV**: dodaj, zaakceptuj warunki; na stronie sklepu w zakładce TV prześlij `zrzuty/tv-01.png`,
  `tv-02.png` (baner jest w aplikacji). Recenzja TV jest osobna i bywa dłuższa.
- **Android Auto**: dodaj, zaakceptuj warunki. Recenzja sprawdza bezpieczeństwo kierowcy — aplikacja nie
  ma w aucie własnego UI, więc wymagania spełnia.

## Krok 9. Testy i produkcja

1. **Testowanie → Testy wewnętrzne** → lista testerów (Twój Gmail) → **Utwórz wersję** →
   zaakceptuj **Podpisywanie aplikacji przez Google Play** → prześlij `release/PowerRadio-1.0.0-100.aab` →
   „Co nowego” z [opis-w-sklepie.md](opis-w-sklepie.md) → Zapisz → Sprawdź → **Wdróż**.
   Zainstaluj ze sklepu przez link dla testerów (telefon i Chromecast) — to pierwsza wersja podpisana przez Google.
2. Przejrzyj **Raport przed opublikowaniem** (zwykle po godzinie).
3. **Test zamknięty** (konta osobiste założone po 11.2023 — obowiązuje dla każdej nowej aplikacji):
   min. **12 testerów** przez **14 dni** bez przerwy (mogą to być ci sami, co przy GK2).
   Potem Panel → **Poproś o dostęp do wersji produkcyjnej**.
4. **Produkcja → Utwórz wersję → Dodaj z biblioteki** (ten sam AAB) → kraje: Polska (lub wszystkie) →
   **Wyślij do sprawdzenia**.

---

## Po publikacji

- **Nowe/zmienione stacje** — edytuj `stations/stations.json`, zwiększ `version`, `python3 stations/check_streams.py`,
  commit i push. Aplikacje pobiorą listę w ciągu ~6 h, bez nowego wydania.
- **Nowe wydanie** — zwiększ `versionCode` (np. 101) i `versionName` w `app/build.gradle.kts`, uzupełnij
  „Co nowego”, `./tools/wydanie.sh`, w Konsoli nowa wersja na ścieżce testów, potem produkcja.
- **Zgłoszenie nadawcy** (logotyp, strumień) — usuń stację lub logo z `stations.json` (punkt wyżej).

## Lista kontrolna

- [ ] polityka uzupełniona, `polityka-prywatnosci.html` wygenerowana
- [ ] repozytorium publiczne, Pages działa, `stations.json` dostępny pod adresem raw
- [ ] klucz utworzony, kopia zapasowa klucza i hasła
- [ ] `./tools/wydanie.sh` bez błędów
- [ ] Konsola: zawartość aplikacji, strona sklepu, formaty TV i Auto
- [ ] test wewnętrzny zainstalowany na telefonie i TV
- [ ] test zamknięty 12 × 14 dni → dostęp do produkcji → produkcja
