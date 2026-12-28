#!/bin/sh
# Builds RaceLink APK without Gradle: javac + aapt2 + d8 + zipalign + apksigner.
# Signal forwarding only (OBDLink MX+ + RaceBox Mini -> live.txt); no gauge assets.
# Defaults point at the toolchain already on this machine; override with JAVA_HOME / ANDROID_SDK.
set -eu
cd "$(dirname "$0")"

JAVA_HOME="${JAVA_HOME:-$HOME/workspace/build-android/jdk}"
ANDROID_SDK="${ANDROID_SDK:-$HOME/workspace/build-android/sdk}"
BT="$ANDROID_SDK/build-tools/29.0.3"
ANDROID_JAR="$ANDROID_SDK/platforms/android-29/android.jar"
OUT="${1:-$HOME/workspace/your_files/racelink-v3.1.0.apk}"
WORK=build
KEYSTORE=debug.keystore

export PATH="$JAVA_HOME/bin:$PATH"
rm -rf "$WORK"
mkdir -p "$WORK/classes" "$WORK/gen" "$WORK/assets"

if [ ! -f "$KEYSTORE" ]; then
    keytool -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android \
        -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi

# Resources (launcher icon) + manifest + assets + generated R.java
"$BT/aapt2" compile --dir res -o "$WORK/res.zip"
"$BT/aapt2" link -o "$WORK/unsigned.apk" -I "$ANDROID_JAR" \
    --manifest AndroidManifest.xml --java "$WORK/gen" \
    -A "$WORK/assets" "$WORK/res.zip" \
    --min-sdk-version 26 --target-sdk-version 31

javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$ANDROID_JAR" \
    -d "$WORK/classes" $(find src "$WORK/gen" -name '*.java')

"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 --output "$WORK" \
    $(find "$WORK/classes" -name '*.class')

# Add classes.dex to the apk, align, sign with the debug key
(cd "$WORK" && zip -q unsigned.apk classes.dex)
"$BT/zipalign" -f 4 "$WORK/unsigned.apk" "$WORK/aligned.apk"
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
    --out "$OUT" "$WORK/aligned.apk"
"$BT/apksigner" verify "$OUT"
ls -l "$OUT"
md5sum "$OUT" 2>/dev/null || md5 "$OUT"
