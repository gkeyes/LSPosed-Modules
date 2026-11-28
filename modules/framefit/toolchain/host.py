"""Find native host tools; optionally unpack a small whitelist of Ubuntu packages locally."""
from pathlib import Path
import os
import platform
import re
import shutil
import subprocess
from deps import T, ROOT, CACHE, sdk_roots, can_exec, digest, pinned, write_atomic

PORTS = 'https://ports.ubuntu.com/ubuntu-ports/'
# Avoid a full SDK and the graphical default-jre dependency of the Debian apksigner launcher.
# We use its verified jar directly on the already installed headless Java runtime.
PACKAGES = ('aapt zipalign apksigner libapksig-java android-libaapt android-libandroidfw '
            'android-libbase android-liblog android-libbacktrace android-libcutils '
            'android-libutils android-libziparchive libprotobuf32t64 libzopfli1').split()


def private_ubuntu():
    if platform.machine() not in ('aarch64', 'arm64'):
        raise RuntimeError('provide AAPT2/ZIPALIGN/APKSIGNER for this host architecture')
    env = dict(os.environ, LC_ALL='C')
    apt = ['apt-cache', '-o', 'Dir::Cache::pkgcache=', '-o', 'Dir::Cache::srcpkgcache=', '--no-all-versions', 'show', *PACKAGES]
    records = subprocess.check_output(apt, env=env, text=True).split('\n\n')
    selected = {}
    for rec in records:
        d = dict(line.split(': ', 1) for line in rec.splitlines() if line and not line[0].isspace() and ': ' in line)
        if d.get('Package') not in PACKAGES or d.get('Origin') != 'Ubuntu' or d.get('Architecture') not in ('all', 'arm64'):
            continue
        filename, checksum = d.get('Filename', ''), d.get('SHA256', '')
        if not re.fullmatch(r'pool/[a-zA-Z0-9_./+~%-]+\.deb', filename) or '..' in filename or not re.fullmatch('[a-f0-9]{64}', checksum):
            continue
        selected[d['Package']] = (filename, checksum, int(d['Size']))
    if set(PACKAGES) != set(selected) or sum(v[2] for v in selected.values()) > 24 << 20:
        raise RuntimeError('Ubuntu 24.04 ARM64 signed APT indices required for the small native host-tool set; alternatively supply BUILD_TOOLS_ROOT')
    root = T / 'hostroot'
    root.mkdir(parents=True, exist_ok=True)
    for k in PACKAGES:
        rel, sha, size = selected[k]
        path = CACHE / 'debs' / Path(rel).name
        if not path.exists():
            # Earlier projects may already have apt's epoch-escaped cache name. Always verify it.
            for prior in (ROOT.parent / 'local-sdk/debs').glob(k + '_*.deb'):
                if prior.stat().st_size == size and digest(prior.read_bytes()) == sha:
                    write_atomic(path, prior.read_bytes())
                    break
        archive = pinned(path, PORTS + rel, sha, limit=size)
        subprocess.run(['dpkg-deb', '-x', str(archive), str(root)], check=True, env=env)
    return root


def prepared(root, java):
    b = root / 'usr/lib/android-sdk/build-tools/debian'
    lib = root / 'usr/lib/aarch64-linux-gnu'
    env = os.environ.copy()
    env['LD_LIBRARY_PATH'] = os.pathsep.join(str(i) for i in (lib / 'android', lib, root / 'usr/lib', env.get('LD_LIBRARY_PATH')) if i)
    paths = [b / 'aapt2', b / 'zipalign', root / 'usr/share/java/apksigner.jar']
    if not all(p.is_file() for p in paths) or not can_exec([str(paths[0]), 'version'], env):
        return None
    jars = str(paths[2]) + os.pathsep + str(root / 'usr/share/java/apksig.jar')
    signer = java + ['-cp', jars, 'com.android.apksigner.ApkSignerTool']
    if not can_exec(signer + ['version']):
        return None
    return {'aapt2': [str(paths[0])], 'aapt': [str(b / 'aapt')] if (b / 'aapt').is_file() else None,
            'align': [str(paths[1])], 'signer': signer, 'env': env}


def host(java):
    if os.getenv('BUILD_TOOLS_ROOT'):
        h = prepared(Path(os.environ['BUILD_TOOLS_ROOT']).resolve(), java)
        if h is None:
            raise RuntimeError('BUILD_TOOLS_ROOT does not provide working native tools and signing jars')
        return h
    # First try explicit platform tools or an existing SDK; reject non-native binaries via version probe.
    dirs = [p for s in sdk_roots() for p in sorted(s.glob('build-tools/*'), reverse=True) if p.is_dir()]
    def find(key, name):
        return os.getenv(key) or shutil.which(name) or next((str(b / name) for b in dirs if (b / name).is_file()), None)
    a, old, z, s = find('AAPT2', 'aapt2'), find('AAPT', 'aapt'), find('ZIPALIGN', 'zipalign'), find('APKSIGNER', 'apksigner')
    if os.getenv('APKSIGNER_JAR'):
        sig = java + ['-jar', os.environ['APKSIGNER_JAR']]
    else:
        sig = [s] if s else None
    if a and z and sig and can_exec([a, 'version']) and can_exec(sig + ['version']):
        return {'aapt2': [a], 'aapt': [old] if old else None, 'align': [z], 'signer': sig, 'env': os.environ.copy()}
    for root in (T / 'hostroot', ROOT.parent / 'local-sdk/hostroot'):
        h = prepared(root, java)
        if h is not None:
            return h
    h = prepared(private_ubuntu(), java)
    if not h:
        raise RuntimeError('extracted native tools do not run; check their architecture and shared-library dependencies')
    return h
