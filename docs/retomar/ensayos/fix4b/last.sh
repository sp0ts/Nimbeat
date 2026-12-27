cd /tmp/claude-0/s/419623225895/scratchpad/fix4b; R=$PWD/../rev4a; rm -f last.txt
for m in "detener no corta" "todo el tiempo" "sin guardar" "sin tiempo decide" "no se olvida" "misma escala"; do python3 mut.py "$m" >> last.txt 2>&1; done
sed "s#^here=.*#here=$R/engine/src/test/cpp#" ../rev4c/tsan.sh > tsan.sh
# bytes
S=$R/engine/src/main/cpp; ff=$R/engine/ffmpeg/out/host; sx=$R/engine/soxr/out/host
mkdir -p by; sed -n '1,/^int main() {/p' $R/engine/src/test/cpp/host_tests.cpp | sed '$d' > by/ht.cpp; sed "s#scratchpad/rev4c/tmp_#scratchpad/fix4b/tmp_#" ../rev4c/bt-new/bytes.cpp > by/bytes.cpp
for v in cur old; do s=$S; [ $v = old ] && s=$PWD/old; c++ -std=c++20 -O1 -w -I$s -I$R/engine/src/test/cpp/fake -I$R/engine/src/test/cpp -I$ff/include -I$sx/include by/bytes.cpp $(ls vo-$v/*.o | grep -v '/vt.o') $ff/lib/{libavformat,libavcodec,libswresample,libavutil,libopus}.a $sx/lib/libsoxr.a -lm -lpthread -ldl -o by/b-$v && by/b-$v > by/$v.txt 2>/dev/null; echo "bytes $v $? $(wc -l < by/$v.txt)" >> last.txt; done
cmp by/cur.txt by/old.txt >> last.txt 2>&1 && echo "bytes iguales" >> last.txt; rm -rf tmp_*
ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 TMPDIR=$PWD/t $R/engine/src/test/cpp/run.sh > asan.log 2>&1; echo "asan $? $(tail -1 asan.log)" >> last.txt
TMPDIR=$PWD/t bash tsan.sh > tsan.log 2>&1; echo "tsan $? $(tail -1 tsan.log) avisos $(grep -ac 'WARNING: ThreadSanitizer' tsan.log)" >> last.txt
../rev4a-run.sh /opt/nimbeat-logs/fix4b.log :app:testDebugUnitTest --tests '*UsbDacTest*' --tests '*PlayerStartTest*' --max-workers=2 > gradle.txt 2>&1; echo "gradle $(head -1 gradle.txt)" >> last.txt
echo fin >> last.txt
