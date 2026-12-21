#!/usr/bin/env python3
"""Sprawdza, czy strumienie z stations.json odpowiadają i nadają audio.

Użycie: python3 stations/check_streams.py [ścieżka/do/stations.json]
Kod wyjścia 1, jeśli któraś stacja nie ma ani jednego działającego strumienia.
Pojedynczy martwy adres zapasowy to tylko ostrzeżenie.
"""
import json
import sys
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

AUDIO_TYPES = ("audio/", "application/vnd.apple.mpegurl", "application/x-mpegurl", "application/ogg", "video/mp2t")
USER_AGENT = "PowerRadio-StreamCheck/1"


def check(url: str) -> str | None:
    """Zwraca None, gdy strumień działa, albo opis błędu."""
    request = urllib.request.Request(url, headers={"User-Agent": USER_AGENT, "Icy-MetaData": "1"})
    try:
        with urllib.request.urlopen(request, timeout=15) as response:
            content_type = response.headers.get("Content-Type", "").lower()
            if not content_type.startswith(AUDIO_TYPES):
                return f"nieoczekiwany Content-Type: {content_type or '(brak)'}"
            if not response.read(4096):
                return "pusty strumień"
            return None
    except Exception as error:  # noqa: BLE001 — raportujemy każdy błąd sieci/HTTP
        return str(error)


def check_logo(url: str) -> str | None:
    """Logo jest opcjonalne, ale jeśli jest — musi być obrazkiem po HTTPS."""
    if not url.startswith("https://"):
        return "logo musi być po HTTPS"
    request = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    try:
        with urllib.request.urlopen(request, timeout=15) as response:
            content_type = response.headers.get("Content-Type", "").lower()
            return None if content_type.startswith("image/") else f"logo nie jest obrazkiem: {content_type or '(brak)'}"
    except Exception as error:  # noqa: BLE001
        return str(error)


def main() -> int:
    path = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).with_name("stations.json")
    catalog = json.loads(path.read_text(encoding="utf-8"))
    streams = [(s["id"], s["name"], st["url"]) for s in catalog["stations"] for st in s["streams"]]

    with ThreadPoolExecutor(max_workers=8) as pool:
        results = list(pool.map(lambda item: (*item, check(item[2])), streams))

    logos = [(s["name"], s["logo"]) for s in catalog["stations"] if s.get("logo")]
    with ThreadPoolExecutor(max_workers=8) as pool:
        logo_results = list(pool.map(lambda item: (*item, check_logo(item[1])), logos))
    # Martwe logo to tylko ostrzeżenie: aplikacja pokaże wtedy inicjały.
    for name, url, error in logo_results:
        if error:
            print(f"🖼️  {name}: {url} — {error}")

    broken_stations = []
    for station in catalog["stations"]:
        mine = [r for r in results if r[0] == station["id"]]
        failures = [r for r in mine if r[3] is not None]
        for _, name, url, error in failures:
            print(f"⚠️  {name}: {url} — {error}")
        if len(failures) == len(mine):
            broken_stations.append(station["name"])

    ok = len(results) - sum(1 for r in results if r[3] is not None)
    logos_ok = sum(1 for r in logo_results if r[2] is None)
    print(f"\nDziała {ok}/{len(results)} strumieni, {len(catalog['stations'])} stacji, {logos_ok}/{len(logo_results)} logotypów.")
    if broken_stations:
        print("❌ Stacje bez działającego strumienia: " + ", ".join(broken_stations))
        return 1
    print("✅ Każda stacja ma co najmniej jeden działający strumień.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
