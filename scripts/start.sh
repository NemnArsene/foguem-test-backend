#!/usr/bin/env bash
set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "${SCRIPT_DIR}/.."
if ! "${SCRIPT_DIR}/check-authorizations.sh"; then
  echo ""
  echo "Startup aborted: authorizations are out of sync with the database."
  echo "Run ./scripts/seed-authorizations.sh first to insert missing authorizations."
  exit 1
fi
./mvnw -o spring-boot:run
