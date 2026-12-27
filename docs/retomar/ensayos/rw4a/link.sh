#!/usr/bin/env bash
# link.sh <src> <objdir> <test.cpp> <out> <flags...>
set -e
S=/tmp/claude-0/s/419623225895/scratchpad; R=$S/rev4a/engine
src=$1; o=$2; t=$3; out=$4; shift 4
I="-I$src -I$S/rw4a -I$R/src/test/cpp/fake -I$R/ffmpeg/out/host/include -I$R/soxr/out/host/include"
ff=$R/ffmpeg/out/host/lib; sx=$R/soxr/out/host/lib
g++ -std=c++20 -w $* $I $t $o/*.o $ff/libavformat.a $ff/libavcodec.a $ff/libswresample.a $ff/libavutil.a $ff/libopus.a $sx/libsoxr.a -lm -lpthread -ldl -o $out
