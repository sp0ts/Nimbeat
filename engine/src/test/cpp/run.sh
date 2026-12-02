#!/usr/bin/env bash
# Compila y ejecuta las pruebas del motor en Linux o macOS (sin Android).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
src="$here/../../main/cpp"
out="${TMPDIR:-/tmp}/nimbeat_host_tests"
cc -O1 -c "$src/third_party/dr_impl.c" -o "$out.dr.o"
c++ -std=c++20 -O1 -g -Wall -Wno-unused-parameter -fsanitize=address,undefined -I"$src" \
  "$here/host_tests.cpp" "$src/engine/Engine.cpp" "$src/decoder/FileSource.cpp" "$src/decoder/DrDecoders.cpp" \
  "$src/decoder/DsdReader.cpp" "$src/decoder/OpenDecoder.cpp" "$src/output/UsbDescriptors.cpp" \
  "$src/output/UsbAudioOutput.cpp" "$out.dr.o" -lpthread -fsanitize=address,undefined -o "$out"
"$out"
