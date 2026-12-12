#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ -n "${JAVA_HOME:-}" ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
mkdir -p build
tmp="$(mktemp -d build/debug.XXXXXX)"
trap 'rm -rf "$tmp"' EXIT
cxx="${CXX:-c++}"
"$cxx" -std=c++17 -Wall -Werror -pthread -O2 app/src/main/cpp/PulseWorkflow.cpp -o "$tmp/flow"
"$cxx" -std=c++17 -Wall -Werror -DPT_DIAGNOSTICS=0 -Iapp/src/main/cpp -x c++ -o "$tmp/off" - <<'CPP'
#include "PulseSpans.hpp"
int main(){int a=0;PT_SCOPE(absent,"app.so");PT_INPUT(++a,0);PT_RESULT(0,++a,0);return a;}
CPP
"$tmp/off"
keytool -genkeypair -keyalg EC -groupname secp256r1 -alias local -keystore "$tmp/localhost.p12" \
    -storetype PKCS12 -storepass test-only -validity 2 -dname 'CN=localhost' -ext 'SAN=IP:127.0.0.1' -noprompt
javac -encoding UTF-8 -d "$tmp" app/src/main/java/cn/pulsetrace/mobile/PulseDebug.java tests/DebugTest.java
java -cp "$tmp" cn.pulsetrace.mobile.DebugTest "$tmp"
cp "$tmp/debug.csv" build/debug-example.csv
