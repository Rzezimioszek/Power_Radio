# Polityka prywatności — Power Radio

Obowiązuje od: 31 grudnia 2026 r.

Aplikację Power Radio (dalej „aplikacja”) udostępnia Rzezimioszek
(dalej „wydawca”). Kontakt: lukasz.swiatek1996@gmail.com.

## Dane zapisywane w aplikacji

**Ulubione stacje, historia słuchania i ustawienia** (np. tryb ekranu, wybrane kraje, urządzenia Bluetooth, po których
połączeniu radio ma samo grać) są zapisywane wyłącznie
w pamięci urządzenia. Wydawca ich nie otrzymuje. Opuszczają urządzenie tylko wtedy, gdy włączona
jest systemowa kopia zapasowa Androida (Google) — na zasadach ustawionych przez użytkownika w systemie.
Dane usuwa się przez wyczyszczenie danych aplikacji lub jej odinstalowanie.

Aplikacja nie wymaga konta, nie zawiera reklam ani narzędzi analitycznych i nie prosi o dostęp
do lokalizacji, kontaktów, mikrofonu czy plików. O dostęp do urządzeń w pobliżu (Bluetooth) prosi tylko wtedy,
gdy użytkownik włącza automatyczne odtwarzanie po połączeniu Bluetooth; służy on do pokazania listy
sparowanych urządzeń i rozpoznania wybranego.

## Połączenia z usługami zewnętrznymi

Aby działać, aplikacja łączy się z serwerami innych podmiotów. Każde takie połączenie, jak każde
połączenie internetowe, ujawnia serwerowi adres IP urządzenia i ogólne informacje techniczne
(np. nazwę aplikacji w nagłówku User-Agent). Aplikacja nie wysyła do nich identyfikatorów
użytkownika ani urządzenia.

- **Serwery nadawców radiowych** — odtwarzanie wybranej stacji pobiera jej strumień audio
  bezpośrednio z serwera nadawcy. Przetwarzanie danych przez nadawcę reguluje jego własna polityka prywatności.
- **Katalog radio-browser.info** — pobieranie listy stacji z Polski i z krajów wybranych
  przez użytkownika (serwer otrzymuje kod kraju). Po włączeniu
  stacji z tego katalogu aplikacja zgłasza do niego identyfikator stacji (licznik popularności),
  bez danych o użytkowniku.
- **Lista polecanych stacji** — co kilka godzin aplikacja pobiera aktualną listę stacji
  (plik z nazwami i adresami strumieni) z serwisu GitHub (raw.githubusercontent.com), gdzie wydawca ją publikuje.
- **Okładki utworów** — jeśli stacja podaje, co gra, aplikacja wysyła wykonawcę i tytuł do katalogu
  iTunes firmy Apple (itunes.apple.com) i pobiera znalezioną okładkę z serwerów Apple. Okładki można
  wyłączyć w ustawieniach aplikacji — wtedy te połączenia nie są nawiązywane.
- **Logotypy stacji** — pobierane ze stron nadawców i katalogu radio-browser.info.

## Sterowanie telewizorem z telefonu

Telefon i telewizor z aplikacją Power Radio mogą połączyć się bezpośrednio w sieci domowej (Wi-Fi). Nic z tego
połączenia nie trafia do wydawcy ani na żaden serwer. Gdy funkcja jest włączona, a aplikacja na telewizorze działa,
telewizor ogłasza w sieci lokalnej swoją nazwę i losowy identyfikator utworzony przez aplikację. Po wpisaniu kodu
z ekranu telewizora urządzenia zapisują nawzajem swoje nazwy, identyfikatory i klucz połączenia, a potem przesyłają
między sobą polecenia i to, co gra. Połączenie jest potwierdzane kluczem, ale jego treść nie jest szyfrowana.
Sparowane urządzenia można usunąć w aplikacji, a sterowanie wyłączyć w ustawieniach na telewizorze.

## Android Auto, Google TV i Asystent Google

Na ekranie samochodu i telewizora aplikacja pokazuje te same dane, co na telefonie. Polecenia
głosowe („włącz … w Power Radio”) rozpoznaje Asystent Google; aplikacja otrzymuje od systemu
wyłącznie tekst zapytania, który służy do wyszukania stacji i nie jest zapisywany.

## Dzieci

Aplikacja nie jest skierowana do dzieci i nie zbiera świadomie danych żadnych użytkowników.

## Zmiany

O zmianach tej polityki informuje nowa data „Obowiązuje od” na tej stronie.
