cd /tmp/claude-0/s/419623225895/scratchpad/rw4a
for s in 31 32 33 34 35 36 37 38; do ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 bin/seeks $s 60 2>seeks.$s.err; done
bin/seeks-tsan 41 40 2>seeks.41.err; grep -c "WARNING: Thread" seeks.41.err
echo FIN
