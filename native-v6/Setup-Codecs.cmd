@echo off
setlocal
if exist "%~dp0codecs\ffmpeg.exe" if exist "%~dp0codecs\ffprobe.exe" goto ready
where ffmpeg.exe >nul 2>nul
if errorlevel 1 goto install
where ffprobe.exe >nul 2>nul
if errorlevel 1 goto install
goto ready
:install
echo FFmpeg and FFprobe are needed for WebM/Opus. Native formats work without them.
choice /C YN /M "Install Gyan.FFmpeg using Windows Package Manager"
if errorlevel 2 goto end
winget.exe install --id Gyan.FFmpeg --exact --source winget
if errorlevel 1 goto failed
echo Installation complete. Reopen Relay from a fresh terminal or relaunch this setup.
pause
goto end
:ready
if not exist "%~dp0relay-native.exe" goto failed
start "" "%~dp0relay-native.exe"
goto end
:failed
echo Setup or launch failed. See README or Setup-Codecs.ps1 -CheckOnly.
pause
:end
endlocal
