#!/usr/bin/env bash
# link.sh <objdir> <test.cpp> <out> <flags>
set -e
S=/tmp/claude-0/s/419623225895/scratchpad; R=$S/rev4a/engine; src=${SRC:-$R/src/main/cpp}; o=$S/fix4a/$1; t=$2; out=$3; shift 3
ff=$R/ffmpeg/out/host/lib; sx=$R/soxr/out/host/lib
g++ -std=c++20 -w $* -I$src -I$S/fix4a -I$R/src/test/cpp/fake -I$R/ffmpeg/out/host/include -I$R/soxr/out/host/include $t $o/*.o $ff/libavformat.a $ff/libavcodec.a $ff/libswresample.a $ff/libavutil.a $ff/libopus.a $sx/libsoxr.a -lm -lpthread -ldl -o $out
