#!/usr/bin/env bash
# Build only; never installs an APK or calls ADB. Invoke as: bash build.sh --help
set -euo pipefail
base="$(dirname -- "${BASH_SOURCE[0]}")"
exec python3 -B "$base/toolchain/build.py" "$@"
