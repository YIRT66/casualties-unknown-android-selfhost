#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK}"
: "${CU_KEYSTORE:?Path to the private signing keystore}"
: "${CU_STORE_PASS:?Set the keystore and key password}"
bt="${ANDROID_HOME}/build-tools/35.0.0"
platform="${ANDROID_HOME}/platforms/android-35/android.jar"
tmp=$(mktemp -d)
trap 'rm -r "$tmp"' EXIT
mkdir -p "$tmp"/{generated,classes,dex} bin
"$bt/aapt2" compile --dir res -o "$tmp/res.zip"
"$bt/aapt2" link -I "$platform" --manifest AndroidManifest.xml --java "$tmp/generated" -o "$tmp/plain.apk" "$tmp/res.zip"
javac --release 8 -Xlint:-options -encoding UTF-8 -classpath "$platform" -d "$tmp/classes" src/*.java "$tmp"/generated/com/yirt66/cu/account/R.java
java -cp "$bt/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 24 --lib "$platform" --output "$tmp/dex" "$tmp"/classes/com/yirt66/cu/account/*.class
(cd "$tmp/dex" && zip -q -0 "$tmp/plain.apk" classes.dex)
"$bt/zipalign" -f 4 "$tmp/plain.apk" "$tmp/aligned.apk"
apk=bin/CU-Account-1.0.0.apk
"$bt/apksigner" sign --ks "$CU_KEYSTORE" --ks-pass env:CU_STORE_PASS --ks-key-alias cu-account --out "$apk" "$tmp/aligned.apk"
"$bt/apksigner" verify --verbose --print-certs "$apk"
"$bt/zipalign" -c 4 "$apk"
sha256sum "$apk"
