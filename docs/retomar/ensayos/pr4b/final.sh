#!/usr/bin/env bash
cd /home/user/Nimbeat; d=/tmp/claude-0/s/419623225895/scratchpad/pr4b; export TMPDIR=$d
ASAN_OPTIONS=detect_leaks=0:halt_on_error=1 UBSAN_OPTIONS=halt_on_error=1 engine/src/test/cpp/run.sh > $d/host-final.log 2>&1; echo "host $?" 
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/pr4b.log :library:testDebugUnitTest :app:testDebugUnitTest --continue --max-workers=2 | grep -E "salida|BUILD"
/opt/nimbeat-mvn/run.sh /opt/nimbeat-logs/pr4b-apk.log :app:assembleRelease :lab:assembleRelease --max-workers=2 | grep -E "salida|BUILD"
python3 docs/mapa/lineas.py --revisar | tail -1; git status --short; echo FIN
