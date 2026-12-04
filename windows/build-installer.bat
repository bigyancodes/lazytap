@echo off
REM Builds windows\installer-output\LazyTap-Setup-1.1.0.exe
REM You need: the .NET 10 SDK (you already have it) and Inno Setup 6 or newer (free):
REM   https://jrsoftware.org/isdl.php   or   winget install JRSoftware.InnoSetup
cd /d "%~dp0"

set "ISCC="
for %%P in (
  "%ProgramFiles(x86)%\Inno Setup 7\ISCC.exe"
  "%ProgramFiles%\Inno Setup 7\ISCC.exe"
  "%LocalAppData%\Programs\Inno Setup 7\ISCC.exe"
  "%ProgramFiles(x86)%\Inno Setup 6\ISCC.exe"
  "%ProgramFiles%\Inno Setup 6\ISCC.exe"
  "%LocalAppData%\Programs\Inno Setup 6\ISCC.exe"
) do if not defined ISCC if exist %%P set "ISCC=%%~P"
if not defined ISCC (
  echo Inno Setup isn't installed. Get it free from https://jrsoftware.org/isdl.php
  echo or run:  winget install JRSoftware.InnoSetup
  pause
  exit /b 1
)

echo [1/2] Building LazyTapAgent.exe...
call "%~dp0publish.bat" nopause
if errorlevel 1 (
  pause
  exit /b 1
)
REM publish.bat changes folder, so come back here.
cd /d "%~dp0"

echo.
echo [2/2] Building the installer...
echo Using %ISCC%
"%ISCC%" /Qp "%~dp0installer\LazyTap.iss"
if errorlevel 1 (
  echo.
  echo Installer build failed - copy the errors above and send them to Claude.
  pause
  exit /b 1
)
echo.
echo Done: windows\installer-output\LazyTap-Setup-1.1.0.exe
explorer "%~dp0installer-output"
pause
