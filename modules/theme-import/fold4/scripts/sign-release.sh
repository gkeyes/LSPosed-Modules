#!/usr/bin/env bash
set -euo pipefail
umask 077
if [[ $# != 3 ]]; then
  echo 'Usage: sign-release.sh UNSIGNED_APK THEME_KEYSTORE NEW_OUTPUT_DIRECTORY' >&2
  exit 2
fi
: "${THEME_STORE_PASSWORD:?Supply the theme keystore password through the environment}"
: "${BUILD_TOOLS:?Set BUILD_TOOLS to the Android SDK build-tools directory}"
input=$(realpath "$1")
key=$(realpath "$2")
dest=$3
root=$(cd "$(dirname "$0")/.." && pwd)
pin=$(<"$root/../18fold/SIGNING-CERT-SHA256.txt")
[[ "$pin" =~ ^[a-f0-9]{64}$ && ! -e "$dest" ]]
mkdir -p "$(dirname "$dest")"
temp=$(mktemp -d "$(dirname "$dest")/.fold4.XXXXXXXX")
trap 'rm -rf -- "$temp"' EXIT
mkdir "$temp/dist"
"$BUILD_TOOLS/aapt" dump badging "$input" > "$temp/badging"
python3 - "$input" "$temp/badging" "$root" > "$temp/version" <<'PY'
import re, sys, zipfile
from pathlib import Path

apk, badging, root = map(Path, sys.argv[1:])
metadata = badging.read_text()
package = re.search(r"^package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']+)'", metadata, re.M)
if not package or package[1] != 'io.github.gkeyes.themeimport.fold4' or not re.fullmatch(r'[1-9][0-9]*', package[2]) or not re.fullmatch(r'[0-9][A-Za-z0-9.-]*', package[3]):
    raise SystemExit('Unexpected package or version')
if re.search(r'^(application-debuggable|launchable-activity|uses-permission)', metadata, re.M):
    raise SystemExit('Unexpected debug flag, launcher or permission')
with zipfile.ZipFile(apk) as z:
    if z.testzip() or len(set(z.namelist())) != len(z.namelist()) or 'assets/xposed_init' in z.namelist():
        raise SystemExit('Unexpected APK structure')
    for name in ('module.prop','java_init.list','scope.list'):
        path = 'META-INF/xposed/' + name
        if z.read(path) != (root/'app/src/main/resources'/path).read_bytes():
            raise SystemExit('Unexpected ' + path)
print(package[3])
PY
version=$(<"$temp/version")
apk="theme-import-fold4-$version.apk"
"$BUILD_TOOLS/zipalign" -P 16 -f 4 "$input" "$temp/aligned.apk"
"$BUILD_TOOLS/apksigner" sign --ks "$key" --ks-type PKCS12 --ks-key-alias themeimport \
  --ks-pass env:THEME_STORE_PASSWORD --key-pass env:THEME_STORE_PASSWORD --v4-signing-enabled false \
  --out "$temp/dist/$apk" "$temp/aligned.apk"
unset THEME_STORE_PASSWORD
"$BUILD_TOOLS/zipalign" -c -P 16 4 "$temp/dist/$apk"
"$BUILD_TOOLS/apksigner" verify --verbose --print-certs "$temp/dist/$apk" > "$temp/cert"
actual=$(awk '/^Signer #[0-9]+ certificate SHA-256 digest:/ { print tolower($NF) }' "$temp/cert")
[[ "$actual" == "$pin" ]]
printf '%s\n' "$actual" > "$temp/dist/SIGNING-CERT-SHA256.txt"
(cd "$temp/dist" && sha256sum "$apk" > SHA256SUMS.txt)
mv -T "$temp/dist" "$dest"
