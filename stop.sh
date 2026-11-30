#!/bin/sh
# Stops the home server cleanly, so everything is saved.
cd "$(dirname "$0")" || exit 1
ls host/target/host-*.jar >/dev/null 2>&1 || { echo "Home server is not running."; exit 0; }
. scripts/classpath.sh
java -cp "$CP" home.HomeServer --stop
