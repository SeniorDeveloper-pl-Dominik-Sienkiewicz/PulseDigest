#!/usr/bin/env bash
#
# run.sh — run the digest locally with its credentials in the environment.
#
# Usage:   ./run.sh [--pass]
#   (none)   .env when it exists, otherwise Proton Pass
#   --pass   Proton Pass, even when .env exists
#
set -euo pipefail

cd "$(dirname "$0")"

use_pass=0
case "${1:-}" in
  "") ;;
  --pass) use_pass=1 ;;
  *) echo "Error: nieznany argument: $1 (dozwolony: --pass)" >&2; exit 2 ;;
esac

if [ "$use_pass" -eq 0 ] && [ -f .env ]; then
  set -a
  # .env holds the credentials and is gitignored, so there is never a copy for shellcheck to read:
  # `source=.env` resolved to nothing and left SC1091 for a human to wave through. /dev/null says
  # "do not follow this" on purpose, which is the honest version of the same thing.
  # shellcheck source=/dev/null
  source .env
  set +a
  echo "Starting PulseDigest (.env)..."
  exec ./gradlew bootRun
fi

if ! command -v pass-cli >/dev/null 2>&1; then
  echo "Error: brak pass-cli — zainstaluj go (docs/running-locally.md) albo skopiuj .env.example do .env i uzupełnij klucze" >&2
  exit 1
fi

echo "Starting PulseDigest (Proton Pass)..."
exec pass-cli run --env-file .env.pass -- ./gradlew bootRun
