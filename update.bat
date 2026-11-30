@echo off
rem Gets the latest version: stops the server, pulls from GitHub, builds and starts again.
cd /d "%~dp0"
call stop.bat nopause
echo.
echo Getting the latest version...
git checkout main
git pull
if errorlevel 1 (
  echo.
  echo git pull failed. Fix the problem above, then run start.bat.
  pause
  exit /b 1
)
echo.
call start.bat
