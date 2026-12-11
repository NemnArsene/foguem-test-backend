$ErrorActionPreference = "Stop"
$BackendDir = Split-Path -Parent $PSScriptRoot
Push-Location $BackendDir
try {
    & (Join-Path $PSScriptRoot "check-authorizations.ps1")
    if ($LASTEXITCODE -ne 0) {
        Write-Host ""
        Write-Host "Startup aborted: authorizations are out of sync with the database." -ForegroundColor Red
        Write-Host "Run .\scripts\seed-authorizations.ps1 first to insert missing authorizations." -ForegroundColor Yellow
        exit 1
    }
    & .\mvnw.cmd -o spring-boot:run
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
