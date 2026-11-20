#!/usr/bin/env bash
# Run interactively on a trusted computer. No credentials are printed or committed.
set +x
set -euo pipefail
umask 077
repo=gkeyes/LSPosed-Modules
if [[ $# != 1 || $1 != /* || $1 != *.p12 ]]; then
  printf 'Usage: bash %s /absolute/path/to/offline-release-backup.p12\n' "$0" >&2
  exit 2
fi
key=$1
pin_file="$(dirname -- "${BASH_SOURCE[0]}")/../SIGNING-CERT-SHA256.txt"
[[ -f "$key" ]] || { echo 'Supply the existing release signing backup.' >&2; exit 2; }
for tool in gh keytool openssl awk base64 tr; do
  command -v "$tool" >/dev/null || { printf 'Missing command: %s\n' "$tool" >&2; exit 2; }
done
[[ -d "${key%/*}" && ! -L "$key" ]] || { echo 'Use an existing private backup directory and a regular key file.' >&2; exit 2; }
[[ $(gh api --hostname github.com user --jq .login) == gkeyes ]] || { echo 'Sign in as gkeyes with gh auth login --hostname github.com --web.' >&2; exit 2; }
[[ $(gh api --hostname github.com "repos/$repo" --jq '.permissions.admin') == true ]] || { echo 'Repository administration permission is required.' >&2; exit 2; }
secrets=$(gh api --hostname github.com --paginate "repos/$repo/actions/secrets" --jq '.secrets[].name')
pin=$(gh api --hostname github.com --paginate "repos/$repo/actions/variables" --jq '.variables[] | select(.name == "RELEASE_CERT_SHA256") | .value')
has_secret() { [[ $'\n'"$secrets"$'\n' == *$'\n'"$1"$'\n'* ]]; }
if [[ -z "$pin" ]] && { has_secret RELEASE_KEYSTORE_BASE64 || has_secret RELEASE_STORE_PASSWORD; }; then
  echo 'Signing Secrets already exist without a certificate pin. Inspect the existing release configuration first.' >&2
  exit 2
fi
if [[ -n "$pin" && ! -f "$key" ]]; then
  echo 'A certificate is already pinned. Supply the matching offline backup; no replacement key was generated.' >&2
  exit 2
fi
if [[ -e "$key" && ! -f "$key" ]]; then
  echo 'The key path is not a regular file.' >&2
  exit 2
fi
trap 'unset RELEASE_STORE_PASSWORD confirm key_base64' EXIT
IFS= read -rs -p 'Existing key password: ' RELEASE_STORE_PASSWORD; printf '\n'
export RELEASE_STORE_PASSWORD
key_entry=$(keytool -J-Duser.language=en -list -v -keystore "$key" -storetype PKCS12 \
  -alias themeimport -storepass:env RELEASE_STORE_PASSWORD | awk '/^Entry type:/ {print $3}')
[[ "$key_entry" == PrivateKeyEntry ]] || { echo 'The alias themeimport does not contain a private key.' >&2; exit 2; }
fingerprint=$(keytool -exportcert -keystore "$key" -storetype PKCS12 -alias themeimport \
  -storepass:env RELEASE_STORE_PASSWORD | openssl dgst -sha256 -r | awk '{print tolower($1)}')
[[ "$fingerprint" =~ ^[0-9a-f]{64}$ ]] || { echo 'Invalid certificate fingerprint.' >&2; exit 2; }
[[ "$fingerprint" == "$(tr -d ':[:space:]' < "$pin_file" | tr 'A-F' 'a-f')" ]] || { echo 'Backup differs from the published signing certificate.' >&2; exit 2; }
if [[ -z "$pin" ]]; then
  gh variable set RELEASE_CERT_SHA256 --repo "$repo" --body "$fingerprint"
else
  normalized=$(printf '%s' "$pin" | tr -d ':[:space:]' | tr 'A-F' 'a-f')
  [[ "$normalized" == "$fingerprint" ]] || { echo 'Key does not match the pinned release certificate.' >&2; exit 2; }
fi
if ! has_secret RELEASE_KEYSTORE_BASE64; then
  key_base64=$(base64 < "$key" | tr -d '\r\n')
  [[ -n "$key_base64" && ${#key_base64} -lt 48000 ]]
  printf '%s' "$key_base64" | gh secret set RELEASE_KEYSTORE_BASE64 --repo "$repo"
  unset key_base64
fi
if ! has_secret RELEASE_STORE_PASSWORD; then
  printf '%s' "$RELEASE_STORE_PASSWORD" | gh secret set RELEASE_STORE_PASSWORD --repo "$repo"
fi
unset RELEASE_STORE_PASSWORD
printf 'Certificate SHA-256: %s\nKeep the offline backup and password safe.\n' "$fingerprint"
printf 'Run: gh workflow run theme-release.yml --ref main --repo %s\n' "$repo"
