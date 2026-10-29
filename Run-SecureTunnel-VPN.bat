@echo off
title SecureTunnel Desktop VPN
cd /d "%~dp0"

echo ========================================================
echo        Starting SecureTunnel Desktop VPN...
echo ========================================================
echo.

:: Launch the unified client application
java -jar client\target\client-1.0-SNAPSHOT.jar

pause
