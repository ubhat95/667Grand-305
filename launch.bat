@echo off
rem Launches the home server with the code you have now:
rem   1. stops any server that is already running (so the new code is used),
rem   2. builds everything from scratch,
rem   3. starts the server in its own minimized "Home server" window.
rem To stop the server, close that window.
setlocal EnableDelayedExpansion
cd /d "%~dp0"

echo Stopping any running home server...
rem This step uses only Windows tools, never the old build: an old build does not know
rem how to stop and would start a server instead.
if exist target\server.properties (
  for /f "usebackq eol=# tokens=1,* delims==" %%a in ("target\server.properties") do set "srv_%%a=%%b"
  if defined srv_token curl -s -m 3 -X POST -H "X-Token: !srv_token!" http://127.0.0.1:!srv_port!/_server/stop >nul 2>&1
  timeout /t 2 /nobreak >nul
)
rem End any Java program still holding port 8080 (an older server, or one that did not stop).
for /f "tokens=5" %%p in ('netstat -ano -p tcp ^| findstr /r /c:":8080 .*LISTENING"') do (
  tasklist /fi "PID eq %%p" /nh 2>nul | find /i "java" >nul && (
    taskkill /pid %%p /f >nul 2>&1
    echo   Ended an old server that was still running.
  )
)
if exist target\server.properties del /q target\server.properties

echo Building the latest code...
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
for /f "delims=" %%v in ('git log -1 "--format=%%h %%s" 2^>nul') do echo Running version: %%v
echo Home server is running in the minimized "Home server" window. Close that window to stop it.
java -cp "!CP!" home.HomeServer --status

:end
echo.
pause
