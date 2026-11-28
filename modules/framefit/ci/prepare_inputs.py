#!/usr/bin/env python3
"""Fetch the exact public SDK stub, D8 and Maven inputs for this module. No signing data."""
import hashlib
import os
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'toolchain'))
import deps

SDK_SHA256 = '6cea1df3efb77103ac3e2beb9bf4718964b0e0869ab16d39d29d5cbae1c147ad'
R8_SHA256 = '58366f77067207c39a17d469de7b05701d2877212a9c55201bcb0af43e59e903'


def materialize():
    sdk = deps.CACHE / 'android-34.jar'
    # A runner image may contain the exact reviewed SDK. Do not accept a different revision
    # merely because it lives in platforms/android-34/.
    if not sdk.exists():
        for root in deps.sdk_roots():
            p = root / 'platforms/android-34/android.jar'
            if p.is_file():
                data = p.read_bytes()
                if hashlib.sha256(data).hexdigest() == SDK_SHA256:
                    deps.write_atomic(sdk, data)
                    break
    url = f'{deps.AOSP}/+/{deps.PLATFORM_COMMIT}/android-34/android.jar?format=TEXT'
    deps.pinned(sdk, url, SDK_SHA256, limit=60 << 20, b64=True)
    r8 = deps.pinned(deps.CACHE / 'r8-8.7.18.jar', deps.R8_URL, R8_SHA256, limit=64 << 20)
    deps.xposed()  # Checks the Maven Central SHA-256 of all three 102.0.0 AARs.
    print(f'Android 34: {SDK_SHA256}\nD8 8.7.18: {R8_SHA256}', flush=True)
    return sdk, r8


if __name__ == '__main__':
    deps.OFFLINE = os.getenv('OFFLINE') == '1'
    materialize()
