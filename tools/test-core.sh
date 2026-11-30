#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
kotlinc core/src/main/kotlin/org/yamabell/core/Engine.kt core/src/test/kotlin/org/yamabell/core/Smoke.kt -include-runtime -d "$tmp/test.jar"
java -jar "$tmp/test.jar"
