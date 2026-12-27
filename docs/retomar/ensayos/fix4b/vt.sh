#!/bin/bash
# vt.sh <main/cpp> <nombre>: solo las pruebas de volumen
R=/tmp/claude-0/s/419623225895/scratchpad/rev4a; W=/tmp/claude-0/s/419623225895/scratchpad/fix4b; s=$1; o=$W/vo-$2; mkdir -p $o
ff=$R/engine/ffmpeg/out/host; sx=$R/engine/soxr/out/host
F="-std=c++20 -O1 -w -I$s -I$R/engine/src/test/cpp/fake -I$R/engine/src/test/cpp -I$ff/include -I$sx/include"
python3 - $R/engine/src/test/cpp/host_tests.cpp $o/vt.cpp <<'P'
import sys,re
s=open(sys.argv[1]).read(); i=s.index('\nint main() {')
s=s[:i]+'''
int main() { char t[] = "/tmp/nimbeat_vXXXXXX"; tmpDir = mkdtemp(t);
testHiMax(); testPlaybackVolumeUnit(); testUsbVolumeSteps(); testUsbVolumeTrust(); testUsbVolumeNeverRises(); testStopCutsTheVolumeCheck(); testUsbVolume();
if (system(("rm -rf '" + tmpDir + "'").c_str())) {} printf(failures ? "\\n%d FALLOS\\n" : "\\nTodo correcto\\n", failures); return failures != 0; }
'''
open(sys.argv[2]+'.n','w').write(s)
P
cmp -s $o/vt.cpp.n $o/vt.cpp || cp $o/vt.cpp.n $o/vt.cpp
c(){ [ $2 -nt $1 ] && [ $2 -nt $s/output/UsbAudioOutput.h ] && [ $2 -nt $s/output/UsbDescriptors.h ] || c++ $F -c $1 -o $2 || echo FALLO $1; }
for f in $o/vt.cpp $s/engine/{Engine,Analyzer,Converter,Transcoder,Dsp}.cpp $s/decoder/{FileSource,FfmpegDecoder,DsdReader,OpenDecoder}.cpp $s/output/{UsbDescriptors,UsbAudioOutput,AAudioOutput,DirectOutput,ElfSymbols}.cpp; do c $f $o/$(basename $f .cpp).o & while [ $(jobs -r | wc -l) -ge 3 ]; do wait -n; done; done; wait
c++ $o/*.o $ff/lib/{libavformat,libavcodec,libswresample,libavutil,libopus}.a $sx/lib/libsoxr.a -lm -lpthread -ldl -o $W/vt-$2
