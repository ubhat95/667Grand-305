#!/bin/sh
# Builds everything with Maven (via the wrapper) and starts the home server.
# Leave this window open while you use the apps. Ctrl+C stops it.
cd "$(dirname "$0")" || exit 1
./mvnw -q -DskipTests package || { echo "Build failed. Is Java 21 or newer installed? https://adoptium.net"; exit 1; }
CP="host/target/*:host/target/lib/*"
for a in apps/*/; do CP="$CP:${a}target/*:${a}target/lib/*"; done
exec java --enable-native-access=ALL-UNNAMED -cp "$CP" home.HomeServer "$@"
