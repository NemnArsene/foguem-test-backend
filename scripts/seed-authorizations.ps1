param(
    [switch]$Yes
)

$ErrorActionPreference = "Stop"
$BackendDir = Split-Path -Parent $PSScriptRoot
Push-Location $BackendDir
try {
    $autoApprove = if ($Yes) { "true" } else { "false" }
    & .\mvnw.cmd -o spring-boot:run "-Dspring-boot.run.arguments=--spring.main.web-application-type=none --app.script=seed-authorizations --app.script-auto-approve=$autoApprove"
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
