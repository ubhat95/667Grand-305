#!/bin/sh
# Launches the home server with the code you have now: stops any running server,
# builds everything from scratch, and starts it in the background (log: target/server.log).
# To stop: java -cp ... home.HomeServer --stop, or end the java process.
cd "$(dirname "$0")" || exit 1
. scripts/classpath.sh
if ls host/target/host-*.jar >/dev/null 2>&1; then java -cp "$CP" home.HomeServer --stop >/dev/null 2>&1; fi
echo "Building the latest code..."
./mvnw -q -DskipTests clean package || { echo "Build failed. Is Java 21 or newer installed? https://adoptium.net"; exit 1; }
mkdir -p target
nohup java --enable-native-access=ALL-UNNAMED -cp "$CP" home.HomeServer "$@" > target/server.log 2>&1 &
echo "Starting..."
for i in $(seq 1 30); do
  sleep 1
  if java -cp "$CP" home.HomeServer --status >/dev/null 2>&1; then
    echo "Running version: $(git log -1 --format='%h  %s' 2>/dev/null)"
    java -cp "$CP" home.HomeServer --status; exit 0
  fi
done
echo "The server did not start. See target/server.log."; exit 1
