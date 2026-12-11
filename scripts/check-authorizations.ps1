$ErrorActionPreference = "Stop"
$BackendDir = Split-Path -Parent $PSScriptRoot
Push-Location $BackendDir
try {
    & .\mvnw.cmd -o spring-boot:run "-Dspring-boot.run.arguments=--spring.main.web-application-type=none --app.script=check-authorizations"
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
