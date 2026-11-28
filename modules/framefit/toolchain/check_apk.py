"""Static checks against the signed APK itself, not strings in source or a DEX string pool."""
import hashlib
import re
import struct
import zipfile
import zlib
from pathlib import Path

APP_ID = 'dev.framefit.gravity'
XMETA = 'META-INF/xposed/'

def require(ok, why):
    if not ok:
        raise ValueError(why)


def dex_defs(data):
    require(re.fullmatch(rb'dex\n0[0-9]{2}\x00', data[:8]), 'invalid DEX magic/version')
    u32 = lambda n: struct.unpack_from('<I', data, n)[0]
    require(len(data) == u32(32) and u32(40) == 0x12345678, 'invalid DEX size/endian tag')
    require(hashlib.sha1(data[32:]).digest() == data[12:32], 'invalid DEX SHA-1')
    require(zlib.adler32(data[12:]) == u32(8), 'invalid DEX Adler-32')
    ns, so, nt, to = struct.unpack_from('<IIII', data, 56)
    nc, co = struct.unpack_from('<II', data, 96)
    require(so + 4 * ns <= len(data) and to + 4 * nt <= len(data) and co + 32 * nc <= len(data), 'invalid DEX tables')
    defs = set()
    for i in range(nc):
        typ = u32(co + 32 * i)
        require(typ < nt, 'invalid class_def index')
        si = u32(to + 4 * typ)
        require(si < ns, 'invalid descriptor index')
        j = u32(so + 4 * si)
        for _ in range(5):
            b = data[j]; j += 1
            if b < 128:
                break
        else:
            raise ValueError('invalid string length in DEX')
        # All required libxposed and app class names here use ASCII descriptors.
        desc = data[j:data.index(0, j)].decode('ascii', errors='backslashreplace')
        require(desc not in defs, f'duplicate class_def {desc}')
        defs.add(desc)
    return defs


def metadata_lines(text):
    return [v.strip() for v in text.decode('utf-8').splitlines() if v.strip() and not v.lstrip().startswith(('#', '!'))]


def inspect(apk):
    result = {}
    with zipfile.ZipFile(apk) as z:
        require(z.testzip() is None, 'APK ZIP CRC error')
        names = z.namelist()
        require(len(names) == len(set(names)), 'duplicate ZIP entries in APK')
        require(not any(s.endswith(('.class', '.jar', '.aar', '.jks', '.p12', '.keystore', '.java')) for s in names), 'embedded compiler/archive/key material')
        require('assets/xposed_init' not in names, 'unexpected legacy entry')
        require(z.read('AndroidManifest.xml')[:4] == b'\x03\x00\x08\x00', 'Manifest is not compiled binary XML')
        if 'resources.arsc' in names:
            require(z.read('resources.arsc')[:2] == b'\x02\x00', 'invalid resource table header')
            require(z.getinfo('resources.arsc').compress_type == zipfile.ZIP_STORED, 'resources.arsc must be stored for modern Android')
        entries = metadata_lines(z.read(XMETA + 'java_init.list'))
        require(entries == [APP_ID + '.FrameFitModule'], 'wrong modern module entry')
        props = dict(item.split('=', 1) for item in metadata_lines(z.read(XMETA + 'module.prop')))
        require(props.get('minApiVersion') == props.get('targetApiVersion') == '102' and props.get('staticScope') == 'true', 'modern API/scope properties incorrect')
        scope = metadata_lines(z.read(XMETA + 'scope.list'))
        require(scope == ['system'], f'wrong static scope.list for this module: {scope!r}')
        result['xposed'] = {'java_init': entries, 'scope': scope, 'module': props}
        result['resource_table'] = 'resources.arsc' in names
        dex = sorted(s for s in names if re.fullmatch(r'classes(?:[2-9]|[1-9]\d+)?\.dex', s))
        require('classes.dex' in dex, 'missing primary DEX')
        found = set()
        for n in dex:
            d = dex_defs(z.read(n))
            require(not (found & d), 'duplicate class definitions across DEX files')
            found |= d
        require(not any(s.startswith(('Ldev/framefit/gravity/EdgeShift', 'Ldev/framefit/gravity/EdgePolicy')) for s in found),
                'retired scale shift must not be in the candidate')
        require(not any(s.startswith(('Ldev/framefit/gravity/Trace', 'Ldev/framefit/gravity/LayoutWitness',
                                      'Ldev/framefit/gravity/TestPanel')) for s in found),
                'retired recording, witness or test panel must not be in the release')
        programs = [APP_ID + '.SettingsActivity', APP_ID + '.GateDecision',
                    APP_ID + '.FullFragmentProof', APP_ID + '.FullFragmentGravity', APP_ID + '.PortraitAdmission',
                    APP_ID + '.PortraitPolicy', APP_ID + '.GravityPolicy', *entries,
                    'io.github.libxposed.service.XposedProvider',
                    'io.github.libxposed.service.XposedService', 'io.github.libxposed.service.XposedServiceHelper',
                    'io.github.libxposed.service.IXposedService', 'io.github.libxposed.service.IXposedService$Stub']
        for cls in programs:
            require('L' + cls.replace('.', '/') + ';' in found, 'missing DEX definition: ' + cls)
        require(not any(s.startswith(('Lio/github/libxposed/api/', 'Lde/robv/android/xposed/', 'Landroid/')) for s in found), 'compile-only API/platform was packaged')
        result['dex'] = dex
        result['class_count'] = len(found)
        result['required_classes'] = programs
    result['sha256'] = hashlib.sha256(Path(apk).read_bytes()).hexdigest()
    result['bytes'] = Path(apk).stat().st_size
    return result
