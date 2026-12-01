@echo off
REM Double-click to start the LazyTap Agent (needs the .NET 10 SDK).
cd /d "%~dp0LazyTap.Agent"
dotnet run -c Release
pause
