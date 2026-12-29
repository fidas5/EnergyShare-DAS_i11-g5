#!/bin/sh
set -eu

# Only public browser settings belong here. Omitted settings keep Vite's defaults.
{
  printf 'window.energyShareConfig = {\n'
  for key in VITE_API_BASE_URL VITE_KEYCLOAK_URL VITE_KEYCLOAK_REALM VITE_KEYCLOAK_CLIENT_ID; do
    value=$(printenv "$key" || true)
    [ -n "$value" ] || continue
    case "$value" in
      *[!a-zA-Z0-9_./:~-]*) echo "Invalid public setting: $key" >&2; exit 1 ;;
    esac
    printf '  "%s": "%s",\n' "$key" "$value"
  done
  printf '};\n'
} > /usr/share/nginx/html/runtime-config.js
