#!/usr/bin/env bash
# La firma fija de los APK (D-350). Con los dos secretos deja el almacén de claves en un archivo temporal y comprueba que
# sea el de siempre, comparando su huella con .github/firma-sha256.txt (la huella es pública). Nunca muestra la clave.
# Corre al principio: un secreto mal pegado se nota enseguida, y no después de una hora.
set -euo pipefail
expected=$(tr -d '[:space:]' < "$(dirname "$0")/../firma-sha256.txt")
store=${NIMBEAT_KEYSTORE_BASE64:-}
# Un espacio o un salto de línea de más al pegarla no cuenta (Gradle tampoco lo toma).
NIMBEAT_KEYSTORE_PASSWORD=$(printf %s "${NIMBEAT_KEYSTORE_PASSWORD:-}" | tr -d '[:space:]')
export NIMBEAT_KEYSTORE_PASSWORD

if [ -z "$store" ] && [ -z "$NIMBEAT_KEYSTORE_PASSWORD" ]; then
  echo "::warning::Sin la firma fija: este APK no se podrá instalar encima de otro. Faltan los secretos NIMBEAT_KEYSTORE_BASE64 y NIMBEAT_KEYSTORE_PASSWORD"
  exit 0
fi
[ -n "$store" ] || { echo "::error::Falta el secreto NIMBEAT_KEYSTORE_BASE64"; exit 1; }
[ -n "$NIMBEAT_KEYSTORE_PASSWORD" ] || { echo "::error::Falta el secreto NIMBEAT_KEYSTORE_PASSWORD"; exit 1; }

file="${RUNNER_TEMP:?}/nimbeat-firma.p12"
umask 077
printf %s "$store" | tr -d '[:space:]' | base64 -d > "$file" 2>/dev/null \
  || { echo "::error::NIMBEAT_KEYSTORE_BASE64 está incompleto o tiene algo de más: pégalo otra vez, entero"; exit 1; }
list=$(keytool -list -v -keystore "$file" -alias nimbeat -storepass:env NIMBEAT_KEYSTORE_PASSWORD 2>/dev/null) \
  || { echo "::error::No se pudo abrir la firma: NIMBEAT_KEYSTORE_PASSWORD no corresponde, o NIMBEAT_KEYSTORE_BASE64 está incompleto"; exit 1; }
actual=$(sed -n 's/.*SHA256: //p' <<< "$list" | head -1 | tr -d ':' | tr 'A-F' 'a-f')
[ "$actual" = "$expected" ] || { echo "::error::La firma de los secretos no es la de siempre: los APK no se instalarían encima de los anteriores"; exit 1; }
echo "NIMBEAT_KEYSTORE_FILE=$file" >> "${GITHUB_ENV:?}"
echo "Firma fija lista: $actual"
