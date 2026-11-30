# Sets CP to the built host and apps. Sourced by start.sh and stop.sh.
CP="host/target/*:host/target/lib/*"
for a in apps/*/; do CP="$CP:${a}target/*:${a}target/lib/*"; done
