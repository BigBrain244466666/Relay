@echo off
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0Benchmark.ps1" -IntegratedAB -GpuCounters
pause
