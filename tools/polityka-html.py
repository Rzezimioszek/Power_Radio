#!/usr/bin/env python3
"""Generuje polityka-prywatnosci.html (główny katalog i docs/) z docs/play-store/polityka-prywatnosci.md.

Strona jest publikowana przez GitHub Pages (gałąź main, katalog /docs) pod adresem
https://<użytkownik>.github.io/<repozytorium>/polityka-prywatnosci.html — ten adres wpisuje się
w Konsoli Play. Obsługuje tylko prosty Markdown tej polityki: nagłówki, akapity, listy, **pogrubienia**.
"""
import html
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "docs" / "play-store" / "polityka-prywatnosci.md"
OUT = ROOT / "docs" / "polityka-prywatnosci.html"
# GitHub Pages publikuje główny katalog repozytorium, więc adres z Konsoli Play wskazuje na tę kopię.
PAGES_COPY = ROOT / "polityka-prywatnosci.html"


def inline(text: str) -> str:
    text = html.escape(text, quote=False)
    text = re.sub(r"\*\*(.+?)\*\*", r"<strong>\1</strong>", text)
    text = re.sub(r"`(.+?)`", r"<code>\1</code>", text)
    return re.sub(r"(https?://[^\s<)]+|[\w.+-]+@[\w-]+(?:\.[\w-]+)+)",
                  lambda m: f'<a href="{"" if m[1].startswith("http") else "mailto:"}{m[1]}">{m[1]}</a>', text)


def convert(md: str) -> tuple[str, str]:
    title, body, para, items = "Polityka prywatności", [], [], []

    def flush():
        if para:
            body.append(f"<p>{inline(' '.join(para))}</p>")
            para.clear()
        if items:
            body.append("<ul>" + "".join(f"<li>{inline(i)}</li>" for i in items) + "</ul>")
            items.clear()

    for line in md.splitlines():
        if line.startswith("# "):
            flush()
            title = line[2:].strip()
            body.append(f"<h1>{inline(title)}</h1>")
        elif line.startswith("## "):
            flush()
            body.append(f"<h2>{inline(line[3:].strip())}</h2>")
        elif line.startswith("- "):
            if para:
                flush()
            items.append(line[2:].strip())
        elif line.startswith("  ") and items:
            items[-1] += " " + line.strip()
        elif not line.strip():
            flush()
        else:
            para.append(line.strip())
    flush()
    return title, "\n".join(body)


def main() -> int:
    md = SRC.read_text(encoding="utf-8")
    if "uzupełnij" in md:
        print(f"Uzupełnij dane wydawcy i e-mail w {SRC.relative_to(ROOT)} (miejsca oznaczone „uzupełnij”).")
        return 1
    title, body = convert(md)
    OUT.write_text(f"""<!DOCTYPE html>
<html lang="pl">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{html.escape(title)}</title>
<style>
  body {{ font-family: system-ui, sans-serif; max-width: 46rem; margin: 2rem auto; padding: 0 1rem;
         line-height: 1.6; color: #1c1b1f; background: #fff; }}
  h1 {{ color: #d84315; line-height: 1.25; }}
  h2 {{ margin-top: 2rem; }}
  a {{ color: #d84315; }}
  @media (prefers-color-scheme: dark) {{ body {{ color: #e6e1e5; background: #0e0e10; }} }}
</style>
</head>
<body>
{body}
</body>
</html>
""", encoding="utf-8")
    PAGES_COPY.write_bytes(OUT.read_bytes())
    print(f"Zapisano {OUT.relative_to(ROOT)} i {PAGES_COPY.relative_to(ROOT)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
