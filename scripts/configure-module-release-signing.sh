#!/usr/bin/env bash
set +x
set -euo pipefail
umask 077

# 用法：MODULES="HAPTIC WETYPE" WORKFLOW=module-releases.yml \
#         scripts/configure-module-release-signing.sh <backup_dir>
# 默认配置 HAPTIC/WETYPE 并触发 module-releases.yml；传 MODULES/WORKFLOW 可复用给别的发布工作流。
repo=gkeyes/LSPosed-Modules
backup_dir=${1:?Pass an absolute directory for the encrypted PKCS12 backups}
[[ "$backup_dir" == /* && -d "$backup_dir" ]]
[[ $(gh api user --jq .login) == gkeyes ]]
[[ $(gh api "repos/$repo" --jq .permissions.admin) == true ]]
read -r -a modules <<< "${MODULES:-HAPTIC WETYPE}"
workflow=${WORKFLOW:-module-releases.yml}

trap 'unset MODULE_STORE_PASSWORD' EXIT
for module in "${modules[@]}"; do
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

  password_file="$backup_dir/$module-release.password"
  if [[ -f "$password_file" ]]; then
    MODULE_STORE_PASSWORD=$(<"$password_file")
  elif [[ -f "$key" ]]; then
    IFS= read -rs -p "$module key password: " MODULE_STORE_PASSWORD
    printf '\n'
  else
    MODULE_STORE_PASSWORD=$(openssl rand -hex 32)
    (set -o noclobber; printf '%s\n' "$MODULE_STORE_PASSWORD" > "$password_file")
  fi
  export MODULE_STORE_PASSWORD
  if [[ ! -f "$key" ]]; then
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

gh workflow run "$workflow" --ref main --repo "$repo"
