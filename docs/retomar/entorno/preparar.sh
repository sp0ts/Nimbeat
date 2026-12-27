#!/usr/bin/env bash
# Prepara un contenedor Linux para probar Nimbeat. Uso: docs/retomar/entorno/preparar.sh <carpeta del repositorio>
# Se puede repetir: se salta lo que ya está. Necesita unos 10 GB y acceso a dl.google.com, GitHub y Maven (o su espejo de Google).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; repo="$(cd "${1:?falta la carpeta del repositorio}" && pwd)"
export ANDROID_HOME="${ANDROID_HOME:-/opt/android-sdk}"
command -v ffmpeg >/dev/null || { apt-get update -qq && apt-get install -y -qq ffmpeg; }
if [ ! -x "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" ]; then
  t="$(mktemp -d)"; curl -fsSL -o "$t/ct.zip" https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip
  unzip -q "$t/ct.zip" -d "$t"; mkdir -p "$ANDROID_HOME/cmdline-tools"; mv "$t/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
fi
sdk="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
(yes || true) | "$sdk" --sdk_root="$ANDROID_HOME" --licenses >/dev/null 2>&1 || true
"$sdk" --sdk_root="$ANDROID_HOME" "platform-tools" "ndk;28.2.13676358" "cmake;3.31.6" "platforms;android-36" "build-tools;35.0.0" "build-tools;36.0.0" >/dev/null
cd "$repo"; export PATH="$ANDROID_HOME/cmake/3.31.6/bin:$PATH"
# «host» basta para las pruebas del motor; «all» hace falta para compilar los APK.
que="${2:-host}"
[ -f "engine/soxr/out/$que.ok" ] || { engine/soxr/build.sh "$que"; touch "engine/soxr/out/$que.ok"; }
[ -f "engine/ffmpeg/out/$que.ok" ] || { engine/ffmpeg/build.sh "$que"; touch "engine/ffmpeg/out/$que.ok"; }
# Maven Central puede responder 429: espejo local sobre la copia de Google, en 127.0.0.1:8899.
mkdir -p /opt/nimbeat-mvn/cache
curl -s -o /dev/null http://127.0.0.1:8899/ || { setsid nohup python3 -I "$here/mirror.py" >/tmp/nimbeat-mirror.log 2>&1 & sleep 1; }
echo "Listo. Motor: engine/src/test/cpp/run.sh · Android: docs/retomar/entorno/gradle.sh"
