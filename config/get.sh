#!/usr/bin/env bash
# Prints one setting as the app gets it: brand/app.properties if it's there, else config/app.properties.
# Usage: config/get.sh app.version
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
brand="${BRAND_FOLDER:-brand}"
[[ "$brand" = /* ]] || brand="$root/$brand"
for f in "$brand/app.properties" "$root/config/app.properties"; do
  if [ -f "$f" ] && line=$(grep -E "^[[:space:]]*${1//./\\.}[[:space:]]*=" "$f" | tail -1) && [ -n "$line" ]; then
    printf '%s\n' "${line#*=}" | sed -E 's/^[[:space:]]+|[[:space:]]+$//g'
    exit
  fi
done
echo "No setting $1" >&2; exit 1
