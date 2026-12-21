@echo off
setlocal
cd /d "%~dp0"
rem Build the normal native Windows GUI executable from this source.
where go.exe >nul 2>&1
if errorlevel 1 if exist "%ProgramFiles%\Go\bin\go.exe" set "PATH=%ProgramFiles%\Go\bin;%PATH%"
go version
if errorlevel 1 (
  echo Go 1.23 or newer is required. Install with: winget install --id GoLang.Go -e
  echo Then open this builder again.
  pause
  exit /b 1
)
set "PY=python"
py -3 -c "import sys; assert sys.version_info >= (3,10)" >nul 2>&1
if not errorlevel 1 set "PY=py -3"
%PY% -c "import sys; assert sys.version_info >= (3,10)" >nul 2>&1
if errorlevel 1 (
  set "PY=%LOCALAPPDATA%\RelayMusic\native\venv\Scripts\python.exe"
)
set "GO111MODULE=off"
set "GOOS=windows"
set "GOARCH=amd64"
set "CGO_ENABLED=0"
go build -trimpath -ldflags="-s -w -H=windowsgui" -o "%~dp0..\RelayDesktop5145.exe" .
if errorlevel 1 goto failed
if "%PY%"=="py -3" (
  py -3 patch_icon.py "%~dp0..\RelayDesktop5145.exe"
) else (
  "%PY%" patch_icon.py "%~dp0..\RelayDesktop5145.exe"
)
if errorlevel 1 goto failed
echo Built: "%~dp0..\RelayDesktop5145.exe"
pause
exit /b 0
:failed
echo Build or icon/version metadata patch failed. Do not use the unfinished executable.
if exist "%~dp0..\RelayDesktop5145.exe" del "%~dp0..\RelayDesktop5145.exe"
pause
exit /b 1
