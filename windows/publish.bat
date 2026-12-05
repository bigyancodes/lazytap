@echo off
REM Makes one LazyTapAgent.exe in windows\publish\ that runs on any 64-bit Windows 10/11 PC.
REM It's "self-contained": the PC does NOT need .NET installed.
cd /d "%~dp0LazyTap.Agent"
dotnet publish -c Release -r win-x64 --self-contained true ^
  -p:PublishSingleFile=true ^
  -p:IncludeNativeLibrariesForSelfExtract=true ^
  -p:EnableCompressionInSingleFile=true ^
  -p:DebugType=none ^
  -o "..\publish"
if errorlevel 1 (
  echo.
  echo Publish failed - see the errors above. Need help? https://github.com/bigyancodes/lazytap/issues
  if /i not "%~1"=="nopause" pause
  exit /b 1
)
echo.
echo Done: windows\publish\LazyTapAgent.exe
if /i not "%~1"=="nopause" pause
