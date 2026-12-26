
$ErrorActionPreference = "Stop"

$ProjectRoot = "D:\ResourceSync"
$MlDir = Join-Path $ProjectRoot "ml-service"
$Python = Join-Path $MlDir ".venv\Scripts\python.exe"

Write-Host "`n===== ResourceSync ML Service =====" -ForegroundColor Cyan

if (-not (Test-Path $MlDir)) {
    throw "ML service directory not found: $MlDir"
}

if (-not (Test-Path $Python)) {
    throw "Python environment missing. Follow the installation guide to create .venv and install requirements.txt."
}

if (-not (Test-Path (Join-Path $MlDir "app\main.py"))) {
    throw "ML application entry point app/main.py not found."
}

Push-Location $MlDir
try {
    Write-Host "Starting FastAPI ML service..." -ForegroundColor Green

    & $Python -m uvicorn app.main:app --host 127.0.0.1 --port 8000

    if ($LASTEXITCODE -ne 0) {
        throw "ML service exited with code $LASTEXITCODE"
    }
}
finally {
    Pop-Location
}
