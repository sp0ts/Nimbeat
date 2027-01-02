#!/usr/bin/env bash
# Comprueba desde Linux que todo el C# compila y corre las pruebas del núcleo, en segundos y sin Windows. No produce un .exe: el
# empaquetado necesita herramientas de Microsoft y lo hace GitHub (.github/workflows/windows.yml).
# Requiere: apt-get install dotnet-sdk-10.0. Uso: windows/revisar.sh [--sin-pruebas] [filtro de dotnet test]
set -uo pipefail
cd "$(dirname "$0")"
export DOTNET_NOLOGO=1 DOTNET_CLI_TELEMETRY_OPTOUT=1
fake="$(mktemp)"; log="$(mktemp)"; trap 'rm -f "$fake" "$log"; rm -rf Nimbeat/.mono' EXIT
# mt.exe une manifiestos; aquí basta con copiar el primero.
cat > "$fake" <<'SH'
#!/bin/sh
in=""; for a in "$@"; do case "$a" in -out:*) out="${a#-out:}";; -nologo|-manifest) ;; *) [ -z "$in" ] && in="$a";; esac; done; cp "$in" "$out"
SH
chmod +x "$fake"

dotnet build Nimbeat/Nimbeat.csproj -p:Platform=x64 -p:ManifestTool="$fake" > "$log" 2>&1
found="$(grep -E '(error|warning) (CS|IL|NU|NETSDK|SYSLIB)[0-9]*' "$log" | sed 's/ \[.*//' | sort -u)"
if [ -n "$found" ]; then echo "$found"; grep -q ' error ' <<<"$found" && exit 1; fi
# Si ni siquiera llegó a compilar, el fallo es otro y hay que verlo. El empaquetado sí falla siempre en Linux (APPX0002, MSB6003).
[ -n "$(find Nimbeat/obj -name Nimbeat.dll 2>/dev/null)" ] && grep -q 'APPX0002\|MSB6003\|Build succeeded' "$log" || { tail -20 "$log"; exit 1; }
echo "El C# compila"

[ "${1:-}" = --sin-pruebas ] && exit 0
dotnet test Nimbeat.Core.Tests -v quiet ${1:+--filter "$1"} > "$log" 2>&1 && grep -E 'Passed!|Correctas' "$log" || { grep -vE '^\s*$' "$log" | tail -60; exit 1; }
