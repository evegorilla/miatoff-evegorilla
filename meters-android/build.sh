#!/bin/sh
# Builds miatoff-meters-box.apk without Gradle: javac + aapt2 + d8 + zipalign + apksigner,
# modeled on ../bridge/build.sh. Meters UI assets are copied from ../meters at build time
# (index.html + the js it loads + fonts + sounds; no designer/tests/overview/home-menus).
# Defaults point at the toolchain already on this machine; override with JAVA_HOME / ANDROID_SDK.
set -eu
cd "$(dirname "$0")"

JAVA_HOME="${JAVA_HOME:-$HOME/workspace/build-leankey/toolchain}"
ANDROID_SDK="${ANDROID_SDK:-$HOME/workspace/build-leankey/sdk}"
BT="$ANDROID_SDK/build-tools/29.0.3"
ANDROID_JAR="$ANDROID_SDK/platforms/android-29/android.jar"
OUT="${1:-$HOME/workspace/your_files/miatoff-meters-box-v2.1.apk}"
WORK=build
KEYSTORE=debug.keystore

export PATH="$JAVA_HOME/bin:$PATH"
rm -rf "$WORK"
mkdir -p "$WORK/classes" "$WORK/gen" "$WORK/assets/meters/js" "$WORK/assets/meters/fonts" "$WORK/assets/meters/sounds"

# --- Meters assets (exactly what meters/index.html references) ---
cp ../meters/index.html "$WORK/assets/meters/"
for js in gauges car-profile units data power fx cyber y2077 custom-pages custom shiftsound app; do
    cp "../meters/js/$js.js" "$WORK/assets/meters/js/"
done
cp ../meters/fonts/*.ttf ../meters/fonts/OFL-*.txt "$WORK/assets/meters/fonts/"
cp ../meters/sounds/*.wav "$WORK/assets/meters/sounds/"

# Tire-pressure unit fix for the bundled copy only (repo files untouched):
# the tireP channel is bar (built-in TIRES page shows bar * 14.5038 psi), but the
# custom pages read the channel as psi directly. Convert in custom.js's value map.
python3 - "$WORK/assets/meters/js/custom.js" <<'PYEOF'
import sys
path = sys.argv[1]
src = open(path).read()
total = 0
for i in range(1, 5):
    old = "tireP%d: nul(v.tireP%d)" % (i, i)
    new = "tireP%d: nul(v.tireP%d == null ? null : v.tireP%d * 14.5038)" % (i, i, i)
    total += src.count(old)
    src = src.replace(old, new)
if total != 12:
    sys.exit("custom.js tireP patch: expected 12 sites, found %d" % total)
open(path, "w").write(src)
print("custom.js tireP bar->psi patch: 12 sites")
PYEOF

# Korea units for the bundled copy only: without a car profile the built-in
# styles fall back to metric L/100km, and custom pages default the same way.
# This fork's car is Korean, so AVG FUEL shows km/L (100 / L-per-100km).
cat > "$WORK/assets/meters/js/car-profile.js" <<'EOF'
/* MiatOff Meters (Android box): Korea display units; other profile parts
 * keep the built-in ND values (see meters/js/data.js carProfile()). */
window.MeterCarProfile = {"units":{"speed":"km/h","distance":"km","temperature":"C","power":"PS","torque":"Nm","consumption":"km/L"}};
EOF
python3 - "$WORK/assets/meters/js/custom.js" <<'PYEOF'
import sys
path = sys.argv[1]
src = open(path).read()
old = "units: { speed: 'km/h', distance: 'km', temperature: 'C', power: 'PS', torque: 'Nm', consumption: 'L/100km' } };"
new = "units: { speed: 'km/h', distance: 'km', temperature: 'C', power: 'PS', torque: 'Nm', consumption: 'km/L' } };"
if src.count(old) != 1:
    sys.exit("custom.js VEHICLE units patch: expected 1 site, found %d" % src.count(old))
open(path, "w").write(src.replace(old, new))
print("custom.js VEHICLE consumption patch: km/L")
PYEOF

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
