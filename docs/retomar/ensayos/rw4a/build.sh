#!/usr/bin/env bash
# build.sh <src/main/cpp> <objdir> <flags...>: compila los .cpp del motor
set -e
S=/tmp/claude-0/s/419623225895/scratchpad; R=$S/rev4a/engine
src=$1; o=$2; shift 2; mkdir -p $o
I="-I$src -I$R/src/test/cpp/fake -I$R/ffmpeg/out/host/include -I$R/soxr/out/host/include"
for f in engine/Engine engine/Analyzer engine/Converter engine/Transcoder engine/Dsp decoder/FileSource decoder/FfmpegDecoder decoder/DsdReader decoder/OpenDecoder output/UsbDescriptors output/UsbAudioOutput output/AAudioOutput output/DirectOutput output/ElfSymbols; do
  t=$o/$(basename $f).o
  if [ ! -f $t ] || [ $src/$f.cpp -nt $t ]; then echo "g++ -std=c++20 -Wno-unused-parameter $* $I -c $src/$f.cpp -o $t"; fi
done | xargs -P3 -I{} sh -c '{}'
