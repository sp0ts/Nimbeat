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

echo "Control (cliente inventado):"
s=$(post token "grant_type=refresh_token" "refresh_token=x" "client_id=no-existe" "client_secret=x"); echo "  token: $s $(summary)"

echo "Acceso con código (DEVICE):"
s=$(post device_authorization "client_id=$DID" "scope=$SCOPE"); echo "  pedir código: $s $(summary)"
if [ "$s" = 200 ]; then
  code=$(jq -r .deviceCode "$BODY")
  s=$(post token "client_id=$DID" "client_secret=$DSE" "device_code=$code" \
    "grant_type=urn:ietf:params:oauth:grant-type:device_code" "scope=$SCOPE")
  echo "  ID y secreto: $s $(summary)   (authorization_pending = correctos)"
fi

echo "Acceso web (PKCE):"
s=$(post token "grant_type=refresh_token" "refresh_token=x" "client_id=$PID" "client_secret=$PSE")
echo "  ID y secreto: $s $(summary)   (invalid_client = rechazados; compara con el control)"
