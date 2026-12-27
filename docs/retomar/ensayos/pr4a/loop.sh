export ASAN_OPTIONS=detect_leaks=0:halt_on_error=1:quarantine_size_mb=16
for k in 1 2 3 4 5 6 7 8 9 10 11 12; do (while [ ! -f loop.done ]; do :; done) & done
for r in 1 2 3 4 5 6; do for i in 1 2 3 4; do (timeout 170 ./mutb/ok usb > ul$r-$i.log 2>&1; e=$?; [ $e = 0 ] || { echo "salida $e" >> ul$r-$i.log; cp ul$r-$i.log bad$r-$i.log; }) & p="$p $!"; done; for q in $p; do wait $q; done; p=; done; touch loop.done
