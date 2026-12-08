#!/usr/bin/env bash
# 微信防撤回 · LSPosed module build (no Gradle): aapt2 + javac + d8 + zipalign + apksigner
#
# Required environment:
#   ANDROID_JAR    platform android.jar (android-29 is enough; the code uses no newer API)
#   R8_JAR         r8.jar containing com.android.tools.r8.D8 (or a build-tools d8 wrapper)
# Optional:
#   AAPT2, ZIPALIGN, APKSIGNER_JAR, KEYSTORE, KS_PASS, KEY_ALIAS, OUT_DIR
set -euo pipefail

cd "$(dirname "$0")"

: "${ANDROID_JAR:?set ANDROID_JAR to a platform android.jar}"
: "${R8_JAR:?set R8_JAR to an r8.jar}"
AAPT2="${AAPT2:-aapt2}"
ZIPALIGN="${ZIPALIGN:-zipalign}"
APKSIGNER_JAR="${APKSIGNER_JAR:-}"
LIBXPOSED="${LIBXPOSED:-$PWD/libs/libxposed-api-102.jar}"
OUT_DIR="${OUT_DIR:-$PWD/dist}"
KEYSTORE="${KEYSTORE:-}"
KS_PASS="${KS_PASS:-}"
KEY_ALIAS="${KEY_ALIAS:-wxnorerecall}"

VERSION="$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' AndroidManifest.xml)"
APK_NAME="${APK_NAME:-wxnorerecall-v${VERSION}}"

BUILD=build
rm -rf "$BUILD"
mkdir -p "$BUILD/gen" "$BUILD/classes" "$BUILD/dex" "$OUT_DIR"

echo "[1/6] aapt2 compile"
"$AAPT2" compile --dir res -o "$BUILD/res.zip"

echo "[2/6] aapt2 link"
"$AAPT2" link --manifest AndroidManifest.xml -I "$ANDROID_JAR" \
    --java "$BUILD/gen" -o "$BUILD/unsigned.apk" "$BUILD/res.zip"

echo "[3/6] javac"
find src -name '*.java' | LC_ALL=C sort > "$BUILD/sources.txt"
javac --release 17 -encoding UTF-8 -Xlint:-options \
    -cp "$ANDROID_JAR:$LIBXPOSED" -d "$BUILD/classes" @"$BUILD/sources.txt"

echo "[4/6] d8"
find "$BUILD/classes" -name '*.class' | LC_ALL=C sort > "$BUILD/classes.txt"
java -cp "$R8_JAR" com.android.tools.r8.D8 --debug --min-api 26 \
    --lib "$ANDROID_JAR" --classpath "$LIBXPOSED" \
    --output "$BUILD/dex" @"$BUILD/classes.txt"

echo "[5/6] package (dex + META-INF/xposed)"
python3 - "$BUILD/unsigned.apk" "$PWD/META-INF/xposed" <<'PY'
import os, sys, zipfile
apk, meta = sys.argv[1], sys.argv[2]
dex_dir = os.path.join(os.path.dirname(apk), 'dex')
with zipfile.ZipFile(apk, 'a', zipfile.ZIP_DEFLATED) as z:
    for f in sorted(os.listdir(dex_dir)):
        if f.endswith('.dex'):
            z.write(os.path.join(dex_dir, f), f)
    for root, _, files in os.walk(meta):
        for f in sorted(files):
            full = os.path.join(root, f)
            rel = os.path.relpath(full, meta).replace('\\', '/')
            z.write(full, 'META-INF/xposed/' + rel)
PY

echo "[6/6] align + sign"
"$ZIPALIGN" -f 4 "$BUILD/unsigned.apk" "$BUILD/aligned.apk"
if [ -z "$KEYSTORE" ]; then
    cp -f "$BUILD/aligned.apk" "$OUT_DIR/$APK_NAME-unsigned.apk"
    echo "unsigned: $OUT_DIR/$APK_NAME-unsigned.apk"
    exit 0
fi
: "${APKSIGNER_JAR:?set APKSIGNER_JAR when signing}"
java -jar "$APKSIGNER_JAR" sign --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" \
    --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
    --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
    --out "$OUT_DIR/$APK_NAME.apk" "$BUILD/aligned.apk"
java -jar "$APKSIGNER_JAR" verify --print-certs "$OUT_DIR/$APK_NAME.apk" | head -3
ls -l "$OUT_DIR/$APK_NAME.apk"
