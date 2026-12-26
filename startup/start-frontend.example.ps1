
$ErrorActionPreference = "Stop"

$ProjectRoot = "D:\ResourceSync"
$FrontendDir = Join-Path $ProjectRoot "frontend"

Write-Host "`n===== ResourceSync Frontend =====" -ForegroundColor Cyan

if (-not (Test-Path $FrontendDir)) {
    throw "Frontend directory not found: $FrontendDir"
}

if (-not (Get-Command npm -ErrorAction SilentlyContinue)) {
    throw "Node.js and npm are required. Install Node.js first."
}

Push-Location $FrontendDir
try {
    if (-not (Test-Path "package.json")) {
        throw "frontend/package.json is missing."
    }

    if (-not (Test-Path "node_modules")) {
        Write-Host "Installing frontend dependencies..." -ForegroundColor Yellow
        npm install

        if ($LASTEXITCODE -ne 0) {
            throw "npm install failed."
        }
    }

    Write-Host "Starting Vite frontend..." -ForegroundColor Green
    npm run dev

    if ($LASTEXITCODE -ne 0) {
        throw "Frontend exited with code $LASTEXITCODE"
    }
}
finally {
    Pop-Location
}
