#!/usr/bin/env bash
# Comprueba que cada APK haya salido con la firma fija (D-350). Sin los secretos no hay nada que comprobar.
set -euo pipefail
[ -n "${NIMBEAT_KEYSTORE_FILE:-}" ] || { echo "Sin la firma fija: no se comprueba"; exit 0; }
expected=$(tr -d '[:space:]' < "$(dirname "$0")/../firma-sha256.txt")
apksigner=$(ls "$ANDROID_HOME"/build-tools/*/apksigner | sort -V | tail -1)
for apk in "$@"; do
  # Cada versión de apksigner empieza la línea distinto («Signer #1», «V3.0 Signer:»): solo cuenta la huella. Tiene que
  # haber una sola, la de siempre.
  actual=$("$apksigner" verify --print-certs "$apk" | sed -n 's/.*certificate SHA-256 digest: //p' | sort -u)
  [ "$actual" = "$expected" ] || { echo "::error::$apk no salió con la firma fija (huella: ${actual:-ninguna})"; exit 1; }
  echo "$apk: firma fija"
done
