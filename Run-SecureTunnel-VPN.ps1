# SecureTunnel Desktop VPN Launcher
Set-Location $PSScriptRoot

Write-Host "========================================================" -ForegroundColor Cyan
Write-Host "       Starting SecureTunnel Unified Desktop VPN...     " -ForegroundColor Green
Write-Host "========================================================" -ForegroundColor Cyan

# Start JavaFX Unified VPN Client as background process
$jarPath = Join-Path $PSScriptRoot "client\target\client-1.0-SNAPSHOT.jar"

if (-not (Test-Path $jarPath)) {
    Write-Host "[ERROR] Jar not found at $jarPath. Running build first..." -ForegroundColor Red
    mvn package -DskipTests -q
}

Start-Process javaw -ArgumentList "-jar", $jarPath -WorkingDirectory $PSScriptRoot

Write-Host "SecureTunnel Desktop VPN is running!" -ForegroundColor Green
Start-Sleep -Seconds 2
