#!/bin/sh
# Gets the latest version: stops the server, pulls from GitHub, builds and starts again.
cd "$(dirname "$0")" || exit 1
./stop.sh
git checkout main && git pull || { echo "git pull failed. Fix the problem above, then run ./start.sh."; exit 1; }
./start.sh
