export ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 S=/tmp/claude-0/s/419623225895/scratchpad/pr4a SRC=/home/user/Nimbeat/engine/src
SAN="-fsanitize=address,undefined"; cd $S
