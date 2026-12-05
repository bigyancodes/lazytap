@echo off
setlocal EnableExtensions
REM ============================================================================
REM  LazyTap: one click to build everything for a GitHub release.
REM
REM  Makes the folder "release" with:
REM    LazyTap-<version>.apk          the signed Android app
REM    LazyTap-Setup-<version>.exe    the Windows installer
REM
REM  The first time, it also creates your app signing key:
REM    android\lazytap-release.jks  and  android\keystore.properties
REM  BACK UP BOTH FILES (e.g. to a USB stick or private cloud folder). Every future
REM  update of the app must be signed with the same key. They are never uploaded
REM  to GitHub (.gitignore).
REM ============================================================================
cd /d "%~dp0"
title LazyTap release build

REM ---- Java ----
REM Use the same Java that Android Studio uses for this project (android\.gradle\config.properties).
REM Newer Java versions (e.g. 25) are too new for this project's Gradle.
set "GRADLE_JAVA="
for /f "usebackq delims=" %%J in (`powershell -NoProfile -Command "$p='android\.gradle\config.properties'; if (Test-Path $p) { $m = Select-String -Path $p -Pattern '^java.home=(.*)$'; if ($m) { $m.Matches[0].Groups[1].Value -replace '\\(.)','$1' } }"`) do set "GRADLE_JAVA=%%J"
if defined GRADLE_JAVA if exist "%GRADLE_JAVA%\bin\java.exe" set "JAVA_HOME=%GRADLE_JAVA%"
REM Otherwise: a Java 21 or 17 that Gradle downloaded, then Android Studio's own Java.
if not defined JAVA_HOME (
  for /d %%J in ("%USERPROFILE%\.gradle\jdks\*-21-*" "%USERPROFILE%\.gradle\jdks\*-17-*") do if not defined JAVA_HOME if exist "%%~J\bin\java.exe" set "JAVA_HOME=%%~J"
)
if not defined JAVA_HOME (
  for %%J in (
    "%ProgramFiles%\Android\Android Studio\jbr"
    "%LocalAppData%\Programs\Android Studio\jbr"
  ) do if not defined JAVA_HOME if exist "%%~J\bin\java.exe" set "JAVA_HOME=%%~J"
)
if not defined JAVA_HOME (
  echo Couldn't find Java. Install Android Studio, or set JAVA_HOME.
  goto :fail
)
set "PATH=%JAVA_HOME%\bin;%PATH%"
echo Using Java from %JAVA_HOME%

REM ---- Signing key (only the first time) ----
if not exist "android\keystore.properties" (
  call :makeKey
  if errorlevel 1 goto :fail
)

REM ---- 1. Windows installer (also tells us the version) ----
echo.
echo ==== [1/2] Windows installer ====
if exist "windows\installer-output" rmdir /s /q "windows\installer-output"
REM Full path on purpose: with a relative path, Windows gets %~dp0 wrong inside the called script.
call "%~dp0windows\build-installer.bat" nopause
if errorlevel 1 goto :fail
cd /d "%~dp0"
set "SETUP="
for %%F in ("windows\installer-output\LazyTap-Setup-*.exe") do set "SETUP=%%~nxF" & set "SETUPNAME=%%~nF"
if not defined SETUP (
  echo The installer wasn't created.
  goto :fail
)
set "VERSION=%SETUPNAME:LazyTap-Setup-=%"

REM ---- 2. Android app ----
echo.
echo ==== [2/2] Android app (the first time this can take a few minutes) ====
pushd android
call "%~dp0android\gradlew.bat" assembleRelease
set "GRADLE_RESULT=%errorlevel%"
popd
if not "%GRADLE_RESULT%"=="0" goto :fail
set "APK=android\app\build\outputs\apk\release\app-release.apk"
if not exist "%APK%" (
  echo The signed app wasn't created. Check android\keystore.properties.
  goto :fail
)

REM ---- Collect the results ----
if exist "release" rmdir /s /q "release"
mkdir "release"
copy /y "%APK%" "release\LazyTap-%VERSION%.apk" >nul
copy /y "windows\installer-output\%SETUP%" "release\%SETUP%" >nul

echo.
echo ============================================================
echo  Done! In the "release" folder:
echo    LazyTap-%VERSION%.apk
echo    %SETUP%
echo  Attach both to the v%VERSION% release on GitHub, then Publish.
echo.
echo  Reminder: keep a backup of android\lazytap-release.jks and
echo  android\keystore.properties. Without them you can't update the app.
echo ============================================================
explorer "release"
pause
exit /b 0

:makeKey
echo.
echo ==== One-time setup: creating your app signing key ====
set "KEYPASS="
for /f "delims=" %%P in ('powershell -NoProfile -Command "[guid]::NewGuid().ToString('N')"') do set "KEYPASS=%%P"
if not defined KEYPASS (
  echo Couldn't create a password for the key.
  exit /b 1
)
if exist "android\lazytap-release.jks" (
  echo android\lazytap-release.jks already exists but android\keystore.properties is missing.
  echo Restore keystore.properties from your backup, or move the .jks away to make a new key.
  exit /b 1
)
keytool -genkeypair -keystore "android\lazytap-release.jks" -alias lazytap -keyalg RSA -keysize 2048 ^
  -validity 10000 -storepass "%KEYPASS%" -keypass "%KEYPASS%" -dname "CN=LazyTap, O=bigyancodes" >nul
if errorlevel 1 (
  echo Creating the signing key failed.
  exit /b 1
)
(
  echo # LazyTap release signing. NEVER upload this file. Back it up together with lazytap-release.jks.
  echo storeFile=lazytap-release.jks
  echo storePassword=%KEYPASS%
  echo keyAlias=lazytap
  echo keyPassword=%KEYPASS%
) > "android\keystore.properties"
set "KEYPASS="
echo Created android\lazytap-release.jks and android\keystore.properties (back them up!).
exit /b 0

:fail
echo.
echo Build failed - see the messages above. Need help? https://github.com/bigyancodes/lazytap/issues
pause
exit /b 1
