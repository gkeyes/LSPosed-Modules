"""Pinned upstream inputs, no package installation. Python 3 standard library only."""
from pathlib import Path
import base64
import hashlib
import os
import re
import shutil
import subprocess
import tempfile
import urllib.parse
import urllib.request
import zipfile

T = Path(__file__).resolve().parent
ROOT = T.parent
CACHE = T / 'cache'
LIB = T / 'lib'
V = '102.0.0'
AARS = {  # SHA-256 from each publisher's Maven Central .module, not a local calculation.
    'api':       '423484a6e1807e7a423c4b88fcd8176d104318259d91791877fed88fe91479d0',
    'service':   'a665e4af4638924047f5d5cb610553e15bc2c0ea2ce64a27afb6dee257ff014c',
    'interface': '4e0b76d6050be1d3dc0d35525180ad7d9b60a47fd8d8fe1d18c2bdc840be9ddb',
}
CENTRAL = 'https://repo.maven.apache.org/maven2'
AOSP = 'https://android.googlesource.com/platform/prebuilts/fullsdk/platforms'
PLATFORM_COMMIT = 'f40140c79226b1a491c5c76c12c532a3e688418e'
PLATFORM_BLOB = '923bafccf73aef996495c559e919ad8be3cabd58'  # android-34/android.jar
# Google Maven official standalone D8/R8 jar; the build never invokes code shrinking.
R8_URL = 'https://dl.google.com/dl/android/maven2/com/android/tools/r8/8.7.18/r8-8.7.18.jar'
R8_HASH = 'c005831622e05397a450d640a016ab66c0c64342'  # upstream Maven .sha1
OFFLINE = False


def msg(s):
    print(s, flush=True)


def write_atomic(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    if path.is_file() and path.read_bytes() == data:
        return
    # Unique file inside the target directory; do not truncate a previous good build/cache.
    with tempfile.NamedTemporaryFile(dir=path.parent, prefix='.' + path.name + '.', delete=False) as f:
        tmp = Path(f.name)
        try:
            f.write(data)
            f.close()
            os.replace(tmp, path)
        finally:
            tmp.unlink(missing_ok=True)


def fetch(url, limit):
    if OFFLINE:
        raise RuntimeError(f'offline: no network allowed for {url}')
    host = urllib.parse.urlparse(url).hostname
    allowed = {'repo.maven.apache.org', 'android.googlesource.com', 'dl.google.com', 'storage.googleapis.com', 'ports.ubuntu.com'}
    if not url.startswith('https://') or host not in allowed:
        raise RuntimeError(f'not an allowed distribution URL: {url}')
    msg('GET ' + url)
    req = urllib.request.Request(url, headers={'User-Agent': 'FrameFit-Builder/1', 'Accept-Encoding': 'identity'})
    with urllib.request.urlopen(req, timeout=35) as r:
        final = urllib.parse.urlparse(r.geturl())
        if final.scheme != 'https' or final.hostname not in allowed:
            raise RuntimeError(f'unexpected distribution redirect: {r.geturl()}')
        if int(r.headers.get('Content-Length') or 0) > limit:
            raise RuntimeError(f'upstream exceeds byte budget: {url}')
        data = r.read(limit + 1)
    if len(data) > limit:
        raise RuntimeError(f'upstream exceeds byte budget: {url}')
    return data


def digest(data, kind='sha256'):
    if kind == 'git':
        return hashlib.sha1(b'blob ' + str(len(data)).encode('ascii') + b'\0' + data).hexdigest()
    return hashlib.new(kind, data).hexdigest()


def pinned(path, url, expected, *, kind='sha256', limit=8 << 20, b64=False):
    if path.exists():
        if not path.is_file() or digest(path.read_bytes(), kind) != expected:
            raise RuntimeError(f'cache checksum mismatch (no automatic replacement): {path}')
        return path
    raw = fetch(url, limit)
    data = base64.b64decode(raw, validate=True) if b64 else raw
    if digest(data, kind) != expected:
        raise RuntimeError(f'{kind} mismatch for {url}; not saving')
    write_atomic(path, data)
    msg(f'  {path.name}  {len(data):,} bytes  SHA-256 {digest(data)}')
    return path


def xposed():
    out = {}
    for k, sha in AARS.items():
        name = f'{k}-{V}.aar'
        aar = pinned(CACHE / name, f'{CENTRAL}/io/github/libxposed/{k}/{V}/{name}', sha, limit=100_000)
        jar = LIB / (aar.stem + '.jar')
        with zipfile.ZipFile(aar) as z:
            if z.testzip() is not None:
                raise RuntimeError(f'bad AAR: {aar}')
            write_atomic(jar, z.read('classes.jar'))
        out[k] = jar
    return out


def sdk_roots():
    return [Path(i) for i in (os.getenv('ANDROID_HOME'), os.getenv('ANDROID_SDK_ROOT'), '/usr/lib/android-sdk', str(Path.home() / 'Android/Sdk')) if i]


def platform():
    if os.getenv('ANDROID_JAR'):
        p = Path(os.environ['ANDROID_JAR']).resolve(strict=True)
    else:
        candidates = [p for s in sdk_roots() for p in s.glob('platforms/android-*/android.jar') if re.fullmatch(r'android-\d+', p.parent.name)]
        candidates = [p for p in candidates if int(p.parent.name[8:]) >= 34]
        candidates.sort(key=lambda p: (p.parent.name != 'android-34', -int(p.parent.name[8:])))
        p = candidates[0] if candidates else None
        if p is None:
            p = pinned(CACHE / 'android-34.jar', f'{AOSP}/+/{PLATFORM_COMMIT}/android-34/android.jar?format=TEXT', PLATFORM_BLOB,
                       kind='git', limit=60 << 20, b64=True)
    with zipfile.ZipFile(p) as z:
        for requisite in ('android/app/Activity.class', 'java/lang/Object.class', 'resources.arsc'):
            if requisite not in z.namelist():
                raise RuntimeError(f'{p} is not a complete Android SDK platform jar: missing {requisite}')
    return p


def bootpath(android):
    # The Android platform exposes MethodHandles but some SDKs omit the bootstrap
    # LambdaMetafactory; use the real AGP build-tools compile-time stub, not a host API.
    with zipfile.ZipFile(android) as z:
        if 'java/lang/invoke/LambdaMetafactory.class' in z.namelist():
            return str(android)
    opts = [p for s in sdk_roots() for p in sorted(s.glob('build-tools/*/core-lambda-stubs.jar'), reverse=True)]
    if not opts:
        url = ('https://android.googlesource.com/platform/prebuilts/sdk/+/'
               '3af7c93524be6f51e092b87b17f009f13ee98b43/tools/core-lambda-stubs.jar?format=TEXT')
        opts = [pinned(CACHE / 'core-lambda-stubs.jar', url, 'c9a69d1ab0662659a18cbaaa9959567adeb27944',
                       kind='git', limit=60000, b64=True)]
    return os.pathsep.join(map(str, (android, opts[0])))


def can_exec(cmd, env=None):
    try:
        return subprocess.run(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                              timeout=30, env=env).returncode == 0
    except (OSError, subprocess.TimeoutExpired):
        return False


def compiler(java):
    if os.getenv('JAVAC'):
        c = [os.environ['JAVAC']]
    elif shutil.which('javac'):
        c = [shutil.which('javac')]
    elif can_exec(java + ['-m', 'jdk.compiler/com.sun.tools.javac.Main', '-version']):
        c = java + ['-m', 'jdk.compiler/com.sun.tools.javac.Main']
    else:
        raise RuntimeError('need Java 17+ with javac or the jdk.compiler module; no JDK will be installed globally')
    return c


def dexer(java):
    if os.getenv('D8_JAR'):
        jar = Path(os.environ['D8_JAR']).resolve(strict=True)
        return java + ['-cp', str(jar), 'com.android.tools.r8.D8']
    if os.getenv('D8'):
        return [os.environ['D8']]
    native = shutil.which('d8')
    if native and can_exec([native, '--version']):
        return [native]
    jars = [p for s in sdk_roots() for p in sorted(s.glob('build-tools/*/lib/d8.jar'), reverse=True)]
    jars += sorted((ROOT.parent / 'tools/jadx/lib').glob('jadx-*-all.jar'), reverse=True)
    for p in jars:
        with zipfile.ZipFile(p) as z:
            if 'com/android/tools/r8/D8.class' not in z.namelist():
                continue
        cmd = java + ['-cp', str(p), 'com.android.tools.r8.D8']
        if can_exec(cmd + ['--version']):
            return cmd
    # Reuse an already verified matching cache; it is copied only after pin verification.
    local = CACHE / 'r8-8.7.18.jar'
    prior = ROOT.parent / 'local-sdk/r8.jar'
    if not local.exists() and prior.is_file() and digest(prior.read_bytes(), 'sha1') == R8_HASH:
        write_atomic(local, prior.read_bytes())
    jar = pinned(local, R8_URL, R8_HASH, kind='sha1', limit=64 << 20)
    return java + ['-cp', str(jar), 'com.android.tools.r8.D8']


if __name__ == '__main__':
    import sys
    OFFLINE = '--offline' in sys.argv or os.getenv('OFFLINE') == '1'
    for name, file in xposed().items():
        msg(f'{name}: {file}')
