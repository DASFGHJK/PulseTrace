#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
if [ -n "${JAVA_HOME:-}" ]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
mkdir -p build
tmp="$(mktemp -d build/test.XXXXXX)"
trap 'rm -rf "$tmp"' EXIT
javac -encoding UTF-8 -d "$tmp" app/src/main/java/cn/pulsetrace/mobile/Trace.java app/src/main/java/cn/pulsetrace/mobile/NativeReport.java tests/CoreTest.java tests/NativeReportTest.java
java -cp "$tmp" cn.pulsetrace.mobile.CoreTest
java -cp "$tmp" cn.pulsetrace.mobile.NativeReportTest
bash tests/debug.sh
