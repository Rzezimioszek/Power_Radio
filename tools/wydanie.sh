#!/usr/bin/env bash
# Buduje podpisany pakiet AAB do Sklepu Play i odkłada kopię do release/PowerRadio-<wersja>-<kod>.aab.
# Wymaga klucza przesyłania (tools/utworz-klucz.sh → keystore.properties).
set -euo pipefail

REPO="$(cd "$(dirname "$0")/.." && pwd)"
cd "${REPO}"

if [[ -z "${JAVA_HOME:-}" && -d "${HOME}/.jdks/jbr-21.0.11" ]]; then export JAVA_HOME="${HOME}/.jdks/jbr-21.0.11"; fi
[[ -n "${JAVA_HOME:-}" ]] || { echo "Ustaw JAVA_HOME (JDK 21)."; exit 1; }

if [[ ! -f keystore.properties && -z "${POWERRADIO_KEYSTORE_FILE:-}" ]]; then
    echo "Brak klucza przesyłania. Najpierw: ./tools/utworz-klucz.sh"
    exit 1
fi

NAME="$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)"
CODE="$(sed -n 's/.*versionCode = \([0-9]*\).*/\1/p' app/build.gradle.kts)"
OUT="release/PowerRadio-${NAME}-${CODE}.aab"
if [[ -e "${OUT}" ]]; then
    echo "${OUT} już istnieje — zwiększ versionCode i versionName w app/build.gradle.kts."
    exit 1
fi

echo "Power Radio ${NAME} (versionCode ${CODE})"
echo "1/3 Testy i lint…"
./gradlew --quiet test :app:lintRelease
echo "2/3 Pakiet AAB…"
./gradlew --quiet :app:bundleRelease
AAB="app/build/outputs/bundle/release/app-release.aab"

echo "3/3 Podpis…"
# jarsigner kończy się kodem 0 także dla niepodpisanego pliku — sprawdzamy komunikat.
if ! "${JAVA_HOME}/bin/jarsigner" -verify "${AAB}" 2>&1 | grep -q "jar verified"; then
    echo "Pakiet nie jest podpisany — sprawdź keystore.properties."
    exit 1
fi
"${JAVA_HOME}/bin/keytool" -printcert -jarfile "${AAB}" | grep -E "Właściciel|Owner|SHA256:" | head -3

mkdir -p release
cp "${AAB}" "${OUT}"
echo
echo "Gotowe: ${OUT} ($(du -h "${OUT}" | cut -f1))"
echo "Prześlij go w Konsoli Play (Testowanie → Testy wewnętrzne → Utwórz wersję)."
