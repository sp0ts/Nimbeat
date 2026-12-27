#!/bin/bash
# b.sh <version> <san: o|ts|as> <src.cpp> <out> [extra]
D=/tmp/claude-0/s/419623225895/scratchpad/pr2rev4; v=$1; s=$D/$v/engine/src/main/cpp; k=$2
case $k in o) F="-O2";; ts) F="-O1 -fsanitize=thread";; as) F="-O1 -fsanitize=address,undefined";; esac
o=$D/obj/$v-$k; mkdir -p $o
I="-std=c++20 -g -w $F -I$s -I/home/user/Nimbeat/engine/ffmpeg/out/host/include -I/home/user/Nimbeat/engine/soxr/out/host/include"
pids=
for f in $(cd $s; ls engine/*.cpp core/*.cpp decoder/*.cpp output/UsbDescriptors.cpp output/UsbAudioOutput.cpp output/ElfSymbols.cpp 2>/dev/null); do t=$o/$(basename $f .cpp).o; [ $s/$f -nt $t ] && { c++ $I -c $s/$f -o $t & }; done; wait
c++ $I -DV_$v "$3" $o/*.o /home/user/Nimbeat/engine/ffmpeg/out/host/lib/libavformat.a /home/user/Nimbeat/engine/ffmpeg/out/host/lib/libavcodec.a /home/user/Nimbeat/engine/ffmpeg/out/host/lib/libswresample.a /home/user/Nimbeat/engine/ffmpeg/out/host/lib/libavutil.a /home/user/Nimbeat/engine/ffmpeg/out/host/lib/libopus.a /home/user/Nimbeat/engine/soxr/out/host/lib/libsoxr.a -lm -lpthread -ldl $F -o "$4" ${@:5}
