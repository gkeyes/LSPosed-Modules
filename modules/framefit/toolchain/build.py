#!/usr/bin/env python3
"""A small host CLI for an Android application without Gradle/plugin downloads."""
import argparse
import json
import os
from pathlib import Path
import re
import shlex
import shutil
import struct
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET
import zipfile

import deps
from deps import ROOT, msg, write_atomic
from host import host
from check_apk import APP_ID, XMETA, require, inspect

BUILD = ROOT / 'build'
MAIN = ROOT / 'app/src/main'
MAN = MAIN / 'AndroidManifest.xml'
FINAL = BUILD / 'framefit-gravity.apk'
UNSIGNED = BUILD / 'framefit-unsigned.apk'
NS = '{http://schemas.android.com/apk/res/android}'
# Pin the release expected by verification, independently of the manifest passed to AAPT.
RELEASE_NAME, RELEASE_CODE = '2.7.1', 30

def run(argv, env=None, *, capture=False):
    argv = [str(a) for a in argv]
    msg('+ ' + shlex.join(argv))  # Secrets are never arguments; only their environment/key file names appear here.
    p = subprocess.run(argv, env=env, cwd=ROOT, stdout=subprocess.PIPE if capture else None,
                       stderr=subprocess.STDOUT if capture else None, text=capture)
    if p.returncode:
        if p.stdout: print(p.stdout, file=sys.stderr)
        raise subprocess.CalledProcessError(p.returncode, argv)
    if capture:
        return p.stdout


def java():
    p = os.getenv('JAVA') or shutil.which('java')
    if not p: raise RuntimeError('Java runtime 17+ required')
    return [p, '-XX:-UsePerfData', '-Dfile.encoding=UTF-8', '-Duser.language=en', '-Duser.country=US',
            '-Duser.timezone=UTC', '-Djava.io.tmpdir=' + str(BUILD / 'tmp')]


def toolset(j):
    libs = deps.xposed()
    android = deps.platform()
    hc = host(j)
    cc = deps.compiler(j)
    d8 = deps.dexer(j)
    msg(f'Android platform: {android} SHA-256 {deps.digest(android.read_bytes())}')
    run(j + ['-version']); run(cc + ['-version']); run(d8 + ['--version']); run(hc['aapt2'] + ['version'], hc['env']); run(hc['signer'] + ['version'])
    return libs, android, hc, cc, d8


def read_manifest():
    m = ET.parse(MAN).getroot(); app = m.find('application'); sdk = m.find('uses-sdk')
    require(m.attrib.get('package') == APP_ID, 'manual AAPT link needs explicit package = ' + APP_ID)
    require(app is not None and sdk is not None, 'missing application or uses-sdk')
    minsdk = int(sdk.attrib[NS + 'minSdkVersion']); target = int(sdk.attrib[NS + 'targetSdkVersion'])
    require(26 <= minsdk <= target, 'libxposed runtime needs minSdk >= 26')
    require(any(p.attrib.get(NS + 'name') == 'io.github.libxposed.service.XposedProvider' and p.attrib.get(NS + 'authorities') == APP_ID + '.XposedService' and p.attrib.get(NS + 'exported') == 'true' for p in app.findall('provider')),
            'manual AAPT link needs libxposed service provider in application manifest')
    return m, minsdk, target


def zput(z, name, data, compression=zipfile.ZIP_DEFLATED):
    info = zipfile.ZipInfo(name, date_time=(2000, 1, 1, 0, 0, 0)); info.create_system = 3; info.external_attr = 0o100644 << 16
    z.writestr(info, data, compress_type=compression, compresslevel=6 if compression == zipfile.ZIP_DEFLATED else None)


def unit_test(j, cc, work):
    tests = ('PolicyTest', 'PortraitPolicyTest')
    srcs = [ROOT / 'tests' / (n + '.java') for n in tests]
    for src in srcs:
        if not src.is_file(): raise RuntimeError('missing pure-JVM test: ' + str(src))
    out = work / 'tests'; out.mkdir()
    # Pure host test runs on exactly this Java. Do not use --release (ct.sym is optional in headless distributions).
    run(cc + ['-proc:none', '-encoding', 'UTF-8', '-sourcepath', MAIN/'java', '-d', out, *srcs])
    for n in tests: run(j + ['-ea', '-cp', out, APP_ID + '.' + n])


def signing(j, signer, inp, out):
    env = os.environ.copy()
    # Updates must use the pinned release signer. Never generate/replace/chmod a key,
    # read a password into Python, copy credentials into the workspace, or echo a password.
    directory = env.get('FRAMEFIT_KEY_DIR')
    require(directory, 'release signer unavailable; will not generate a replacement')
    private = Path(directory).expanduser().resolve(strict=True)
    ks = private / 'framefit-local.p12'; secret = private / 'pass'; alias = 'framefit'
    require(ks.is_file() and secret.is_file(), 'original signing interface unavailable')
    # Our original PKCS#12 uses the same entry and store password. apksigner reuses the
    # store password when --key-pass is omitted. Its file: source is a line stream, not two reads.
    run(signer + ['sign', '--ks', ks, '--ks-key-alias', alias, '--ks-pass', 'file:'+str(secret),
                  '--v1-signing-enabled', 'false', '--v2-signing-enabled', 'true', '--v3-signing-enabled', 'true', '--v4-signing-enabled', 'false',
                  '--out', out, inp], env)


def verify_contents(hc, apk, work):
    """The same alignment, compiled manifest, ZIP, module metadata and DEX gates in both modes."""
    env = dict(hc['env'], LC_ALL='C')
    al = run(hc['align'] + ['-c', '-v', '4', apk], env, capture=True)
    if hc['aapt']:
        badging = run(hc['aapt'] + ['dump', 'badging', apk], env, capture=True)
        tree = run(hc['aapt'] + ['dump', 'xmltree', apk, 'AndroidManifest.xml'], env, capture=True)
    else:
        badging = run(hc['aapt2'] + ['dump', 'badging', apk], env, capture=True)
        tree = run(hc['aapt2'] + ['dump', 'xmltree', '--file', 'AndroidManifest.xml', apk], env, capture=True)
    require(re.search(r"(?m)^package: name='" + re.escape(APP_ID) + "'", badging), 'wrong compiled app ID')
    release_line = f"package: name='{APP_ID}' versionCode='{RELEASE_CODE}' versionName='{RELEASE_NAME}'"
    require(any(line.startswith(release_line) for line in badging.splitlines()), 'not the expected FrameFit release')
    require('io.github.libxposed.service.XposedProvider' in tree and APP_ID + '.XposedService' in tree and 'SettingsActivity' in tree,
            'missing compiled provider, authority, or settings Activity')
    require('.TraceStoreProvider' not in tree and APP_ID + '.trace' not in tree
                    and 'android.permission.DUMP' not in tree and 'TestPanel' not in tree,
            'release must not contain the retired recording or test panel')
    require('android.intent.category.LAUNCHER' not in tree and 'uses-permission' not in tree,
            'trace sink must not need a launcher or app-declared permission')
    require(all(s in tree for s in ('android.intent.action.MAIN', 'de.robv.android.xposed.category.MODULE_SETTINGS',
                                    'android.intent.action.APPLICATION_PREFERENCES')), 'module settings filter missing')
    require(not any(s in tree for s in ('android.intent.category.LAUNCHER', 'android.intent.category.LEANBACK_LAUNCHER',
                                        'E: activity-alias', 'E: uses-permission')), 'unexpected launcher entry, alias or permission')
    require('launchable-activity:' not in badging, 'unexpected launchable Activity')
    report = inspect(apk)
    report['launcher_entry'] = False
    report['package'] = APP_ID
    require(report['xposed']['module'].get('autoHotReload') == 'false', 'release must keep system reload policy')
    report['version_name'] = RELEASE_NAME; report['version_code'] = RELEASE_CODE
    report['zipalign_4'] = True
    report['manifest_badging'] = [s for s in badging.splitlines() if s.startswith(('package:', 'sdkVersion:', 'targetSdkVersion:', 'application-label:'))]
    for n, text in [('badging.txt', badging), ('manifest-tree.txt', tree), ('zipalign.txt', al)]:
        write_atomic(work/n, text.encode('utf-8'))
    return report


def verify_unsigned(hc, apk, work):
    # A failed apksigner verify is NOT evidence that an APK is unsigned. Reject v1
    # material and any v2/v3 signing block before running the same content checks.
    with apk.open('rb') as f, zipfile.ZipFile(f) as z:
        entries = z.infolist()
        require(entries and z.start_dir >= 16, 'empty or invalid APK ZIP')
        v1 = r'META-INF/(?:MANIFEST\.MF|SIG-[^/]*|[^/]+\.(?:SF|RSA|DSA|EC))'
        require(not any(re.fullmatch(v1, i.filename, re.I) for i in entries), 'input has JAR signing metadata')
        f.seek(z.start_dir - 16)
        require(f.read(16) != b'APK Sig Block 42', 'input has an APK Signing Block')
        # Do not let different ZIP readers choose a different directory in a prefixed/trailing archive.
        f.seek(-22, os.SEEK_END)
        end = f.read(22); size, start = struct.unpack_from('<II', end, 12)
        require(end[:4] == b'PK\x05\x06' and end[20:] == b'\0\0' and min(i.header_offset for i in entries) == 0
                and start == z.start_dir and start + size + 22 == f.tell(), 'expected a plain, comment-free APK ZIP')
        # Our seekable ZIP writer emits no data descriptors. zipalign pads *local*
        # extra fields. A gap after the last entry (even a damaged block) is not our format.
        last = max(entries, key=lambda i: i.header_offset)
        f.seek(last.header_offset)
        header = f.read(30)
        require(len(header) == 30 and header[:4] == b'PK\x03\x04' and not last.flag_bits & 8,
                'unexpected local ZIP header or data descriptor')
        name_len, extra_len = struct.unpack_from('<HH', header, 26)
        require(f.tell() + name_len + extra_len + last.compress_size == z.start_dir,
                'unexpected data between the last ZIP entry and central directory')
    report = verify_contents(hc, apk, work)
    report.update(signed=False, signature_schemes_verified=[])
    return report


def json_bytes(report):
    return (json.dumps(report, ensure_ascii=False, indent=2) + '\n').encode('utf-8')


def verify(hc, apk, work):
    signed = run(hc['signer'] + ['verify', '--verbose', '--print-certs', apk], capture=True)
    require(re.search(r'(?im)^Verified using v2 scheme[^:]*:\s*true\s*$', signed), 'no verified v2 APK signature')
    require(re.search(r'(?im)^Verified using v3 scheme[^:]*:\s*true\s*$', signed), 'no verified v3 APK signature')
    cert = re.search(r'(?im)^Signer #1 certificate SHA-256 digest:\s*([a-f0-9]{64})\s*$', signed)
    require(cert, 'missing signing certificate SHA-256')
    expected = (ROOT / 'SIGNING-CERT-SHA256.txt').read_text(encoding='ascii').strip()
    require(re.fullmatch('[0-9a-f]{64}', expected) and cert.group(1).lower() == expected,
            'APK signer does not match the pinned release certificate')
    require(re.search(r'(?im)^Number of signers:\s*1\s*$', signed), 'unexpected signer count')
    report = verify_contents(hc, apk, work)
    report.update(certificate_sha256=cert.group(1).lower(), signature_schemes_verified=['v2', 'v3'])
    write_atomic(work/'verification.json', json_bytes(report)); write_atomic(work/'signature.txt', signed.encode('utf-8'))
    msg('Static verification passed: ' + str(report['bytes']) + ' bytes; SHA-256 ' + report['sha256'])
    return report


def compile_aligned(j, tools, work):
    libs, android, hc, cc, d8 = tools; m, minsdk, target = read_manifest()
    unit_test(j, cc, work)
    classes = work/'classes'; dex = work/'dex'; gen = work/'gen'
    for p in (classes, dex, gen): p.mkdir()
    linked = work/'resources.apk'; unsigned = work/'unsigned.apk'; aligned = work/'aligned.apk'
    link = hc['aapt2'] + ['link', '-o', linked, '-I', android, '--manifest', MAN, '--java', gen, '--min-sdk-version', str(minsdk), '--target-sdk-version', str(target)]
    if NS+'versionCode' not in m.attrib: link += ['--version-code', '1']
    if NS+'versionName' not in m.attrib: link += ['--version-name', '1.0']
    res = MAIN/'res'
    if res.is_dir() and any(p.is_file() for p in res.rglob('*')):
        flat = work/'res.zip'; run(hc['aapt2']+['compile', '--dir', res, '-o', flat], hc['env']); link += [flat]
    run(link, hc['env'])
    sources = sorted((MAIN/'java').rglob('*.java')) + sorted(gen.rglob('*.java'))
    require(sources, 'no generated or application sources')
    # Android's platform stubs omit the private javac LambdaMetafactory bootstrap. Let the
    # host compiler emit javac's invokedynamic; D8 desugars lambdas for the Android target.
    # Android classes are real SDK stubs; neither SDK nor JDK classes are D8 program inputs.
    run(cc + ['-proc:none', '-g:source,lines', '-encoding', 'UTF-8', '-Xlint:-options', '-source', '8', '-target', '8',
              '-classpath', os.pathsep.join(map(str, (android, *libs.values()))), '-d', classes, *sources])
    app_jar = work/'program.jar'
    with zipfile.ZipFile(app_jar, 'x') as z:
        for p in sorted(classes.rglob('*.class')): zput(z, p.relative_to(classes).as_posix(), p.read_bytes())
    # Do not pass the API jar as a D8 program input. Binder AIDL and the service library ARE inputs.
    run(d8 + ['--release', '--min-api', str(minsdk), '--lib', android, '--classpath', libs['api'], '--output', dex, app_jar, libs['service'], libs['interface']])
    xr = MAIN/'resources'/'META-INF'/'xposed'; required = ('java_init.list', 'module.prop', 'scope.list')
    for s in required: require((xr/s).is_file(), 'modern Xposed metadata missing: '+s)
    with zipfile.ZipFile(linked) as za, zipfile.ZipFile(unsigned, 'x') as out:
        for i in za.infolist():
            if not i.is_dir(): zput(out, i.filename, za.read(i), zipfile.ZIP_STORED if i.filename=='resources.arsc' else i.compress_type)
        for p in sorted(dex.glob('classes*.dex')): zput(out, p.name, p.read_bytes(), zipfile.ZIP_STORED)
        for p in sorted(xr.iterdir()):
            if p.is_file(): zput(out, XMETA+p.name, p.read_bytes(), zipfile.ZIP_STORED)
        # Preserve the runtime dependency license if the project carries a redistributable copy.
        for p in sorted((MAIN/'resources'/'META-INF'/'licenses').glob('*')):
            if p.is_file(): zput(out, 'META-INF/licenses/'+p.name, p.read_bytes())
    run(hc['align'] + ['4', unsigned, aligned], hc['env'])
    return aligned


def publish_apk(apk, dest, report):
    # No fixed output is replaced until all checks for this artifact have succeeded.
    write_atomic(dest, apk.read_bytes())
    write_atomic(dest.with_suffix('.apk.sha256'), (report['sha256']+'  '+dest.name+'\n').encode('ascii'))
    msg('Verified APK: ' + str(dest) + '  SHA-256 ' + report['sha256'])


def sign_verified(j, hc, aligned, work):
    candidate = verify_unsigned(hc, aligned, work)  # No keystore/password interface before this succeeds.
    msg('Validated unsigned input SHA-256: ' + candidate['sha256'])
    signed = work/'signed.apk'
    signing(j, hc['signer'], aligned, signed)
    report = verify(hc, signed, work)
    publish_reports(work)
    publish_apk(signed, FINAL, report)


def publish_reports(work):
    for name in ('verification.json', 'badging.txt', 'manifest-tree.txt', 'signature.txt', 'zipalign.txt'):
        write_atomic(BUILD/name, (work/name).read_bytes())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('command', nargs='?', default='build', choices=('deps','prepare','test','build','unsigned','sign','verify'))
    parser.add_argument('--offline', action='store_true', help='refuse all network I/O')
    parser.add_argument('--apk', type=Path, help='signed APK for verify, or aligned unsigned APK for local sign')
    args = parser.parse_args()
    require(args.command in ('sign', 'verify') or not args.apk, '--apk is only valid with sign or verify')
    if args.command == 'sign':
        require(args.apk is not None, 'sign requires an explicit --apk <aligned unsigned APK>')
        require(os.getenv('GITHUB_ACTIONS') != 'true', 'sign is local only; use unsigned on GitHub Actions')
    deps.OFFLINE = args.command == 'sign' or args.offline or os.getenv('OFFLINE')=='1'
    os.umask(0o077); (BUILD/'tmp').mkdir(parents=True, exist_ok=True)
    if args.command=='deps':
        for k,v in deps.xposed().items(): msg(k+': '+str(v))
        return
    j = java()
    if args.command == 'prepare': toolset(j); return
    with tempfile.TemporaryDirectory(prefix='build-', dir=BUILD/'tmp') as workdir:
        work = Path(workdir)
        if args.command=='test': unit_test(j, deps.compiler(j), work)
        elif args.command=='verify':
            apk = (args.apk or FINAL).resolve(strict=True); verify(host(j), apk, work); publish_reports(work)
        elif args.command=='sign':
            apk = args.apk.resolve(strict=True)
            require(apk.is_file() and apk != FINAL.resolve(), 'sign requires a regular input separate from the output APK')
            # Sign the private snapshot we checked, never reopen a mutable download after verification.
            aligned = work/'aligned.apk'; shutil.copyfile(apk, aligned)
            sign_verified(j, host(j), aligned, work)
        else:
            tools = toolset(j); hc = tools[2]
            aligned = compile_aligned(j, tools, work)
            if args.command == 'unsigned':
                report = verify_unsigned(hc, aligned, work)
                write_atomic(BUILD/'verification-unsigned.json', json_bytes(report))
                publish_apk(aligned, UNSIGNED, report)
            else:
                sign_verified(j, hc, aligned, work)

if __name__ == '__main__':
    try: main()
    except (OSError, ValueError, RuntimeError, subprocess.CalledProcessError, zipfile.BadZipFile) as e:
        print('BUILD FAILED:', e, file=sys.stderr); sys.exit(1)
