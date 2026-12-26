$ErrorActionPreference = "Stop"

Set-Location "D:\ResourceSync\backend"

$envFile = "D:\ResourceSync\backend\.env.local"

if (-not (Test-Path $envFile)) {
    throw "Missing .env.local. Configure the database environment first."
}

Get-Content $envFile | ForEach-Object {
    if ($_ -match '^\s*([^#][^=]*)=(.*)$') {
        $name = $matches[1].Trim()
        $value = $matches[2].Trim()
        [Environment]::SetEnvironmentVariable($name, $value, "Process")
    }
}

if ([string]::IsNullOrWhiteSpace($env:DB_PASSWORD)) {
    throw "DB_PASSWORD is missing from .env.local."
}

Write-Host "Database environment loaded." -ForegroundColor Green
Write-Host "Starting ResourceSync backend..." -ForegroundColor Cyan

.\mvnw.cmd spring-boot:run
