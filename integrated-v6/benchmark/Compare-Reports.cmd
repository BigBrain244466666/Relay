@echo off
setlocal
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0Compare.ps1" "%~1" "%~2"
echo.
pause
