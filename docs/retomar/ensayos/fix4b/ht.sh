#!/bin/bash
# ht.sh <dir src/main/cpp> <salida>: pruebas del host reutilizando objetos
R=/tmp/claude-0/s/419623225895/scratchpad/rev4a; W=/tmp/claude-0/s/419623225895/scratchpad/fix4b; s=$1; o=$W/ho-$2; mkdir -p $o
ff=$R/engine/ffmpeg/out/host; sx=$R/engine/soxr/out/host
F="-std=c++20 -O1 -g -Wall -Wno-unused-parameter -fsanitize=address,undefined -I$s -I$R/engine/src/test/cpp/fake -I$ff/include -I$sx/include"
c(){ [ $2 -nt $1 ] && [ $2 -nt $s/output/UsbAudioOutput.h ] && [ $2 -nt $s/output/UsbDescriptors.h ] || c++ $F -c $1 -o $2 || echo FALLO $1; }
for f in $R/engine/src/test/cpp/host_tests.cpp $s/engine/{Engine,Analyzer,Converter,Transcoder,Dsp}.cpp $s/decoder/{FileSource,FfmpegDecoder,DsdReader,OpenDecoder}.cpp $s/output/{UsbDescriptors,UsbAudioOutput,AAudioOutput,DirectOutput,ElfSymbols}.cpp; do c $f $o/$(basename $f .cpp).o & while [ $(jobs -r | wc -l) -ge 3 ]; do wait -n; done; done; wait
c++ -fsanitize=address,undefined $o/*.o $ff/lib/{libavformat,libavcodec,libswresample,libavutil,libopus}.a $sx/lib/libsoxr.a -lm -lpthread -ldl -o $W/ht-$2
