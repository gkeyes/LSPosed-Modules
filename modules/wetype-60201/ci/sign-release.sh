#!/usr/bin/env bash
# The only step with the release secrets. No Gradle code is run in this step.
set -euo pipefail
umask 077
[[ "${GITHUB_ACTIONS:-}" == true && "$PWD" == "${GITHUB_WORKSPACE:?}/modules/wetype-60201" ]]
: "${KEYSTORE:?Configure WETYPE_RELEASE_KEYSTORE_BASE64}"
: "${STORE_PASSWORD:?Configure WETYPE_RELEASE_STORE_PASSWORD}"
: "${EXPECTED:?Configure WETYPE_RELEASE_CERT_SHA256}"
pinned=$(< SIGNING-CERT-SHA256.txt)
[[ "$EXPECTED" =~ ^[0-9a-f]{64}$ && "$EXPECTED" == "$pinned" ]] || { echo 'Repository signing pin mismatch' >&2; exit 1; }

shopt -s nullglob dotglob
inputs=(build/outputs/apk/release/*-unsigned.apk)
[[ ${#inputs[@]} == 1 && -f "${inputs[0]}" ]]
release="${RUNNER_TEMP:?}/wetype-60201-release-3.0.3"
mkdir -m 700 -- "$release"  # Refuse an existing/stale artifact directory.
name=wetype-gridfont-3.0.3-60201.apk
apk="$release/$name"
private=$(mktemp -d -- "$RUNNER_TEMP/wetype-60201-sign.XXXXXXXX")
[[ "$private" == "$RUNNER_TEMP"/wetype-60201-sign.* ]]
trap 'rm -f -- "${private:?}/release.p12" "${private:?}/aligned.apk"; rmdir -- "$private"' EXIT
printf '%s' "$KEYSTORE" | base64 --decode > "$private/release.p12"
unset KEYSTORE
tools="${ANDROID_HOME:?}/build-tools/36.0.0"
"$tools/zipalign" -P 16 -f 4 "${inputs[0]}" "$private/aligned.apk"
"$tools/apksigner" sign --ks "$private/release.p12" --ks-type PKCS12 --ks-key-alias release \
    --ks-pass env:STORE_PASSWORD --key-pass env:STORE_PASSWORD \
    --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false \
    --out "$apk" "$private/aligned.apk"
unset STORE_PASSWORD
rm -f -- "${private:?}/release.p12"

# Verify the final *signed* bytes before making checksums or allowing upload.
"$tools/zipalign" -c -P 16 4 "$apk"
certs=$("$tools/apksigner" verify --verbose --print-certs "$apk")
grep -Fxq 'Verified using v2 scheme (APK Signature Scheme v2): true' <<< "$certs"
mapfile -t digests < <(awk '/^Signer #[0-9]+ certificate SHA-256 digest:/ {print tolower($NF)}' <<< "$certs")
[[ ${#digests[@]} == 1 && "${digests[0]}" == "$pinned" ]] || { echo 'Wrong APK signer' >&2; exit 1; }
python3 -B ci/verify_apk.py "$apk"
printf '%s\n' "${digests[0]}" > "$release/SIGNING-CERT-SHA256.txt"
(cd "$release" && sha256sum -- "$name" > SHA256SUMS.txt && sha256sum --check --strict SHA256SUMS.txt)
files=("$release"/*)
[[ ${#files[@]} == 3 && -f "$apk" && -f "$release/SHA256SUMS.txt" && -f "$release/SIGNING-CERT-SHA256.txt" ]]
printf '\nSigned release: `%s`; certificate SHA-256 `%s`.\n' "$name" "$pinned" >> "${GITHUB_STEP_SUMMARY:?}"
