v=$1; for k in s2 s5 s6 s7 s8; do [ $k-$v -nt $k.h ] && [ $k-$v -nt $v/engine/src/main/cpp/output/UsbAudioOutput.cpp ] || ./build.sh $v $k.h $k-$v >/dev/null; done
for k in s5 s6 s7 s8; do ./$k-$v 2>/dev/null > $k-$v.txt & done; wait; ./s2-$v 40000 2>/dev/null >s2-$v.txt
for k in s2 s5 s6 s7 s8; do python3 sum.py $k < $k-$v.txt; done
