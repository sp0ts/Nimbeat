#!/usr/bin/env bash
# Compila nimbeat_engine.dll para Windows x64 desde Linux, con MinGW (D-281).
# Requiere: g++-mingw-w64-x86-64-posix, y antes engine/ffmpeg/build.sh windows y engine/soxr/build.sh windows.
#
# Uso:   engine/windows.sh          compila en engine/out/windows-x64: el motor y las DLL que necesita
#        engine/windows.sh prueba   además compila las pruebas (capi_tests.exe) en la misma carpeta
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
SRC="$HERE/src/main/cpp"
FF="$HERE/ffmpeg/out/windows-x64"
SX="$HERE/soxr/out/windows-x64"
OUT="$HERE/out/windows-x64"
OBJ="$HERE/out/obj-windows-x64"
CXX=x86_64-w64-mingw32-g++-posix
JOBS="$(nproc 2>/dev/null || echo 4)"

[ -f "$FF/bin/avcodec.lib" ] || { echo "Falta FFmpeg: ejecuta engine/ffmpeg/build.sh windows" >&2; exit 1; }
[ -f "$SX/bin/libsoxr.dll" ] || { echo "Falta libsoxr: ejecuta engine/soxr/build.sh windows" >&2; exit 1; }

# Sin Transcoder.cpp (convertir descargas): llega con la biblioteca, en la W3.
FILES=(decoder/FileSource decoder/OpenDecoder decoder/DsdReader decoder/FfmpegDecoder decoder/Tags
       engine/Engine engine/Analyzer engine/Converter engine/Dsp
       output/SilentOutput output/WasapiOutput capi/capi)
# gnu++20 y no c++20: MinGW solo define M_PI así. _WIN32_WINNT: Windows 10.
FLAGS=(-std=gnu++20 -O2 -Wall -Wextra -Wno-unused-parameter -fno-exceptions -DNOMINMAX -DUNICODE -D_WIN32_WINNT=0x0A00
       -I"$SRC" -I"$FF/include" -I"$SX/include")

rm -rf "$OBJ" "$OUT"; mkdir -p "$OBJ" "$OUT"
for f in "${FILES[@]}"; do echo "$f"; done | xargs -P "$JOBS" -I{} sh -c '
    out="$1/$(basename "$2").o"; src="$3/$2.cpp"; shift 3; "$@" -c "$src" -o "$out"' _ "$OBJ" {} "$SRC" "$CXX" "${FLAGS[@]}"
# Las bibliotecas de C++ van dentro de la DLL. FFmpeg y libsoxr, aparte: son LGPL (D-85).
"$CXX" -shared -static -s -o "$OUT/nimbeat_engine.dll" "$OBJ"/*.o \
    -L"$FF/bin" -L"$SX/lib" -Wl,-Bdynamic -lavformat -lavcodec -lavutil -l:libsoxr.dll.a -Wl,-Bstatic -lole32 -lavrt -lksguid -luuid
cp "$FF"/bin/*.dll "$SX/bin/libsoxr.dll" "$OUT/"

if [ "${1:-}" = prueba ]; then
    "$CXX" "${FLAGS[@]}" -static -o "$OUT/capi_tests.exe" "$HERE/src/test/cpp/capi_tests.cpp" "$OUT/nimbeat_engine.dll"
    # Los audios de prueba, con el ffmpeg del sistema: 2 s de 24/96 con etiquetas y portada, y 1 s de 16/44,1.
    T="$OUT/prueba"; mkdir -p "$T"
    ffmpeg -v error -y -f lavfi -i "aevalsrc=0.4*sin(880*t)|0.3*sin(1320*t):s=96000:d=2" -c:a pcm_s24le "$T/tono.wav"
    ffmpeg -v error -y -f lavfi -i "color=c=purple:s=64x64" -frames:v 1 "$T/portada.png"
    ffmpeg -v error -y -i "$T/tono.wav" -i "$T/portada.png" -map 0:a -map 1:v -c:a flac -c:v copy -disposition:v attached_pic \
        -metadata title="Tono de prueba" -metadata artist=Nimbeat -metadata album=Pruebas "$T/tono.flac"
    ffmpeg -v error -y -f lavfi -i "sine=440:r=44100:d=1" -ac 2 -c:a flac "$T/otro.flac"
fi
ls -l "$OUT" | awk 'NR > 1 { print $5, $9 }'
