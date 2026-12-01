#!/usr/bin/env bash
# Use an ephemeral signing identity for a side-by-side trial; never read release secrets.
set -euo pipefail
umask 077
[[ "${GITHUB_ACTIONS:-}" == true && "${GITHUB_EVENT_NAME:-}" == workflow_dispatch && "${GITHUB_REF:-}" == refs/heads/wetype-native-digit-prototype ]]
[[ "$PWD" == "${GITHUB_WORKSPACE:?}/modules/wetype-60201" && "${WETYPE_NATIVE_TRIAL:-}" == true ]]
shopt -s nullglob
inputs=(build/outputs/apk/release/*-unsigned.apk)
[[ ${#inputs[@]} == 1 && -f "${inputs[0]}" ]]
root="${RUNNER_TEMP:?}/wetype-60201-native-trial"
mkdir -m 700 -- "$root"
private=$(mktemp -d -- "$RUNNER_TEMP/wetype-trial-sign.XXXXXXXX")
[[ -d "$private" && "$(realpath -- "$private")" == "$RUNNER_TEMP"/wetype-trial-sign.* ]]
clean() {
    [[ "$(realpath -- "${private:?}")" == "$RUNNER_TEMP"/wetype-trial-sign.* ]] || return
    rm -f -- "$private/trial.p12" "$private/aligned.apk"
    rmdir -- "$private"
}
trap clean EXIT
trial_pass=$(openssl rand -hex 24)
export trial_pass
keytool -genkeypair -keystore "$private/trial.p12" -storetype PKCS12 -alias native-trial \
  -keyalg RSA -keysize 2048 -validity 365 -dname 'CN=WeType Native Trial,OU=Temporary GitHub Actions Build' \
  -storepass:env trial_pass -keypass:env trial_pass -noprompt
name=wetype-gridfont-native-trial-2-60201.apk
apk="$root/$name"
tools="${ANDROID_HOME:?}/build-tools/36.0.0"
"$tools/zipalign" -P 16 -f 4 "${inputs[0]}" "$private/aligned.apk"
"$tools/apksigner" sign --ks "$private/trial.p12" --ks-type PKCS12 --ks-key-alias native-trial \
  --ks-pass env:trial_pass --key-pass env:trial_pass --v2-signing-enabled true --v3-signing-enabled true \
  --v4-signing-enabled false --out "$apk" "$private/aligned.apk"
unset trial_pass
"$tools/zipalign" -c -P 16 4 "$apk"
certs=$("$tools/apksigner" verify --verbose --print-certs "$apk")
[[ "$certs" == *'Verified using v2 scheme (APK Signature Scheme v2): true'* ]]
mapfile -t digests < <(awk '/^Signer #[0-9]+ certificate SHA-256 digest:/ {print tolower($NF)}' <<< "$certs")
[[ ${#digests[@]} == 1 && "${digests[0]}" =~ ^[0-9a-f]{64}$ && "${digests[0]}" != "$(< SIGNING-CERT-SHA256.txt)" ]]
python3 -B ci/verify_apk.py "$apk" --native-trial
printf '%s\n' "${digests[0]}" > "$root/SIGNING-CERT-SHA256.txt"
(cd "$root" && sha256sum -- "$name" > SHA256SUMS.txt && sha256sum --check --strict SHA256SUMS.txt)
printf '\nIsolated native trial (not an update to the installed module): `%s`; certificate SHA-256 `%s`.\n' "$name" "${digests[0]}" >> "${GITHUB_STEP_SUMMARY:?}"
