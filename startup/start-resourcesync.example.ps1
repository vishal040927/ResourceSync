
$ErrorActionPreference = "Stop"

$ProjectRoot = "D:\ResourceSync"
$StartupDir = Join-Path $ProjectRoot "startup"

Write-Host "`n===== Starting ResourceSync =====" -ForegroundColor Cyan

$scripts = @(
    "start-backend.example.ps1",
    "start-ml-service.example.ps1",
    "start-frontend.example.ps1"
)

foreach ($script in $scripts) {
    $path = Join-Path $StartupDir $script

    if (-not (Test-Path $path)) {
        throw "Startup script missing: $path"
    }
}

foreach ($script in $scripts) {
    $path = Join-Path $StartupDir $script

    Start-Process powershell.exe -ArgumentList @(
        "-NoExit",
        "-ExecutionPolicy", "Bypass",
        "-File", "`"$path`""
    )

    Write-Host "Launched: $script" -ForegroundColor Green
}

Write-Host "`nStartup windows launched. Check each window for errors." -ForegroundColor Green
