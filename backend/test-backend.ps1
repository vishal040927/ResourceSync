$ErrorActionPreference = "Stop"

$backendDir = $PSScriptRoot
Push-Location $backendDir

try {
    $envFile = Join-Path $backendDir ".env.local"

    if (-not (Test-Path $envFile)) {
        throw "Missing .env.local. Configure the database environment first."
    }

    $isFirstLine = $true
    Get-Content -Path $envFile -Encoding UTF8 | ForEach-Object {
        $line = $_
        if ($isFirstLine) {
            $line = $line.TrimStart([char]0xFEFF)
            $isFirstLine = $false
        }
        if ($line -match '^\s*([^#][^=]*)=(.*)$') {
            $name = $matches[1].Trim()
            $value = $matches[2].Trim()
            if (-not [string]::IsNullOrWhiteSpace($name)) {
                [Environment]::SetEnvironmentVariable($name, $value, "Process")
            }
        }
    }

    $requiredVars = @("DB_URL", "DB_USERNAME", "DB_PASSWORD")
    $missingVars = @()
    foreach ($varName in $requiredVars) {
        $varValue = [Environment]::GetEnvironmentVariable($varName, "Process")
        if ([string]::IsNullOrWhiteSpace($varValue)) {
            $missingVars += $varName
        }
    }

    if ($missingVars.Count -gt 0) {
        throw ("Missing required database environment variable(s): " + ($missingVars -join ", "))
    }

    Write-Host "Database environment loaded into Process scope (values hidden)." -ForegroundColor Green
    Write-Host "Running ResourceSync backend Maven tests..." -ForegroundColor Cyan

    if ($args.Count -gt 0) {
        & .\mvnw.cmd test @args
    } else {
        & .\mvnw.cmd test
    }

    $mavenExitCode = $LASTEXITCODE

    if ($mavenExitCode -eq 0) {
        Write-Host "Backend test run succeeded (exit code 0)." -ForegroundColor Green
    } else {
        Write-Host ("Backend test run failed (exit code {0})." -f $mavenExitCode) -ForegroundColor Red
    }

    exit $mavenExitCode
}
finally {
    Pop-Location
}
