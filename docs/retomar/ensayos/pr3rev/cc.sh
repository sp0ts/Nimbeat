#!/bin/bash
# cc.sh <raíz> <fuente> <salida> [flags]
r=$1; f=$2; o=$3; shift 3
src=$r/engine/src/main/cpp; ff=/home/user/Nimbeat/engine/ffmpeg/out/host; sx=/home/user/Nimbeat/engine/soxr/out/host
c++ -std=c++20 -O1 -g -w "$@" -I$src -I$ff/include -I$sx/include $f $src/engine/{Engine,Analyzer,Converter,Transcoder,Dsp}.cpp $src/decoder/{FileSource,FfmpegDecoder,DsdReader,OpenDecoder}.cpp $src/output/{UsbDescriptors,UsbAudioOutput,ElfSymbols}.cpp $ff/lib/lib{avformat,avcodec,swresample,avutil,opus}.a $sx/lib/libsoxr.a -lm -lpthread -ldl -o $o
