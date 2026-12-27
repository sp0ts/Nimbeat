cd /tmp/claude-0/s/419623225895/scratchpad/rw4a
for s in 11 12 13 14 15 16; do ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 bin/fuzz $s 80 2>fuzz.$s.err; done
for s in 21 22; do bin/fuzz-tsan $s 40 2>fuzz.$s.err; done
