@echo off
rem Builds everything with Maven (via the wrapper) and starts the home server.
rem Leave this window open while you use the apps. Ctrl+C stops it.
setlocal EnableDelayedExpansion
cd /d "%~dp0"
call mvnw.cmd -q -DskipTests package
if errorlevel 1 (
  echo.
  echo Build failed. Is Java 21 or newer installed? https://adoptium.net
  pause
  exit /b 1
)
set "CP=host\target\*;host\target\lib\*"
for /d %%a in (apps\*) do set "CP=!CP!;%%a\target\*;%%a\target\lib\*"
java --enable-native-access=ALL-UNNAMED -cp "!CP!" home.HomeServer %*
pause
