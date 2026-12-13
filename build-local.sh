#!/usr/bin/env bash
# Android Java + NDK APK, no Gradle, Maven, network or external library required.
set -euo pipefail
cd "$(dirname "$0")"
if [ -n "${JAVA_HOME:-}" ]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
tools="$sdk/build-tools/35.0.0"
api="$sdk/platforms/android-35/android.jar"
if [[ -z "$sdk" || ! -f "$api" || ! -x "$tools/aapt2" ]]; then
  echo 'Set ANDROID_HOME to an Android SDK with platform 35 and build-tools 35.0.0.' >&2
  exit 1
fi
base="$PWD/build/local"
mkdir -p "$base"
tmp="$(mktemp -d "$base/temp.XXXXXX")"
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp"/{gen,classes,dex}
src=app/src/main
sed 's|<manifest |<manifest package="cn.pulsetrace.mobile" |' "$src/AndroidManifest.xml" > "$tmp/AndroidManifest.xml"
"$tools/aapt2" compile --dir "$src/res" -o "$tmp/resources.zip"
"$tools/aapt2" link -I "$api" --manifest "$tmp/AndroidManifest.xml" --java "$tmp/gen" \
  --min-sdk-version 29 --target-sdk-version 35 --version-code 4 --version-name 1.3.0 \
  -o "$tmp/app.apk" "$tmp/resources.zip"
ndk="${ANDROID_NDK_HOME:-$sdk/ndk/27.3.13750724}"
case "$(uname -s)" in
  Darwin) host=darwin-x86_64 ;;
  Linux) host=linux-x86_64 ;;
  *) echo "Use Android Studio or macOS/Linux" >&2; exit 1 ;;
esac
cc="$ndk/toolchains/llvm/prebuilt/$host/bin/clang++"
if [[ ! -x "$cc" ]]; then echo "Set ANDROID_NDK_HOME to NDK r27d" >&2; exit 1; fi
for abi in arm64-v8a armeabi-v7a x86_64 x86; do
  case "$abi" in
    arm64-v8a) triple=aarch64-linux-android ;;
    armeabi-v7a) triple=armv7a-linux-androideabi ;;
    x86_64) triple=x86_64-linux-android ;;
    x86) triple=i686-linux-android ;;
  esac
  mkdir -p "$tmp/lib/$abi"
  "$cc" --target="${triple}29" -shared -std=c++17 -O2 -fPIC -fvisibility=hidden \
    -fno-exceptions -fno-rtti -nostdlib++ -Wl,-z,max-page-size=16384 -Wl,--no-undefined \
    -Wl,-soname,libpulse_demo.so "$src/cpp/PulseDemo.cpp" "$src/cpp/PulseWorkflow.cpp" -o "$tmp/lib/$abi/libpulse_demo.so"
done
(cd "$tmp"; zip -q -0 app.apk lib/*/*.so)
javac -encoding UTF-8 -source 17 -target 17 -classpath "$api" -d "$tmp/classes" \
  "$tmp/gen"/cn/pulsetrace/mobile/*.java "$src"/java/cn/pulsetrace/mobile/*.java
jar cf "$tmp/code.jar" -C "$tmp/classes" .
"$tools/d8" --release --min-api 29 --lib "$api" --output "$tmp/dex" "$tmp/code.jar"
(cd "$tmp/dex"; zip -q -0 ../app.apk classes*.dex)
"$tools/zipalign" -P 16 -f 4 "$tmp/app.apk" "$tmp/aligned.apk"
key="${PULSE_KEYSTORE:-$PWD/local-test.p12}"
export PULSE_KEY_PASS="${PULSE_KEY_PASS:-android}"
if [[ ! -f "$key" ]]; then
  (umask 077; keytool -genkeypair -noprompt -keystore "$key" -storetype PKCS12 \
      -storepass:env PULSE_KEY_PASS -keypass:env PULSE_KEY_PASS -alias pulse -keyalg RSA \
      -keysize 2048 -validity 3650 -dname 'CN=PulseTrace Local Test')
fi
"$tools/apksigner" sign --ks "$key" --ks-key-alias pulse --ks-pass env:PULSE_KEY_PASS \
  --out "$tmp/PulseTrace.apk" "$tmp/aligned.apk"
"$tools/apksigner" verify --verbose "$tmp/PulseTrace.apk"
"$tools/zipalign" -c -P 16 4 "$tmp/PulseTrace.apk"
mv "$tmp/PulseTrace.apk" "$base/PulseTrace.apk"
echo "APK: $base/PulseTrace.apk"
