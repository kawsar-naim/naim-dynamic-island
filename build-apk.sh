#!/usr/bin/env bash
set -euo pipefail

ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
BT="$ANDROID_HOME/build-tools/34.0.0"
ANDROID_JAR="$ANDROID_HOME/platforms/android-34/android.jar"
OUT_APK="${OUT_APK:-$PWD/Naim-Dynamic-Island.apk}"

rm -rf build/manual
mkdir -p build/manual/gen build/manual/classes build/manual/dex

"$BT/aapt2" compile --dir app/src/main/res -o build/manual/res.zip
"$BT/aapt2" link -o build/manual/unsigned.apk -I "$ANDROID_JAR" \
  --manifest app/src/main/AndroidManifest.xml \
  --rename-manifest-package com.naim.dynamicisland \
  --java build/manual/gen \
  --min-sdk-version 28 --target-sdk-version 34 \
  --version-code 2 --version-name 1.0.1 \
  build/manual/res.zip

find app/src/main/java build/manual/gen -name '*.java' > build/manual/sources.txt
javac -encoding UTF-8 -source 8 -target 8 -cp "$ANDROID_JAR" -d build/manual/classes @build/manual/sources.txt
find build/manual/classes -name '*.class' > build/manual/classes.txt
"$BT/d8" --release --lib "$ANDROID_JAR" --output build/manual/dex @build/manual/classes.txt

cp build/manual/unsigned.apk build/manual/with-dex.apk
(cd build/manual/dex && zip -q ../with-dex.apk classes.dex)
"$BT/zipalign" -p -f 4 build/manual/with-dex.apk build/manual/aligned.apk

if [[ -n "${SIGNING_KEYSTORE:-}" && -n "${KS_PASS:-}" ]]; then
  "$BT/apksigner" sign --ks "$SIGNING_KEYSTORE" --ks-key-alias "${KEY_ALIAS:-naim}" \
    --ks-pass env:KS_PASS --key-pass env:KS_PASS \
    --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false \
    --out "$OUT_APK" build/manual/aligned.apk
else
  cp build/manual/aligned.apk "$OUT_APK"
fi

"$BT/apksigner" verify --verbose "$OUT_APK"
"$BT/aapt" dump badging "$OUT_APK" | sed -n '1,30p'
