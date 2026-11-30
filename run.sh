#!/bin/sh
# Starts the home server and every app in the apps folder. Leave this window open.
cd "$(dirname "$0")" || exit 1
rm -rf build && mkdir build
find host/src apps -name '*.java' | sed 's/.*/"&"/' > build/sources.txt
javac -encoding UTF-8 -nowarn -d build -cp "lib/*" @build/sources.txt || { echo "Could not build. Is Java 21 or newer installed? https://adoptium.net"; exit 1; }
exec java --enable-native-access=ALL-UNNAMED -cp "build:lib/*" home.HomeServer "$@"
