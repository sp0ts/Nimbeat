#!/usr/bin/env bash
# Pruebas del motor con ThreadSanitizer. Uso: tsan.sh <carpeta del repositorio>
set -euo pipefail
t="$(cd "${1:?}" && pwd)/engine/src/test/cpp"; s="$(mktemp "$t/tsan.XXXXXX")"; trap 'rm -f "$s"' EXIT
sed -e 's/-fsanitize=address,undefined/-fsanitize=thread/g' -e 's/nimbeat_host_tests"/nimbeat_host_tests_tsan"/' "$t/run.sh" > "$s"; bash "$s"
