#!/bin/bash
# build.sh <base|new|dir> <scenario.cpp> <salida>
W=/tmp/claude-0/s/419623225895/scratchpad/rev4c; R=$W/../rev4a; ff=$R/engine/ffmpeg/out/host; sx=$R/engine/soxr/out/host
s=$W/$1/engine/src/main/cpp; o=$W/obj-${1//\//_}; mkdir -p $o
sed -E 's/if \(i && !fake_\) std::this_thread::sleep_for\(std::chrono::milliseconds\(kReadMs\)\);/if (i) simSleep(kReadMs);/; s/if \(!fake_\) std::this_thread::sleep_for\(std::chrono::milliseconds\(kReadMs\)\);/simSleep(kReadMs);/; s/^namespace nimbeat \{/void simSleep(int);\nnamespace nimbeat {/' $s/output/UsbAudioOutput.cpp > $o/uao.cpp
grep -c simSleep $o/uao.cpp
F="-std=c++20 -O2 -g -w -I$s -I$R/engine/src/test/cpp/fake -I$ff/include -I$sx/include"
c++ $F -c $o/uao.cpp -o $o/uao.o || exit 1
for f in engine/Engine engine/Analyzer engine/Converter engine/Dsp decoder/FileSource decoder/FfmpegDecoder decoder/DsdReader decoder/OpenDecoder output/UsbDescriptors; do t=$o/$(basename $f).o; [ $t -nt $s/$f.cpp ] || c++ $F -c $s/$f.cpp -o $t || exit 1; done
c++ $F -DSCENARIOS="\"$2\"" $W/sim.cpp $o/*.o $ff/lib/{libavformat,libavcodec,libswresample,libavutil,libopus}.a $sx/lib/libsoxr.a -lm -lpthread -ldl -o $3
