#!/usr/bin/env bash
# Comprueba desde Linux que el C# de la app compila, en segundos y sin Windows. No produce un .exe: el empaquetado necesita
# herramientas de Microsoft y lo hace GitHub (.github/workflows/windows.yml).
# Requiere: apt-get install dotnet-sdk-10.0. Uso: windows/revisar.sh
set -uo pipefail
cd "$(dirname "$0")/Nimbeat.Lab"
fake="$(mktemp)"; trap 'rm -f "$fake"; rm -rf .mono' EXIT
# mt.exe une manifiestos; aquí basta con copiar el primero.
cat > "$fake" <<'SH'
#!/bin/sh
in=""; for a in "$@"; do case "$a" in -out:*) out="${a#-out:}";; -nologo|-manifest) ;; *) [ -z "$in" ] && in="$a";; esac; done; cp "$in" "$out"
SH
chmod +x "$fake"
log="$(DOTNET_NOLOGO=1 DOTNET_CLI_TELEMETRY_OPTOUT=1 dotnet build -p:ManifestTool="$fake" 2>&1)"
found="$(grep -E '(error|warning) (CS|IL|NU|NETSDK)[0-9]*' <<<"$log" | sort -u)"
if [ -n "$found" ]; then echo "$found"; grep -q ' error ' <<<"$found" && exit 1; fi
# Si ni siquiera llegó a compilar, el fallo es otro y hay que verlo.
[ -n "$(find bin obj -name NimbeatLab.dll -newer "$fake" 2>/dev/null)" ] || grep -q 'APPX0002\|MSB6003' <<<"$log" || { tail -20 <<<"$log"; exit 1; }
echo "El C# compila"
