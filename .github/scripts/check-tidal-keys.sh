#!/usr/bin/env bash
# Comprueba contra auth.tidal.com las claves de cliente de Tidal (D-132). Nunca muestra claves, códigos ni tokens:
# solo el estado HTTP y el código de error. No prueba la página de inicio de sesión web ni usa ninguna cuenta.
set -uo pipefail
AUTH=https://auth.tidal.com/v1/oauth2
SCOPE="r_usr w_usr w_sub"
BODY=$(mktemp); trap 'rm -f "$BODY"' EXIT

post() { # ruta, campos...  -> deja la respuesta en $BODY y escribe el estado HTTP
  local path=$1; shift
  local args=(); for f in "$@"; do args+=(--data-urlencode "$f"); done
  curl -sS --max-time 20 -o "$BODY" -w '%{http_code}' "${args[@]}" "$AUTH/$path"
}
summary() { jq -r '[.error, .sub_status] | map(select(. != null) | tostring) | join(" ")' "$BODY" 2>/dev/null; }
shape() { # nombre, valor: errores típicos al pegar un secreto
  local n=$1 v=$2
  if [ -z "$v" ]; then echo "  $n: VACÍA"; return; fi
  case $v in *[[:space:]]*) echo "  $n: tiene espacios o saltos de línea";; esac
  case $v in \"*|*\"|\'*|*\') echo "  $n: tiene comillas";; esac
  case $v in *nimbeat.tidal*|*NIMBEAT_TIDAL*) echo "  $n: incluye el nombre de la variable";; esac
}

DID=${NIMBEAT_TIDAL_DEVICE_CLIENT_ID:-};  DSE=${NIMBEAT_TIDAL_DEVICE_CLIENT_SECRET:-}
PID=${NIMBEAT_TIDAL_PKCE_CLIENT_ID:-};    PSE=${NIMBEAT_TIDAL_PKCE_CLIENT_SECRET:-}

echo "Formato:"
shape "DEVICE_CLIENT_ID" "$DID"; shape "DEVICE_CLIENT_SECRET" "$DSE"
shape "PKCE_CLIENT_ID" "$PID";   shape "PKCE_CLIENT_SECRET" "$PSE"
[ -n "$DID" ] && [ "$DID" = "$PID" ] && echo "  Los dos ID de cliente son iguales"

client() { # id, secreto -> estado, error y si Tidal conoce el cliente (la descripción trae el ID: no se muestra)
  local st; st=$(post token "grant_type=client_credentials" "client_id=$1" "client_secret=$2")
  local known=""
  jq -e '.error_description // "" | test("Client with token .* not found")' "$BODY" >/dev/null 2>&1 && known="· Tidal NO conoce este ID"
  echo "$st $(summary) $known"
}

echo "Control (cliente inventado):"
echo "  $(client no-existe x)"

echo "Acceso con código (DEVICE):"
s=$(post device_authorization "client_id=$DID" "scope=$SCOPE"); echo "  pedir código: $s $(summary)"
if [ "$s" = 200 ]; then
  code=$(jq -r .deviceCode "$BODY")
  s=$(post token "client_id=$DID" "client_secret=$DSE" "device_code=$code" \
    "grant_type=urn:ietf:params:oauth:grant-type:device_code" "scope=$SCOPE")
  echo "  ID y secreto: $s $(summary)   (authorization_pending = correctos)"
  s=$(post token "client_id=$DID" "client_secret=incorrecto" "device_code=$code" \
    "grant_type=urn:ietf:params:oauth:grant-type:device_code" "scope=$SCOPE")
  echo "  control, secreto incorrecto: $s $(summary)"
fi

echo "Acceso web (PKCE):"
echo "  ID y secreto: $(client "$PID" "$PSE")   (200 = correctos; si no, compara con el control)"

echo "Calibración:"
echo "  par con código en la misma prueba del web: $(client "$DID" "$DSE")"
# Tidal responde distinto a un ID que no existe que a uno que existe pero no admite códigos.
for par in "inventado:no-existe" "web:$PID"; do
  s=$(post device_authorization "client_id=${par#*:}" "scope=$SCOPE")
  known=""
  jq -e '.error_description // "" | test("Client with token .* not found")' "$BODY" >/dev/null 2>&1 && known="· Tidal NO conoce este ID"
  echo "  pedir código con el ID $par" | sed 's/:.*//' | tr -d '\n'; echo ": $s $(summary) $known"
done
