#!/usr/bin/env bash
# Gradle con el espejo local de Maven. Uso: gradle.sh <carpeta del repositorio> <registro> <tareas…>
here="$(cd "$(dirname "$0")" && pwd)"; cd "${1:?}" || exit 2; log="${2:?}"; shift 2
export ANDROID_HOME="${ANDROID_HOME:-/opt/android-sdk}"
export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:-} -Drobolectric.dependency.repo.url=http://127.0.0.1:8899/maven2"
./gradlew -I "$here/init.gradle" -Dorg.gradle.internal.http.socketTimeout=600000 --console=plain "$@" > "$log" 2>&1; r=$?
echo "salida $r"; tail -15 "$log" | cut -c1-300; exit $r
