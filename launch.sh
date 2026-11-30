#!/bin/sh
# Launches the home server with the code you have now: stops any running server,
# builds everything from scratch, and starts it in the background (log: target/server.log).
# To stop: java -cp ... home.HomeServer --stop, or end the java process.
cd "$(dirname "$0")" || exit 1
. scripts/classpath.sh
# Stop without using the old build (an old build would start a server instead of stopping).
if [ -f target/server.properties ]; then
  port=$(sed -n 's/^port=//p' target/server.properties); token=$(sed -n 's/^token=//p' target/server.properties)
  curl -s -m 3 -X POST -H "X-Token: $token" "http://127.0.0.1:$port/_server/stop" >/dev/null 2>&1; sleep 2
  pid=$(sed -n 's/^pid=//p' target/server.properties)
  if [ -n "$pid" ] && ps -p "$pid" -o args= 2>/dev/null | grep -q home.HomeServer; then kill "$pid"; sleep 1; fi
  rm -f target/server.properties
fi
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
