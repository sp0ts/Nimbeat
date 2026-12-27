#!/bin/bash
D=/tmp/claude-0/s/419623225895/scratchpad/pr2rev4; cd $D; i=$1
FF=/home/user/Nimbeat/engine/ffmpeg/out/host SX=/home/user/Nimbeat/engine/soxr/out/host
s=$D/mf/$i; mkdir -p $s; cp -r head/engine/src/main/cpp $s/
python3 - $i <<'P'
import sys; exec(open('mut.py').read()); n,f,a,b=M[int(sys.argv[1])]; p=f'mf/{sys.argv[1]}/cpp/{f}'; t=open(p).read()
if t.count(a)!=1: print("NO APLICA",n,t.count(a)); sys.exit(1)
open(p,'w').write(t.replace(a,b)); open(f'mf/{sys.argv[1]}/n','w').write(n)
P
[ $? = 0 ] || exit 1
I="-std=c++20 -g -w -O2 -I$s/cpp -I$FF/include -I$SX/include"; objs=
for o in obj/head-o/*.o; do b=$(basename $o .o); case $b in Engine|FfmpegDecoder) f=$(ls $s/cpp/*/$b.cpp); c++ $I -c $f -o $s/$b.o; objs="$objs $s/$b.o";; *) objs="$objs $o";; esac; done
c++ $I head/engine/src/test/cpp/host_tests.cpp $objs $FF/lib/libavformat.a $FF/lib/libavcodec.a $FF/lib/libswresample.a $FF/lib/libavutil.a $FF/lib/libopus.a $SX/lib/libsoxr.a -lm -lpthread -ldl -o $s/t
timeout 600 $s/t > $s/log 2>&1; r=$?; echo "$(cat $s/n): rc $r, fallos $(grep -c '^FALLO\|esperaba\|avisa de' $s/log)"; rm -rf $s/t $s/cpp $s/*.o
