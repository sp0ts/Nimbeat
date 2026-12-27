#!/usr/bin/env bash
# run.sh <registro> <argumentos de gradle…>
cd /tmp/claude-0/s/419623225895/scratchpad/pr2rev3/head; export ANDROID_HOME=/opt/android-sdk; log=$1; shift
export JAVA_TOOL_OPTIONS="$JAVA_TOOL_OPTIONS -Drobolectric.dependency.repo.url=http://127.0.0.1:8899/maven2"
./gradlew -I /opt/nimbeat-mvn/init.gradle -Dorg.gradle.internal.http.socketTimeout=600000 --console=plain ${REFRESH:-} "$@" > $log 2>&1; r=$?
echo "salida $r"; grep "Could not" $log | sort -u | head -5; tail -25 $log | cut -c1-300
