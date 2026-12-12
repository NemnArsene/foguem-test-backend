$ErrorActionPreference = "Stop"
$bytes = New-Object byte[] 48
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$secret = [Convert]::ToBase64String($bytes)
Write-Host "Generated 384-bit random JWT_SECRET:" -ForegroundColor Cyan
Write-Host $secret
