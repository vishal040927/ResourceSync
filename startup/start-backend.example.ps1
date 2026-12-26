
$ErrorActionPreference = "Stop"

$ProjectRoot = "D:\ResourceSync"
$BackendDir = Join-Path $ProjectRoot "backend"
$EnvFile = Join-Path $BackendDir ".env.local"

Write-Host "`n===== ResourceSync Backend =====" -ForegroundColor Cyan

if (-not (Test-Path $BackendDir)) {
    throw "Backend directory not found: $BackendDir"
}

if (-not (Test-Path $EnvFile)) {
    throw "Missing backend/.env.local. Copy backend/.env.example to backend/.env.local and configure your credentials."
}

$firstLine = $true
Get-Content -Path $EnvFile -Encoding UTF8 | ForEach-Object {
    $line = $_

    if ($firstLine) {
        $line = $line.TrimStart([char]0xFEFF)
        $firstLine = $false
    }

    if ($line -match '^\s*([^#][^=]*)=(.*)$') {
        $name = $matches[1].Trim()
        $value = $matches[2].Trim()

        if ($name) {
            [Environment]::SetEnvironmentVariable($name, $value, "Process")
        }
    }
}

foreach ($name in @("DB_URL", "DB_USERNAME", "DB_PASSWORD")) {
    if ([string]::IsNullOrWhiteSpace([Environment]::GetEnvironmentVariable($name, "Process"))) {
        throw "Required environment variable is missing: $name"
    }
}

Push-Location $BackendDir
try {
    Write-Host "Starting Spring Boot backend..." -ForegroundColor Green
    & .\mvnw.cmd spring-boot:run

    if ($LASTEXITCODE -ne 0) {
        throw "Backend exited with code $LASTEXITCODE"
    }
}
finally {
    Pop-Location
}
