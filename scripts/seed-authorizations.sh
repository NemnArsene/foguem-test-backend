#!/usr/bin/env bash
set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "${SCRIPT_DIR}/.."
AUTO_APPROVE="false"
if [[ "${1:-}" == "--yes" || "${1:-}" == "-y" ]]; then
  AUTO_APPROVE="true"
fi
./mvnw -o spring-boot:run -Dspring-boot.run.arguments="--spring.main.web-application-type=none --app.script=seed-authorizations --app.script-auto-approve=${AUTO_APPROVE}"
