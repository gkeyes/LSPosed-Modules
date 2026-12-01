"""Check the signed APK itself, including definitions and type references in every DEX."""
import hashlib
import os
from pathlib import Path
import re
import struct
import subprocess
import sys
import xml.etree.ElementTree as ET
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
NAMESPACE = b'Llocal/wetype/gridfont/v60201/'
ENTRY = NAMESPACE + b'Module60201;'
OLD_IMPLEMENTATIONS = {
    b'Llocal/wetype/gridfont/Entry;', b'Llocal/wetype/gridfont/HostProfile;',
    b'Llocal/wetype/gridfont/ImeInputRoot;', b'Llocal/wetype/gridfont/NumberPad;',
    b'Llocal/wetype/gridfont/NumberPadStyle;', b'Llocal/wetype/gridfont/PlainT9Pane;',
    b'Llocal/wetype/gridfont/TopCandidates;',
}
META = {
    'META-INF/xposed/java_init.list': ['local.wetype.gridfont.v60201.Module60201'],
    'META-INF/xposed/scope.list': ['com.tencent.wetype'],
    'META-INF/xposed/module.prop': ['minApiVersion=102', 'targetApiVersion=102', 'staticScope=true'],
}


def require(ok, why):
    if not ok:
        raise SystemExit(why)


def check_manifest(apk, trial=False):
    analyzer = Path(os.environ['ANDROID_HOME']) / 'cmdline-tools/latest/bin/apkanalyzer'
    decoded = subprocess.check_output([analyzer, 'manifest', 'print', apk])
    m = ET.fromstring(decoded)
    a = '{http://schemas.android.com/apk/res/android}'
    app_id, name, code = ('local.wetype.gridfont.nativetrial3', '60201-native-diagnostics.3', 3) if trial else (
        'local.wetype.gridfont', '3.0.3-60201', 18)
    require(m.tag == 'manifest' and m.get('package') == app_id, 'Wrong application ID')
    require(m.get(a + 'versionName') == name and int(m.attrib[a + 'versionCode'], 0) == code,
            'Wrong signed version')
    apps = m.findall('application')
    require(len(apps) == 1 and all(apps[0].get(a + k, 'false') == 'false' for k in ('debuggable', 'testOnly')),
            'Expected a non-debuggable, non-test-only application')
    if trial:
        check_diagnostic_manifest(m, a, app_id, apps[0])


def check_diagnostic_manifest(m, a, app_id, app):
    permission_name = app_id + '.permission.DIAGNOSTICS'
    declared = m.findall('permission')
    require(len(declared) == 1 and declared[0].get(a + 'name') == permission_name
            and declared[0].get(a + 'protectionLevel') in ('signature', '0x2', '2'),
            'Diagnostic request permission must be signature only')
    requested = [item.get(a + 'name') for item in m if item.tag.startswith('uses-permission')]
    require(requested == [permission_name], 'Trial requests an unexpected Android permission')
    require(app.get(a + 'allowBackup') == 'false' and not app.findall('provider') and not app.findall('service')
            and not app.findall('activity-alias'), 'Unexpected external component or backup policy')
    prefix = 'local.wetype.gridfont.v60201.'
    activities, receivers = app.findall('activity'), app.findall('receiver')
    require(len(activities) == 1 and activities[0].get(a + 'name') == prefix + 'DiagnosticActivity'
            and activities[0].get(a + 'exported') == 'true', 'Missing diagnostic settings Activity')
    filters = activities[0].findall('intent-filter')
    require(len(filters) == 2 and all([x.get(a + 'name') for x in f.findall('action')]
            == ['android.intent.action.MAIN'] and not f.findall('data') for f in filters),
            'Diagnostic settings Activity can only be launched, not receive data')
    categories = {x.get(a + 'name') for f in filters for x in f.findall('category')}
    require(categories == {'android.intent.category.LAUNCHER', 'de.robv.android.xposed.category.MODULE_SETTINGS'},
            'Diagnostic launcher/settings category mismatch')
    require(len(receivers) == 1 and receivers[0].get(a + 'name') == prefix + 'DiagnosticResultReceiver'
            and receivers[0].get(a + 'exported') == 'false' and receivers[0].get(a + 'process') is None
            and not receivers[0].findall('intent-filter'), 'Diagnostic result must use a private in-app receiver')


def dex_types(data):
    # DEX header: string_ids (size/off @ 56), type_ids (@ 64), class_defs (@ 96).
    # Use type descriptors, including array element types, not arbitrary strings in method bodies.
    u32 = lambda pos: struct.unpack_from('<I', data, pos)[0]
    require(len(data) >= 112 and re.fullmatch(rb'dex\n0[0-9]{2}\x00', data[:8]), 'Not a standard DEX')
    require(u32(32) == len(data) and u32(36) == 112 and u32(40) == 0x12345678, 'Unsupported DEX header')

    def table(at, width):
        size, off = struct.unpack_from('<II', data, at)
        require(off + size * width <= len(data) and (not size or off >= 112), 'Invalid DEX table')
        return size, off

    ns, strings = table(56, 4)
    nt, types = table(64, 4)
    nc, classes = table(96, 32)
    descriptors = []
    for i in range(nt):
        idx = u32(types + 4 * i)
        require(idx < ns, 'Bad descriptor index')
        off = u32(strings + 4 * idx)
        # string_data_item starts with a ULEB128 UTF-16 length, then NUL-terminated MUTF-8.
        for _ in range(5):
            require(off < len(data), 'Truncated DEX string')
            off += 1
            if data[off - 1] < 128:
                break
        else:
            raise SystemExit('Malformed DEX string length')
        end = data.index(b'\0', off)
        descriptors.append(data[off:end])
    defined = set()
    for i in range(nc):
        idx = u32(classes + 32 * i)
        require(idx < nt, 'Bad class definition index')
        defined.add(descriptors[idx])
    require(len(defined) == nc, 'Duplicate DEX class definition')
    return {s.lstrip(b'[') for s in descriptors}, defined


def family(d):
    # Also catches inner classes and D8 lambdas belonging to an old/test top-level class.
    return d.split(b'$', 1)[0].removesuffix(b';') + b';'


def compiled_test_families():
    # Include package-private helper classes and synthetic host fixtures, not just names ending in Test.
    sentinel = Path('local/wetype/gridfont/v60201/Ime60201Test.class')
    roots = {p.parents[len(sentinel.parts) - 1] for p in (ROOT / 'build').rglob(sentinel.name)
             if p.parts[-len(sentinel.parts):] == sentinel.parts
             and ('debugUnitTest' in p.parts or 'compileDebugUnitTestJavaWithJavac' in p.parts)}
    require(roots, 'Missing compiled JVM fixture class directory for the verified green build')
    return {family(b'L' + p.relative_to(base).with_suffix('').as_posix().encode() + b';')
            for base in roots for p in base.rglob('*.class')}


def check_code(apk, trial=False):
    tests = compiled_test_families()
    defined, types = set(), set()
    with ZipFile(apk) as archive:
        names = archive.namelist()
        require(len(set(names)) == len(names), 'Duplicate APK entries')
        files = {name for name in names if not name.endswith('/')}
        require({n for n in files if n.startswith('META-INF/xposed/')} == META.keys(), 'Unexpected Xposed metadata')
        require('assets/xposed_init' not in files, 'Legacy Xposed entry packaged')
        for name, lines in META.items():
            require(archive.read(name).decode('utf-8').splitlines() == lines, f'Wrong signed {name}')
        dex = {n for n in files if n.lower().endswith('.dex')}
        expected = {'classes.dex'} | {f'classes{i}.dex' for i in range(2, len(dex) + 1)}
        require(dex == expected, f'Missing or unexpected DEX location: {dex}')
        embedded = {n for n in files if n.lower().endswith(('.apk', '.apks', '.jar', '.aar', '.class', '.so', '.zip'))}
        require(not embedded, f'Embedded payload outside release DEX: {sorted(embedded)}')
        for name in sorted(dex):
            type_ids, class_defs = dex_types(archive.read(name))
            require(not defined.intersection(class_defs), 'Duplicate class definitions across DEX files')
            defined.update(class_defs)
            types.update(type_ids)

    require(ENTRY in defined, 'Xposed entry is listed but not defined by the release DEX')
    mandatory = (b'NativeNumberInflation;', b'NativeNumberLease;', b'NativeNumberClip;', b'NativeSplitEditor;',
                 b'DiagnosticActivity;', b'DiagnosticResultReceiver;', b'DiagnosticBridge;',
                 b'DiagnosticTrace;') if trial else (b'SlotBoard;',)
    require(all(NAMESPACE + d in defined for d in mandatory), 'Expected module implementation missing in signed DEX')
    # type_ids includes owners, field/method types, bytecode type operands and arrays' element types.
    # family() also rejects nested, anonymous and D8 synthetic classes, even reference-only entries.
    forbidden = {NAMESPACE + b'SplitBoard;', NAMESPACE + b'InnerScreen;'}
    retired = {t for t in defined | types if family(t) in forbidden}
    require(not retired, f'Forced ordinary partition or physical-screen policy in release DEX: {sorted(retired)}')
    legacy = {t for t in types if family(t) in OLD_IMPLEMENTATIONS or
              (t.startswith(b'Llocal/wetype/gridfont/') and not t.startswith(NAMESPACE))}
    require(not legacy, f'Old/unversioned implementation descriptors in release DEX: {sorted(legacy)}')
    fixtures = {t for t in types if family(t) in tests or
                t.startswith((b'Lorg/junit/', b'Ljunit/', b'Lorg/robolectric/', b'Landroidx/test/'))}
    require(not fixtures, f'Test/fixture descriptors in release DEX: {sorted(fixtures)}')
    # D8 emits exactly this java.lang.Record compatibility marker for minSdk 26.
    # Do not permit any other compiler namespace class, test fixture or host class.
    compiler_markers = {b'Lcom/android/tools/r8/RecordTag;'} if trial else set()
    foreign = {d for d in defined if not d.startswith(NAMESPACE)} - compiler_markers
    require(not foreign, f'Classes outside this standalone module: {sorted(foreign)}')
    print(f'Signed manifest, API 102 metadata and {len(defined)} definitions across {len(dex)} DEX verified.')


if __name__ == '__main__':
    require(len(sys.argv) == 2 or (len(sys.argv) == 3 and sys.argv[2] == '--native-trial'),
            'Usage: verify_apk.py <signed.apk> [--native-trial]')
    apk = Path(sys.argv[1]).resolve(strict=True)
    check_manifest(apk, trial=len(sys.argv) == 3)
    check_code(apk, trial=len(sys.argv) == 3)
    with apk.open('rb') as stream:
        digest = hashlib.file_digest(stream, 'sha256').hexdigest()
    evidence = f'Verified signed APK `{apk.name}` ({apk.stat().st_size} bytes), SHA-256 `{digest}`.'
    print(evidence)
    if os.environ.get('GITHUB_STEP_SUMMARY'):
        with open(os.environ['GITHUB_STEP_SUMMARY'], 'a', encoding='utf-8') as summary:
            print(evidence, file=summary)
