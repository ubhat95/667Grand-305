@echo off
rem Stops the home server cleanly, so everything is saved.
setlocal EnableDelayedExpansion
cd /d "%~dp0"
if not exist host\target\host-*.jar (
  echo Home server is not running.
  goto :end
)
call scripts\classpath.bat
java -cp "!CP!" home.HomeServer --stop

:end
if /i not "%~1"=="nopause" pause
