#!/bin/sh
# Compile the split Java classes, then start the server.
set -eu
cd "$(dirname "$0")"
mkdir -p build/classes
if command -v javac >/dev/null 2>&1; then
    javac -encoding UTF-8 -d build/classes src/main/java/*.java
else
    java com.sun.tools.javac.Main -encoding UTF-8 -d build/classes src/main/java/*.java
fi
exec java -cp build/classes Main "$@"
