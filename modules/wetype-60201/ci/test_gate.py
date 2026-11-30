"""Runner-only red/green gate. A missing test, stale XML or a build error is not red."""
import hashlib
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
ENTRY = 'src/main/java/local/wetype/gridfont/v60201/Module60201.java'
CLASS = 'local.wetype.gridfont.v60201.Ime60201Test'
METHOD = 'productionImeEntryBuildsNumericSide'
CONTROL = CLASS + '#' + METHOD
ASSERTION = 'CURRENT_60201_IME_MUST_MOUNT_12_KEYS expected:<12> but was:<0>'
FLAG = re.compile(rb'(?m)^[ \t]*private static final boolean ENABLE_REGISTRATION = (true|false);[ \t]*\r?$')
REPORTS = Path('build/test-results/testDebugUnitTest')
GENERATED = {'.gradle', '.kotlin', 'build'}
FLAGS = ['--no-daemon', '--no-build-cache', '--no-configuration-cache', '--rerun-tasks', '--console=plain']


def require(ok, why):
    if not ok:
        raise SystemExit(why)


def snapshot(root):
    # Hash the complete checked-out project (not just the one test). Only root Gradle outputs
    # are excluded *after* execution. The runner checkout must not contain these at entry.
    files = {}
    for top in root.iterdir():
        if top.name in GENERATED:
            continue
        for path in [top, *(top.rglob('*') if top.is_dir() else ())]:
            require(not path.is_symlink(), f'Symlink is not an isolated build input: {path}')
            if path.is_file():
                files[path.relative_to(root).as_posix()] = hashlib.sha256(path.read_bytes()).hexdigest()
    return files


def digest(files):
    require(files, 'No inputs to fingerprint')
    h = hashlib.sha256()
    for name, value in sorted(files.items()):
        h.update(name.encode('utf-8') + b'\0' + bytes.fromhex(value))
    return h.hexdigest()


def fingerprints(files):
    return digest(files), digest({n: v for n, v in files.items() if n.startswith('src/test/')})


def checked_flag(root):
    data = (root / ENTRY).read_bytes()
    hits = list(FLAG.finditer(data))
    require(len(hits) == 1 and hits[0][1] == b'true', 'Need one enabled production registration declaration')
    return data, hits[0].span(1)


def reports(root):
    files = sorted((root / REPORTS).glob('TEST-*.xml'))
    require(files, f'No fresh test XML in {root / REPORTS}')
    cases = {}
    for report in files:
        suite = ET.parse(report).getroot()
        rows = suite.findall('testcase')
        require(suite.tag == 'testsuite' and len(rows) == int(suite.attrib['tests']), f'Invalid suite: {report}')
        for tag, attr in [('failure', 'failures'), ('error', 'errors'), ('skipped', 'skipped')]:
            count = sum(len(row.findall(tag)) for row in rows)
            require(count == int(suite.attrib[attr]), f'Inconsistent {attr}: {report}')
        for row in rows:
            key = row.attrib['classname'] + '#' + row.attrib['name']
            require(key not in cases, f'Duplicate XML case: {key}')
            cases[key] = row
    return files, cases


def red(original):
    with TemporaryDirectory(prefix='wetype-60201-control-', dir=os.environ['RUNNER_TEMP']) as work:
        twin = Path(work) / ROOT.name
        shutil.copytree(ROOT, twin)
        require(snapshot(twin) == original, 'Control differs before mutation')
        data, (start, end) = checked_flag(twin)
        mutated = data[:start] + b'false' + data[end:]
        (twin / ENTRY).write_bytes(mutated)  # The only change, in the disposable project only.
        expected_copy = dict(original)
        expected_copy[ENTRY] = hashlib.sha256(mutated).hexdigest()
        require(snapshot(twin) == expected_copy, 'Control differs outside the registration switch')

        command = ['gradle', *FLAGS, 'testDebugUnitTest', '--tests', CLASS + '.' + METHOD]
        failed_tasks = []
        with subprocess.Popen(command, cwd=twin, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                              encoding='utf-8', errors='replace') as gradle:
            for line in gradle.stdout:
                print(line, end='', flush=True)
                match = re.fullmatch(r'> Task (:\S+) FAILED', line.strip())
                if match:
                    failed_tasks.append(match[1])
            rc = gradle.wait()
        require(rc == 1 and failed_tasks == [':testDebugUnitTest'],
                f'Expected only the unit-test task to fail: exit {rc}, failed tasks {failed_tasks}')
        files, cases = reports(twin)
        require(len(files) == 1 and files[0].name == f'TEST-{CLASS}.xml' and set(cases) == {CONTROL},
                'Expected exactly the selected IME test, not another failure')
        case = cases[CONTROL]
        failures = case.findall('failure')
        require(len(failures) == 1 and case.find('error') is None and case.find('skipped') is None,
                'Expected one JUnit assertion failure')
        failure = failures[0]
        message = failure.get('message', '').removeprefix('java.lang.AssertionError: ')
        require(failure.get('type') == 'java.lang.AssertionError' and message == ASSERTION,
                f'Wrong control failure: {failure.attrib}')
        require(not list((twin / 'build/outputs/apk').glob('**/*.apk')), 'Red control assembled an APK')
        require(snapshot(twin) == expected_copy and snapshot(ROOT) == original, 'Inputs changed during red run')

    source, fixture = fingerprints(original)
    with open(os.environ['GITHUB_OUTPUT'], 'a', encoding='utf-8') as out:
        print(f'source_sha={source}\nfixture_sha={fixture}', file=out)
    note = f'Expected red: `{CONTROL}`, `java.lang.AssertionError: {ASSERTION}` (single registration switch off).'
    print(note)
    with open(os.environ['GITHUB_STEP_SUMMARY'], 'a', encoding='utf-8') as summary:
        print(note, file=summary)


def required_tests():
    # Explicit contract independent of the contents/names of the test sources.
    contract = {}
    for line in (ROOT / 'ci/required-tests.txt').read_text(encoding='utf-8').splitlines():
        if not line.strip() or line.startswith('#'):
            continue
        test, labels = line.split(maxsplit=1)
        require(re.fullmatch(r'local\.wetype\.gridfont\.v60201\.[\w.]+#\w+', test), f'Invalid test selector: {test}')
        require(test not in contract, f'Repeated selector in contract: {test}')
        contract[test] = set(labels.split(','))
    roles = {'entry', 'wrong-identity', 'touch-left', 'touch-right', 'root-switch', 'non-t9',
             'candidates', 'return', 'backspace-composing', 'backspace-plain', 'wide'}
    covered = {label for labels in contract.values() for label in labels}
    require(CONTROL in contract and roles <= covered, f'Incomplete required-test contract: {roles - covered}')
    return contract


def green(original):
    source, fixture = fingerprints(original)
    require((source, fixture) == (os.environ['RED_SOURCE_SHA'], os.environ['RED_FIXTURE_SHA']),
            'Green does not have the original enabled project and identical red fixture')
    contract = required_tests()
    subprocess.run(['gradle', *FLAGS, 'testDebugUnitTest', 'assembleRelease'], cwd=ROOT, check=True)
    require(snapshot(ROOT) == original, 'Green build altered source/fixture inputs')
    _, cases = reports(ROOT)
    for key, row in cases.items():
        require(all(row.find(tag) is None for tag in ('failure', 'error', 'skipped')), f'Not green: {key}')
    missing = contract.keys() - cases.keys()
    require(not missing, f'Required cases did not run: {sorted(missing)}')
    apks = list((ROOT / 'build/outputs/apk').glob('**/*.apk'))
    require(len(apks) == 1 and apks[0].parent.name == 'release' and apks[0].name.endswith('-unsigned.apk'),
            f'Expected one unsigned release and no debug output: {apks}')
    print(f'Green: {len(cases)} distinct passing cases; identical fixture SHA-256: {fixture}')
    with open(os.environ['GITHUB_STEP_SUMMARY'], 'a', encoding='utf-8') as summary:
        print(f'\nGreen: **{len(cases)} passing JVM fixture cases**; no skipped cases. Same `src/test` SHA-256 '
              f'as the red project: `{fixture}`. This is not a device/host test.\n', file=summary)
        for test, roles in contract.items():
            print(f'- `{test}` — {", ".join(sorted(roles))}', file=summary)


if __name__ == '__main__':
    require(os.environ.get('GITHUB_ACTIONS') == 'true', 'This control is for GitHub Actions only')
    require(ROOT == (Path(os.environ['GITHUB_WORKSPACE']) / 'modules/wetype-60201').resolve(), 'Wrong project root')
    require(len(sys.argv) == 2 and sys.argv[1] in ('red', 'green'), 'Usage: test_gate.py red|green')
    require(not any((ROOT / p).exists() for p in GENERATED), 'Non-pristine project (stale build data)')
    baseline = snapshot(ROOT)
    checked_flag(ROOT)
    (red if sys.argv[1] == 'red' else green)(baseline)
