#!/usr/bin/env bash
# ht.sh <raíz de engine/src> <salida> <flags de saneo> [fuente principal]
set -e
N=/home/user/Nimbeat/engine; src=$1/main/cpp; ff=$N/ffmpeg/out/host; sx=$N/soxr/out/host; main=${4:-$1/test/cpp/host_tests.cpp}
o=$2.d; mkdir -p $o
extra=""; [ -d $1/test/cpp/fake ] && extra="-I$1/test/cpp/fake"
[ -n "$FAKE" ] && extra="-I$FAKE"
fl="-std=c++20 -O1 -g -Wall -Wno-unused-parameter $3 -I$src -I$ff/include -I$sx/include $extra"
files="$src/engine/Engine.cpp $src/engine/Analyzer.cpp $src/engine/Converter.cpp $src/engine/Transcoder.cpp $src/engine/Dsp.cpp $src/decoder/FileSource.cpp $src/decoder/FfmpegDecoder.cpp $src/decoder/DsdReader.cpp $src/decoder/OpenDecoder.cpp $src/output/UsbDescriptors.cpp $src/output/UsbAudioOutput.cpp $src/output/ElfSymbols.cpp"
[ -n "$extra" ] && files="$files $src/output/AAudioOutput.cpp $src/output/DirectOutput.cpp"
objs=""
pids=""
for f in $files $main; do
  ob=$o/$(basename $f).o; objs="$objs $ob"
  if [ ! -f $ob ] || [ -n "$(find $src $(dirname $main) -newer $ob \( -name '*.h' -o -path $f \) | head -1)" ]; then c++ $fl -c $f -o $ob & pids="$pids $!"; fi
  while [ $(jobs -r | wc -l) -ge 4 ]; do sleep 0.1; done
done
for p in $pids; do wait $p; done
c++ $3 $objs $ff/lib/libavformat.a $ff/lib/libavcodec.a $ff/lib/libswresample.a $ff/lib/libavutil.a $ff/lib/libopus.a $sx/lib/libsoxr.a -lm -lpthread -ldl -o $2
