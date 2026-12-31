# Odpowiedzi do formularzy w Konsoli Play

Stan dla wersji 1.2.0. Przy zmianie funkcji (np. dodaniu analityki) odpowiedzi trzeba zaktualizować.

## Bezpieczeństwo danych (Data safety)

| Pytanie | Odpowiedź |
|---|---|
| Czy aplikacja zbiera lub udostępnia wymagane typy danych użytkownika? | **Nie** |
| Czy wszystkie dane są szyfrowane podczas przesyłania? | **Nie** — część strumieni radiowych jest dostępna tylko po HTTP (zapytania aplikacji: HTTPS) |
| Czy użytkownik może poprosić o usunięcie danych? | Nie dotyczy (dane nie są zbierane) |

Uzasadnienie „Nie”: ulubione, historia i ustawienia zostają na urządzeniu (dane przetwarzane
wyłącznie na urządzeniu nie są według zasad Google „zbierane”). Do serwerów nadawców i radio-browser.info
trafiają tylko żądania treści (strumień, lista stacji, identyfikator stacji do licznika popularności) —
bez identyfikatorów użytkownika i urządzenia. Do katalogu Apple trafia wykonawca i tytuł granego utworu
(okładki; można je wyłączyć), także bez identyfikatorów. Adresy wybranych urządzeń Bluetooth zostają
na urządzeniu. Sterowanie telewizorem działa bezpośrednio między urządzeniami użytkownika w sieci domowej, po sparowaniu kodem;
wydawca ani żaden serwer nic nie otrzymuje. Zapytanie głosowe z Asystenta służy wyłącznie
do wyszukania stacji na urządzeniu.

Pytanie o szyfrowanie: zaznaczenie „Tak” byłoby nieprawdziwe, dopóki aplikacja odtwarza strumienie HTTP.
Jeśli lista kuratorowana i katalog zostaną ograniczone do HTTPS (`network_security_config.xml`),
odpowiedź można zmienić na „Tak”.

## Uprawnienia

- `INTERNET` — strumienie i lista stacji.
- `WAKE_LOCK`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` — odtwarzanie przy zgaszonym ekranie.
  W Konsoli (Zawartość aplikacji → **Uprawnienia usług działających na pierwszym planie**) wybierz
  typ **Odtwarzanie multimediów**: „Słuchanie radia internetowego, które użytkownik uruchamia sam;
  odtwarzanie trwa przy zgaszonym ekranie i jest sterowane z powiadomienia”. Konsola może poprosić
  o link do krótkiego filmu (np. nagranie ekranu w YouTube jako niepubliczne): włączenie stacji,
  zgaszenie ekranu, sterowanie z powiadomienia.
- Sterowanie telewizorem z telefonu (sieć lokalna) korzysta z samego `INTERNET`; przy `targetSdk` 37 dojdzie zgoda na sieć lokalną.
- `BLUETOOTH_CONNECT` („Urządzenia w pobliżu”) — tylko dla opcjonalnego startu po połączeniu Bluetooth;
  prośba o zgodę pojawia się dopiero w tym oknie ustawień.
- Brak lokalizacji, kontaktów, mikrofonu, pamięci i powiadomień (powiadomienie multimedialne
  nie wymaga zgody `POST_NOTIFICATIONS`).

## Ocena treści (kwestionariusz IARC)

Kategoria: **Muzyka / audio — aplikacja odtwarzająca treści stron trzecich (radio)**.

- Przemoc, seks, substancje, hazard w samej aplikacji: **nie**.
- Treści audio pochodzą od nadawców radiowych na żywo; aplikacja ich nie tworzy ani nie filtruje.
  Na pytanie o **niekontrolowany dostęp do treści z internetu / treści stron trzecich** odpowiedz
  zgodnie z prawdą: **tak** (strumienie radiowe). W praktyce daje to zwykle ocenę **PEGI 12 / Nastolatki**
  (audycje mogą zawierać wulgaryzmy w piosenkach). Ocenę ustala kwestionariusz — nie zaniżaj odpowiedzi.
- Interakcja użytkowników, udostępnianie lokalizacji, zakupy cyfrowe: **nie**.

## Grupa docelowa

Wiek: **13 lat i więcej** (najbezpieczniej **18+**, jeśli nie chcesz spełniać wymagań programu
„Rodzina”). Aplikacja nie jest projektowana z myślą o dzieciach.

## Pozostałe deklaracje

- Reklamy: **nie**
- Dostęp do aplikacji: **wszystkie funkcje dostępne bez logowania**
- Aplikacja informacyjna/rządowa: **nie**
- Identyfikator wyświetlania reklam (AD_ID): **nie używa**

## Znaki towarowe i logotypy — ryzyko odrzucenia

Zasady Google Play dotyczące własności intelektualnej i podszywania się mogą zostać zastosowane
do nazw i logotypów stacji. Ograniczenie ryzyka:

- opis zawiera zastrzeżenie o braku powiązania z nadawcami (jest w [opis-w-sklepie.md](opis-w-sklepie.md)),
- ikona i grafika promocyjna nie używają logotypów nadawców,
- logotypy nie są wbudowane w aplikację — pobiera je ona z oficjalnych stron nadawców,
- zrzuty ekranu pokazują logotypy tylko w liście stacji (jak każda aplikacja radiowa); jeśli
  recenzja je zakwestionuje, podmień zrzuty na wersje z inicjałami zamiast logotypów.

Niektórzy nadawcy (np. RMF) zastrzegają w regulaminach odtwarzanie tylko we własnych odtwarzaczach.
Jeśli nadawca zgłosi sprzeciw, stację usuwa się z `stations/stations.json` (bez nowego wydania aplikacji,
gdy skonfigurowany jest zdalny adres listy).

## Android Auto i Google TV

- **Android Auto**: Konsola → Ustawienia zaawansowane → **Formaty** → dodaj **Android Auto**
  i zaakceptuj warunki. Google sprawdza aplikacje multimedialne pod kątem rozpraszania kierowcy
  (aplikacja nie pokazuje w aucie własnego UI — tylko drzewo przeglądania, więc wymagania spełnia).
- **Google TV / Android TV**: Formaty → dodaj **Android TV**; wymagane: baner 320×180 (jest w aplikacji),
  co najmniej jeden zrzut TV 1920×1080 (`grafiki/zrzuty/tv-*.png`). Recenzja TV sprawdza obsługę
  pilota (D-pad) i brak wymogu ekranu dotykowego (manifest: `touchscreen` nie jest wymagany).
