#!/usr/bin/env bash
set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "${SCRIPT_DIR}/.."
./mvnw -o spring-boot:run -Dspring-boot.run.arguments="--spring.main.web-application-type=none --app.script=check-authorizations"
