@echo off
REM Builds and starts LazyTap Agent (needs the .NET 10 SDK). It appears in the system tray.
cd /d "%~dp0LazyTap.Agent"

REM Close any LazyTap Agent that's already running (old v0.1 console or the tray app),
REM otherwise Windows won't let the build replace LazyTapAgent.exe.
taskkill /im LazyTapAgent.exe /f >nul 2>&1
timeout /t 1 >nul

dotnet build -c Release --nologo -v q
if errorlevel 1 (
  echo.
  echo Build failed - see the errors above. Need help? https://github.com/bigyancodes/lazytap/issues
  pause
  exit /b 1
)
start "" "bin\Release\net10.0-windows10.0.19041.0\LazyTapAgent.exe"
echo LazyTap Agent started - look for the purple icon near the clock.
timeout /t 3 >nul
