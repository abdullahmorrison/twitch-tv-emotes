#!/usr/bin/env bash
# Compiles the emote engine with plain javac and runs the offline self-test.
set -euo pipefail
cd "$(dirname "$0")/.."
JSON_VER=20240303
mkdir -p .cache/libs build/test-classes
JAR=.cache/libs/json-$JSON_VER.jar
[ -f "$JAR" ] || curl -fsSL -o "$JAR" "https://repo1.maven.org/maven2/org/json/json/$JSON_VER/json-$JSON_VER.jar"
rm -rf build/test-classes build/stub-classes && mkdir -p build/test-classes build/stub-classes
javac --release 8 -Xlint:-options -d build/stub-classes $(find mod/src/teststubs -name '*.java')
javac --release 8 -Xlint:-options -cp "build/stub-classes:$JAR" -d build/test-classes $(find mod/src/main/java mod/src/test/java -name '*.java')
java -cp "build/test-classes:$JAR" tvemotes.SelfTest mod/src/test/resources
