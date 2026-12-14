#!/bin/sh
# Starts SONU Core's API + worker for the ULTRON app, on THIS phone only (http://127.0.0.1:8765).
# The first run creates a private access token in ~/.sonu/api_token (readable only by you).
#   sh deploy/start-api.sh               start (Ctrl+C to stop)
#   sh deploy/start-api.sh --show-token  print the token once, to paste into ULTRON → Settings → SONU Core
set -e
cd "$(dirname "$0")/.."
H="${SONU_HOME:-$HOME/.sonu}"
mkdir -p "$H" && chmod 700 "$H"
T="$H/api_token"
if [ ! -s "$T" ]; then (umask 077; python3 -c 'import secrets; print(secrets.token_urlsafe(32))' > "$T"); fi
if [ "$1" = "--show-token" ]; then cat "$T"; exit 0; fi
SONU_API_TOKEN="$(cat "$T")" exec ./sonu.sh --home "$H" serve --with-worker
