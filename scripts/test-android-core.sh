#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -d "$out" \
  app/src/main/java/io/longtail/seeker/ScanInput.java mobile-core-tests/ScanInputCheck.java
java -cp "$out" io.longtail.seeker.ScanInputCheck
