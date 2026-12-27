cd /tmp/claude-0/s/419623225895/scratchpad/rw4a
for i in 1 2 3 4 5 6; do (timeout 1500 sh -c 'while :; do :; done') & done
for i in $(seq 1 ${1:-8}); do for j in 1 2 3; do (ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 bin/usbonly >st.$i.$j.out 2>st.$i.$j.err; echo "vuelta $i.$j salida $? $(tail -1 st.$i.$j.out)") & p[$j]=$!; done; wait ${p[1]} ${p[2]} ${p[3]}; done
kill $(jobs -p) 2>/dev/null; echo FIN
