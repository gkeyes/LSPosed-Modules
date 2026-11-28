#!/usr/bin/env python3
"""Record the exact commit and the actual contents of an unsigned hosted build."""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'build'
APK = OUT / 'framefit-unsigned.apk'

def sha(data):
    return hashlib.sha256(data).hexdigest()

if __name__ == '__main__':
    head = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip()
    if not re.fullmatch(r'[0-9a-f]{40}', head) or os.environ.get('GITHUB_SHA', head) != head:
        raise SystemExit('Build is not from the requested commit')
    with ZipFile(APK) as z:
        if z.testzip() or len(z.namelist()) != len(set(z.namelist())):
            raise SystemExit('Invalid APK archive')
        entries = {n: sha(z.read(n)) for n in sorted(z.namelist())}
    receipt = {'commit': head, 'run_id': os.environ.get('GITHUB_RUN_ID'),
               'run_attempt': os.environ.get('GITHUB_RUN_ATTEMPT'),
               'artifact': APK.name, 'apk_sha256': sha(APK.read_bytes()), 'entry_sha256': entries}
    (OUT / 'build-receipt.json').write_text(json.dumps(receipt, indent=2) + '\n', encoding='utf-8')
    print(f'{head}: {len(entries)} entries, unsigned SHA-256 {receipt["apk_sha256"]}')
