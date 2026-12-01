@echo off
REM Makes a single LazyTapAgent.exe in windows\publish\ that you can copy anywhere.
REM The PC running it needs the free ".NET 10 Desktop Runtime" (not the full SDK).
cd /d "%~dp0LazyTap.Agent"
dotnet publish -c Release -r win-x64 --self-contained false -p:PublishSingleFile=true -o "..\publish"
if errorlevel 1 (
  echo Publish failed - send the errors to Claude.
) else (
  echo Done: windows\publish\LazyTapAgent.exe
)
pause
