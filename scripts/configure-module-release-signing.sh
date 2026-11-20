#!/usr/bin/env bash
set +x
set -euo pipefail
umask 077

repo=gkeyes/LSPosed-Modules
backup_dir=${1:?Pass an absolute directory for the encrypted PKCS12 backups}
[[ "$backup_dir" == /* && -d "$backup_dir" ]]
[[ $(gh api user --jq .login) == gkeyes ]]
[[ $(gh api "repos/$repo" --jq .permissions.admin) == true ]]

trap 'unset MODULE_STORE_PASSWORD repeat' EXIT
for module in HAPTIC WETYPE; do
  key="$backup_dir/$module-release.p12"
  pin_name="${module}_RELEASE_CERT_SHA256"
  key_name="${module}_RELEASE_KEYSTORE_BASE64"
  password_name="${module}_RELEASE_STORE_PASSWORD"
  pinned=$(gh api --method GET "repos/$repo/actions/variables" --paginate \
    --jq ".variables[] | select(.name == \"$pin_name\") | .value")
  secrets=$(gh secret list --repo "$repo" --json name --jq '.[].name')
  if [[ ! -f "$key" ]] && { [[ -n "$pinned" ]] || grep -Fxq "$key_name" <<< "$secrets" || grep -Fxq "$password_name" <<< "$secrets"; }; then
    echo "$module already has signing configuration. Supply its existing backup." >&2
    exit 1
  fi

  IFS= read -rs -p "$module key password: " MODULE_STORE_PASSWORD
  printf '\n'
  export MODULE_STORE_PASSWORD
  if [[ ! -f "$key" ]]; then
    [[ ${#MODULE_STORE_PASSWORD} -ge 20 ]]
    IFS= read -rs -p "Repeat $module key password: " repeat
    printf '\n'
    [[ "$MODULE_STORE_PASSWORD" == "$repeat" ]]
    unset repeat
    keytool -genkeypair -storetype PKCS12 -keystore "$key" -alias release \
      -keyalg RSA -keysize 3072 -validity 10950 -dname "CN=gkeyes $module Release" \
      -storepass:env MODULE_STORE_PASSWORD -keypass:env MODULE_STORE_PASSWORD
  fi
  fingerprint=$(keytool -exportcert -storetype PKCS12 -keystore "$key" -alias release \
    -storepass:env MODULE_STORE_PASSWORD | openssl dgst -sha256 -r | awk '{print $1}')
  [[ "$fingerprint" =~ ^[a-f0-9]{64}$ ]]
  if [[ -n "$pinned" ]]; then
    [[ "$pinned" == "$fingerprint" ]] || { echo "$module certificate mismatch." >&2; exit 1; }
  else
    gh variable set "$pin_name" --repo "$repo" --body "$fingerprint"
  fi
  if ! grep -Fxq "$key_name" <<< "$secrets"; then
    base64 < "$key" | tr -d '\r\n' | gh secret set "$key_name" --repo "$repo"
  fi
  if ! grep -Fxq "$password_name" <<< "$secrets"; then
    printf '%s' "$MODULE_STORE_PASSWORD" | gh secret set "$password_name" --repo "$repo"
  fi
  unset MODULE_STORE_PASSWORD
done

gh workflow run module-releases.yml --ref main --repo "$repo"
