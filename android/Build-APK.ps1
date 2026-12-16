$ProgressPreference = 'SilentlyContinue'
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$tools = Join-Path $env:LOCALAPPDATA 'RelayMusic\android-build'
New-Item -ItemType Directory -Force $tools | Out-Null
function Require-Success([string]$what) { if ($LASTEXITCODE -ne 0) { throw "$what failed (exit $LASTEXITCODE). See the output above." } }
function Find-Jdk {
  $roots = @()
  if ($env:JAVA_HOME) { $roots += $env:JAVA_HOME }
  $cmd = Get-Command javac.exe -ErrorAction SilentlyContinue
  if ($cmd) { $roots += (Split-Path (Split-Path $cmd.Source)) }
  foreach ($base in @("$env:ProgramFiles\Eclipse Adoptium", "$env:ProgramFiles\Microsoft", "$env:ProgramFiles\Java", "$env:LOCALAPPDATA\Programs\Eclipse Adoptium", "$env:LOCALAPPDATA\Microsoft\WinGet\Packages")) {
    if (Test-Path $base) { $roots += @(Get-ChildItem $base -Directory -ErrorAction SilentlyContinue | Where-Object { $_.Name -match 'jdk-?17|jdk17|temurin.*17' } | Select-Object -ExpandProperty FullName) }
  }
  foreach ($r in ($roots | Select-Object -Unique)) {
    $j = Join-Path $r 'bin\javac.exe'
    if (Test-Path $j) { $v = & $j -version 2>&1 | Out-String; if ($v -match 'javac\s+17\.') { return $r } }
  }
  return $null
}
function Fetch-Zip([string]$url,[string]$name,[string]$destination) {
  $zip=Join-Path $tools $name
  if (Test-Path $zip) { Remove-Item -Force $zip }
  Write-Host "Downloading $name from the official distribution server..."
  Invoke-WebRequest -UseBasicParsing -Uri $url -OutFile $zip
  Expand-Archive -LiteralPath $zip -DestinationPath $destination -Force
  Remove-Item $zip
}
try {
  Write-Host 'Relay Music Android 5.13.10 | Full + Lite APK builder' -ForegroundColor Green
  Write-Host 'This builds a debug-signed APK locally. First setup needs internet, free disk space and Android SDK license acceptance.'
  $jdk=Find-Jdk
  if (!$jdk) {
    if (!(Get-Command winget.exe -ErrorAction SilentlyContinue)) { throw 'Install JDK 17 (Temurin) or Windows Package Manager, then rerun.' }
    & winget install --id EclipseAdoptium.Temurin.17.JDK -e --accept-source-agreements --accept-package-agreements
    Require-Success 'JDK installation'; $jdk=Find-Jdk
    if (!$jdk) { throw 'JDK installed but not detected. Reopen this builder or set JAVA_HOME to your JDK 17 folder.' }
  }
  $env:JAVA_HOME=$jdk; $env:Path="$jdk\bin;$env:Path"
  $sdk=Join-Path $tools 'sdk'; if ($env:ANDROID_HOME -and (Test-Path "$env:ANDROID_HOME\cmdline-tools\latest\bin\sdkmanager.bat")) { $sdk=$env:ANDROID_HOME }
  $env:ANDROID_HOME=$sdk; $env:ANDROID_SDK_ROOT=$sdk
  $manager=Join-Path $sdk 'cmdline-tools\latest\bin\sdkmanager.bat'
  if (!(Test-Path $manager)) {
    $stage=Join-Path $tools 'sdk-extract'; New-Item -ItemType Directory -Force $stage | Out-Null
    Fetch-Zip 'https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip' 'android-tools.zip' $stage
    $target=Join-Path $sdk 'cmdline-tools\latest'; New-Item -ItemType Directory -Force $target | Out-Null
    Copy-Item "$stage\cmdline-tools\*" $target -Recurse -Force; Remove-Item $stage -Recurse -Force
  }
  if ((Test-Path "$sdk\platforms\android-35\android.jar") -and (Test-Path "$sdk\build-tools\35.0.0\aapt2.exe") -and (Test-Path "$sdk\build-tools\35.0.0\apksigner.bat") -and (Test-Path "$sdk\platform-tools\adb.exe")) {
    Write-Host 'Existing Android compiler found; reusing installed tools.' -ForegroundColor Green
  } else {
    Write-Host 'Android SDK licenses: review and accept each prompt to continue.'
    & $manager "--sdk_root=$sdk" --licenses
    Require-Success 'SDK license setup'
    & $manager "--sdk_root=$sdk" 'platforms;android-35' 'build-tools;35.0.0' 'platform-tools'
    Require-Success 'Android SDK installation'
  }
  $gradle=Join-Path $tools 'gradle-8.9\bin\gradle.bat'
  if (!(Test-Path $gradle)) { Fetch-Zip 'https://services.gradle.org/distributions/gradle-8.9-bin.zip' 'gradle.zip' $tools }
  & $gradle --no-daemon --console=plain --stacktrace --continue :app:assembleLiteDebug :app:assembleFullDebug
  Require-Success 'APK compilation'
  foreach ($edition in @('lite','full')) {
    $apk=Join-Path $PSScriptRoot "app\build\outputs\apk\$edition\debug\app-$edition-debug.apk"
    if (!(Test-Path $apk)) { throw "Gradle did not produce $edition APK." }
    $dest=Join-Path $PSScriptRoot "Relay-Music-Android-$edition-5.13.10.apk"; Copy-Item $apk $dest -Force
    Write-Host "APK ready: $dest" -ForegroundColor Green
  }
  Start-Process explorer.exe -ArgumentList "`"$PSScriptRoot`""
} catch { Write-Host $_.Exception.Message -ForegroundColor Red; exit 1 }
