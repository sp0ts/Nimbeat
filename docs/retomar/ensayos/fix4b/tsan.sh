#!/usr/bin/env bash
# Compila y ejecuta las pruebas del motor en Linux (sin Android).
# Requiere FFmpeg del host compilado (engine/ffmpeg/build.sh host) y el programa ffmpeg del sistema
# (con libmp3lame, libopus y libvorbis) para generar los archivos de prueba.
set -euo pipefail
here=/tmp/claude-0/s/419623225895/scratchpad/fix4b/../rev4a/engine/src/test/cpp
src="$here/../../main/cpp"
ff="$here/../../../ffmpeg/out/host"
sx="$here/../../../soxr/out/host"
if [ ! -f "$ff/lib/libavcodec.a" ]; then
  echo "Falta FFmpeg del host: ejecuta engine/ffmpeg/build.sh host" >&2
  exit 1
fi
if [ ! -f "$sx/lib/libsoxr.a" ]; then
  echo "Falta libsoxr del host: ejecuta engine/soxr/build.sh host" >&2
  exit 1
fi
out="${TMPDIR:-/tmp}/nimbeat_host_tests"
c++ -std=c++20 -O1 -g -Wall -Wno-unused-parameter -fsanitize=thread -I"$src" -I"$here/fake" -I"$ff/include" -I"$sx/include" \
  "$here/host_tests.cpp" "$src/engine/Engine.cpp" "$src/engine/Analyzer.cpp" "$src/engine/Converter.cpp" "$src/engine/Transcoder.cpp" "$src/engine/Dsp.cpp" "$src/decoder/FileSource.cpp" "$src/decoder/FfmpegDecoder.cpp" \
  "$src/decoder/DsdReader.cpp" "$src/decoder/OpenDecoder.cpp" "$src/output/UsbDescriptors.cpp" \
  "$src/output/UsbAudioOutput.cpp" "$src/output/AAudioOutput.cpp" "$src/output/DirectOutput.cpp" "$src/output/ElfSymbols.cpp" \
  "$ff/lib/libavformat.a" "$ff/lib/libavcodec.a" "$ff/lib/libswresample.a" "$ff/lib/libavutil.a" "$ff/lib/libopus.a" "$sx/lib/libsoxr.a" -lm -lpthread -ldl \
  -fsanitize=thread -o "$out"
"$out"
