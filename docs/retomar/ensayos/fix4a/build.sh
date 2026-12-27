#!/usr/bin/env bash
# build.sh <objdir> <flags>: compila el motor del árbol actual y regenera ht.cpp
set -e
S=/tmp/claude-0/s/419623225895/scratchpad; R=$S/rev4a/engine; src=${SRC:-$R/src/main/cpp}; o=$S/fix4a/$1; shift; mkdir -p $o
I="-I$src -I$R/src/test/cpp/fake -I$R/ffmpeg/out/host/include -I$R/soxr/out/host/include"
sed 's/^int main()/int host_main()/' $R/src/test/cpp/host_tests.cpp > $S/fix4a/ht.cpp
for f in engine/Engine engine/Analyzer engine/Converter engine/Transcoder engine/Dsp decoder/FileSource decoder/FfmpegDecoder decoder/DsdReader decoder/OpenDecoder output/UsbDescriptors output/UsbAudioOutput output/AAudioOutput output/DirectOutput output/ElfSymbols; do
  t=$o/$(basename $f).o
  if [ ! -f $t ] || [ $src/$f.cpp -nt $t ] || [ -n "$(find $src -name '*.h' -newer $t)" ]; then echo "g++ -std=c++20 -Wall -Wno-unused-parameter $* $I -c $src/$f.cpp -o $t"; fi
done | xargs -P3 -I{} sh -c '{}'
