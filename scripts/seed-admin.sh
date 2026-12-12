#!/usr/bin/env bash
set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "${SCRIPT_DIR}/.."

EMAIL="${1:-}"
PASSWORD="${2:-}"
FIRST_NAME="${3:-System}"
LAST_NAME="${4:-Administrator}"

ARGS="--spring.main.web-application-type=none --app.script=seed-admin --app.script-admin-first-name=${FIRST_NAME} --app.script-admin-last-name=${LAST_NAME}"
if [[ -n "${EMAIL}" ]]; then
  ARGS="${ARGS} --app.script-admin-email=${EMAIL}"
fi
if [[ -n "${PASSWORD}" ]]; then
  ARGS="${ARGS} --app.script-admin-password=${PASSWORD}"
fi

./mvnw -o spring-boot:run -Dspring-boot.run.arguments="${ARGS}"
