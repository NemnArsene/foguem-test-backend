param(
    [string]$Email = "",
    [string]$Password = "",
    [string]$FirstName = "System",
    [string]$LastName = "Administrator"
)

$ErrorActionPreference = "Stop"
$BackendDir = Split-Path -Parent $PSScriptRoot
Push-Location $BackendDir
try {
    $argsList = @(
        "--spring.main.web-application-type=none",
        "--app.script=seed-admin",
        "--app.script-admin-first-name=$FirstName",
        "--app.script-admin-last-name=$LastName"
    )
    if (-not [string]::IsNullOrWhiteSpace($Email)) {
        $argsList += "--app.script-admin-email=$Email"
    }
    if (-not [string]::IsNullOrWhiteSpace($Password)) {
        $argsList += "--app.script-admin-password=$Password"
    }
    $joinedArgs = $argsList -join " "
    & .\mvnw.cmd -o spring-boot:run "-Dspring-boot.run.arguments=$joinedArgs"
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
