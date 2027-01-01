@echo off
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0benchmark\Automatic.ps1" -NativeComparison
pause
