#!/bin/sh
# Builds every app fresh and starts the home server in the background.
cd "$(dirname "$0")" || exit 1
. scripts/classpath.sh
if ls host/target/host-*.jar >/dev/null 2>&1 && java -cp "$CP" home.HomeServer --status >/dev/null 2>&1; then
  echo "Home server is already running:"; java -cp "$CP" home.HomeServer --status; exit 0
fi
echo "Building..."
./mvnw -q -DskipTests clean package || { echo "Build failed. Is Java 21 or newer installed? https://adoptium.net"; exit 1; }
mkdir -p target
nohup java --enable-native-access=ALL-UNNAMED -cp "$CP" home.HomeServer "$@" > target/server.log 2>&1 &
echo "Starting..."
for i in $(seq 1 30); do
  sleep 1
  if java -cp "$CP" home.HomeServer --status >/dev/null 2>&1; then
    echo "Home server is running (log: target/server.log). Stop it with ./stop.sh."
    java -cp "$CP" home.HomeServer --status; exit 0
  fi
done
echo "The server did not start. See target/server.log."; exit 1
