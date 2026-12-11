#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ZXING_JAR:?Set ZXING_JAR to the absolute path of Maven Central core-3.5.4.jar.}"
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -cp "$ZXING_JAR" -d "$out" \
  app/src/main/java/io/longtail/seeker/{ScanInput,QrText}.java mobile-core-tests/QrFixtureCheck.java
java -cp "$out:$ZXING_JAR" io.longtail.seeker.QrFixtureCheck "$@"
