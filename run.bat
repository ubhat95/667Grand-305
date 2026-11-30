@echo off
rem Starts the home server (Stash and any other apps). Leave this window open.
cd /d "%~dp0"
javac -encoding UTF-8 -nowarn -d build -cp "lib\*" src\*.java
if errorlevel 1 (
  echo.
  echo Could not build. Is Java 21 or newer installed? https://adoptium.net
  pause
  exit /b 1
)
java --enable-native-access=ALL-UNNAMED -cp "build;lib\*" HomeServer %*
pause
