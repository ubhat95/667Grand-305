@echo off
rem Builds every app fresh and starts the home server in its own (minimized) window.
setlocal EnableDelayedExpansion
cd /d "%~dp0"

if exist host\target\host-*.jar (
  call scripts\classpath.bat
  java -cp "!CP!" home.HomeServer --status >nul 2>&1
  if not errorlevel 1 (
    echo Home server is already running:
    java -cp "!CP!" home.HomeServer --status
    goto :end
  )
)

echo Building (a clean build every time, nothing to delete by hand)...
call mvnw.cmd -q -DskipTests clean package
if errorlevel 1 (
  echo.
  echo Build failed. Is Java 21 or newer installed? https://adoptium.net
  goto :end
)

call scripts\classpath.bat
start "Home server" /min java --enable-native-access=ALL-UNNAMED -cp "!CP!" home.HomeServer %*
echo Starting...
for /l %%i in (1,1,30) do (
  timeout /t 1 /nobreak >nul
  java -cp "!CP!" home.HomeServer --status >nul 2>&1
  if not errorlevel 1 goto :running
)
echo The server did not start. Open the "Home server" window on the taskbar to see why.
goto :end

:running
echo.
echo Home server is running in the minimized "Home server" window. Stop it with stop.bat.
java -cp "!CP!" home.HomeServer --status

:end
echo.
if /i not "%~1"=="nopause" pause
