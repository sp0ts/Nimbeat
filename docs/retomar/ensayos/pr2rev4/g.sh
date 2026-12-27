timeout 100 gdb -batch -ex "set print thread-events off" -ex run -ex bt -ex "x/4i \$rip" -ex "info registers" --args "$@" 2>&1 | grep -v "New Thread\|exited\|@ 0x" | cut -c1-300
