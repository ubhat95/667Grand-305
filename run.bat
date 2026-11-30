@echo off
rem Starts the home server and every app in the apps folder. Leave this window open.
setlocal EnableDelayedExpansion
cd /d "%~dp0"
if exist build rmdir /s /q build
mkdir build
for /r host\src %%f in (*.java) do (set "f=%%f" & echo "!f:\=/!">>build\sources.txt)
for /r apps %%f in (*.java) do (set "f=%%f" & echo "!f:\=/!">>build\sources.txt)
javac -encoding UTF-8 -nowarn -d build -cp "lib\*" @build\sources.txt
if errorlevel 1 (
  echo.
  echo Could not build. Is Java 21 or newer installed? https://adoptium.net
  pause
  exit /b 1
)
java --enable-native-access=ALL-UNNAMED -cp "build;lib\*" home.HomeServer %*
pause
