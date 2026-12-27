#!/usr/bin/env bash
# one.sh <salida> "<llamadas>" [banderas]: compila las pruebas del motor con solo esas llamadas
R=${SRC:-/home/user/Nimbeat}; here=$R/engine/src/test/cpp; src=$R/engine/src/main/cpp; ff=/home/user/Nimbeat/engine/ffmpeg/out/host; sx=/home/user/Nimbeat/engine/soxr/out/host
d=/tmp/claude-0/s/419623225895/scratchpad/pr4b; out=$d/$1
cat > $out.cpp <<X
#define main host_main
#include "$here/host_tests.cpp"
#undef main
int main() { char t[] = "$d/nbXXXXXX"; tmpDir = mkdtemp(t); $2 if (system(("rm -rf '" + tmpDir + "'").c_str())) {} printf(failures ? "%d FALLOS\n" : "Todo correcto\n", failures); return failures ? 1 : 0; }
X
c++ -std=c++20 -O1 -g -w ${3:--fsanitize=address,undefined} -I"$src" -I"$here/fake" -I"$ff/include" -I"$sx/include" $out.cpp $src/engine/{Engine,Analyzer,Converter,Transcoder,Dsp}.cpp $src/decoder/{FileSource,FfmpegDecoder,DsdReader,OpenDecoder}.cpp $src/output/{UsbDescriptors,UsbAudioOutput,AAudioOutput,DirectOutput,ElfSymbols}.cpp \
 $ff/lib/libav{format,codec}.a $ff/lib/libswresample.a $ff/lib/libavutil.a $ff/lib/libopus.a $sx/lib/libsoxr.a -lm -lpthread -ldl -o $out && ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 $out
