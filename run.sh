#!/bin/sh
# Starts the home server (Stash and any other apps). Leave this window open.
cd "$(dirname "$0")" || exit 1
javac -encoding UTF-8 -nowarn -d build -cp "lib/*" src/*.java || { echo "Could not build. Is Java 21 or newer installed? https://adoptium.net"; exit 1; }
exec java --enable-native-access=ALL-UNNAMED -cp "build:lib/*" HomeServer "$@"
