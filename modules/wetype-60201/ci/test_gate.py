"""GitHub-runner gates. A build error, a skipped test or stale JUnit XML is never evidence."""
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
MODULE = Path('modules/wetype-60201')
BASE_REPO = '.wetype-300-baseline'
BASE_SHA = 'f001f1b41d35ec6c0ca58ca050c20383068491fb'
CLASS = 'local.wetype.gridfont.v60201.Ime60201Test'
IME = 'src/test/java/local/wetype/gridfont/v60201/Ime60201Test.java'
ENTRY = 'src/main/java/local/wetype/gridfont/v60201/Module60201.java'
WIDE = CLASS + '#productionImeEntryBuildsNumericSide'
OUTER = CLASS + '#roomyOuterScreenKeepsNativeNineKeys'
WIDE_ASSERTION = 'CURRENT_60201_IME_MUST_MOUNT_12_KEYS expected:<12> but was:<0>'
OUTER_ASSERTION = 'OUTER_SCREEN_MUST_KEEP_NATIVE_9_KEYS expected:<0> but was:<12>'
REPORTS = Path('build/test-results/testDebugUnitTest')
GENERATED = {'.gradle', '.kotlin', 'build'}
FLAGS = ['--no-daemon', '--no-build-cache', '--no-configuration-cache', '--rerun-tasks', '--console=plain']


def require(ok, why):
    if not ok:
        message = str(why).replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
        print("::error title=WeType gate::" + message, flush=True)
        raise SystemExit(why)


def summary(text):
    print(text, flush=True)
    with open(os.environ['GITHUB_STEP_SUMMARY'], 'a', encoding='utf-8') as out:
        print(text, file=out)


def outputs(**values):
    with open(os.environ['GITHUB_OUTPUT'], 'a', encoding='utf-8') as out:
        for name, value in values.items():
            print(f'{name}={value}', file=out)


def pristine(root):
    require(not any((root / p).exists() or (root / p).is_symlink() for p in GENERATED),
            f'Stale build data in {root}')


def snapshot(root):
    # Only Gradle's root output directories are excluded after a run. No other inputs may change.
    files = {}
    for top in root.iterdir():
        require(not top.is_symlink(), f'Symlink is not an isolated project input: {top}')
        if top.name in GENERATED:
            continue
        for path in [top, *(top.rglob('*') if top.is_dir() else ())]:
            require(not path.is_symlink(), f'Symlink is not an isolated project input: {path}')
            if path.is_file():
                files[path.relative_to(root).as_posix()] = hashlib.sha256(path.read_bytes()).hexdigest()
    return files


def checked_checkout(repo, expected_head):
    git = ['git', '-C', str(repo)]
    toplevel = subprocess.check_output([*git, 'rev-parse', '--show-toplevel'], text=True).strip()
    head = subprocess.check_output([*git, 'rev-parse', '--verify', 'HEAD'], text=True).strip()
    require(Path(toplevel).resolve() == repo and re.fullmatch('[0-9a-f]{40}', expected_head)
            and head == expected_head, f'Wrong checkout at {repo}: got {toplevel} @ {head}, expected {expected_head}')
    # Check each actual input against its committed Git blob, not just the branch name or index status.
    root = repo / MODULE
    tree = subprocess.check_output([*git, 'ls-tree', '-rz', f'{head}:{MODULE.as_posix()}'])
    committed = {}
    for entry in tree.split(b'\0'):
        if not entry:
            continue
        meta, name = entry.split(b'\t', 1)
        mode, kind, oid = meta.split()
        require(mode in (b'100644', b'100755') and kind == b'blob', f'Unexpected Git entry: {entry!r}')
        name = name.decode('utf-8')
        path = root / name
        require(path.is_file() and not path.is_symlink(), f'Missing committed file: {path}')
        data = path.read_bytes()
        blob = b'blob ' + str(len(data)).encode('ascii') + b'\0' + data
        require(hashlib.sha1(blob).hexdigest() == oid.decode('ascii'), f'Not the exact Git input: {path}')
        committed[name] = hashlib.sha256(data).hexdigest()
    require(IME in committed and snapshot(root) == committed, f'Missing or untracked inputs in {root}')
    return committed


def digest(files):
    require(files, 'No inputs to fingerprint')
    h = hashlib.sha256()
    for name, value in sorted(files.items()):
        h.update(name.encode('utf-8') + b'\0' + bytes.fromhex(value))
    return h.hexdigest()


def fixture_hash(files):
    return digest({n: v for n, v in files.items() if n.startswith('src/test/')})


def production_hash(files):
    # All non-test inputs, including production Java, manifest, resources AND build configuration.
    return digest({n: v for n, v in files.items() if not n.startswith('src/test/')})


def copy_inputs(source, target, files):
    # Start only from verified inputs, never from a previous Gradle run's output/compiled classes/XML.
    target.mkdir()
    for name in files:
        dest = target / name
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(source / name, dest)
    pristine(target)
    require(snapshot(target) == files, f'Not an exact clean copy of {source}')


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


def no_apk(root):
    apks = list((root / 'build/outputs').rglob('*.apk'))
    require(not apks, f'JVM-only run assembled an APK: {apks}')


def exact_red(twin, selector, assertion):
    pristine(twin)
    command = ['gradle', *FLAGS, 'testDebugUnitTest', '--tests', selector.replace('#', '.')]
    failed_tasks = []
    diagnostics = []
    with subprocess.Popen(command, cwd=twin, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                          encoding='utf-8', errors='replace') as gradle:
        for line in gradle.stdout:
            print(line, end='', flush=True)
            match = re.fullmatch(r'> Task (:\S+) FAILED', line.strip())
            if match:
                failed_tasks.append(match[1])
            if 'error:' in line.lower() or 'cannot find symbol' in line.lower() or 'does not override' in line.lower():
                diagnostics.append(line.strip())
        rc = gradle.wait()
    if not (rc == 1 and failed_tasks == [':testDebugUnitTest']):
        detail = '; compiler: ' + ' | '.join(diagnostics[-8:]) if diagnostics else ''
        require(False, f'Expected only the unit-test task to fail: exit {rc}, failed tasks {failed_tasks}{detail}')
    files, cases = reports(twin)
    require(len(files) == 1 and files[0].name == f'TEST-{CLASS}.xml' and set(cases) == {selector},
            f'Expected exactly {selector}, got {sorted(cases)}')
    case = cases[selector]
    failures = case.findall('failure')
    require(len(failures) == 1 and case.find('error') is None and case.find('skipped') is None,
            'Expected one JUnit assertion failure')
    failure = failures[0]
    message = failure.get('message', '').removeprefix('java.lang.AssertionError: ')
    require(failure.get('type') == 'java.lang.AssertionError' and message == assertion,
            f'Wrong control failure: {failure.attrib}')
    no_apk(twin)
    return f'`{selector}`: `{failure.attrib["type"]}: {message}`'


def registration(current):
    with TemporaryDirectory(prefix='wetype-301-registration-', dir=os.environ['RUNNER_TEMP']) as work:
        twin = Path(work) / ROOT.name
        copy_inputs(ROOT, twin, current)
        data = (twin / ENTRY).read_bytes()
        flag = rb'(?m)^[ \t]*private static final boolean ENABLE_REGISTRATION = (true|false);[ \t]*\r?$'
        hits = list(re.finditer(flag, data))
        require(len(hits) == 1 and hits[0][1] == b'true', 'Need exactly one enabled registration declaration')
        start, end = hits[0].span(1)
        changed = data[:start] + b'false' + data[end:]
        (twin / ENTRY).write_bytes(changed)
        expected = {**current, ENTRY: hashlib.sha256(changed).hexdigest()}
        require(snapshot(twin) == expected, 'Registration copy differs outside its one flag')
        observed = exact_red(twin, WIDE, WIDE_ASSERTION)
        require(snapshot(twin) == expected and snapshot(ROOT) == current, 'Inputs changed during registration red')
    summary(f'**Red 1 · registration off only** — {observed}. Current commit `{os.environ["GITHUB_SHA"]}`; '
            f'project SHA-256 `{digest(current)}`; src/test SHA-256 `{fixture_hash(current)}`; '
            f'current Ime60201Test.java SHA-256 `{current[IME]}`.')
    outputs(source_sha=digest(current), ime_sha=current[IME])


def required_tests(root):
    contract = {}
    for line in (root / 'ci/required-tests.txt').read_text(encoding='utf-8').splitlines():
        line = line.strip()
        if not line or line.startswith('#'):
            continue
        test, labels = line.split(maxsplit=1)
        require(re.fullmatch(r'local\.wetype\.gridfont\.v60201\.[\w.]+#\w+', test), f'Invalid selector: {test}')
        require(test not in contract, f'Repeated selector in contract: {test}')
        contract[test] = set(labels.split(','))
    return contract


def all_passing(root, contract):
    _, cases = reports(root)
    for key, row in cases.items():
        require(all(row.find(tag) is None for tag in ('failure', 'error', 'skipped')), f'Not green: {key}')
    missing = contract.keys() - cases.keys()
    require(not missing, f'Required cases did not run: {sorted(missing)}')
    return set(cases)


def baseline55(old_root, old):
    pristine(old_root)
    contract = required_tests(old_root)
    require(len(contract) == 55, f'Expected the 55 original 3.0.0 selectors, got {len(contract)}')
    subprocess.run(['gradle', *FLAGS, 'testDebugUnitTest'], cwd=old_root, check=True)
    require(all_passing(old_root, contract) == contract.keys(), 'Expected exactly 55 original passing JVM cases')
    no_apk(old_root)
    require(checked_checkout(old_root.parent.parent, BASE_SHA) == old, '3.0.0 checkout changed during baseline JVM')
    prod = production_hash(old)
    summary(f'**Historical 3.0.0 · {len(contract)} original JVM cases passed** (no skips, no APK). '
            f'Git HEAD `{BASE_SHA}`; all original inputs SHA-256 `{digest(old)}`; non-test SHA-256 `{prod}`.')
    outputs(production_sha=prod)


def historical_red(current, old_root, old):
    prod = production_hash(old)
    require(prod == os.environ['BASELINE_PRODUCTION_SHA'], 'Not the non-test inputs verified by the original 55')
    require(current[IME] != old[IME], 'The historical and current IME tests unexpectedly coincide')
    with TemporaryDirectory(prefix='wetype-300-outer-', dir=os.environ['RUNNER_TEMP']) as work:
        twin = Path(work) / ROOT.name
        copy_inputs(old_root, twin, old)
        shutil.copyfile(ROOT / IME, twin / IME)  # The ONLY replacement; never patch old production or other tests.
        expected = {**old, IME: current[IME]}
        before = snapshot(twin)
        require(before == expected and production_hash(before) == prod, 'Old copy differs outside the exact current IME file')
        observed = exact_red(twin, OUTER, OUTER_ASSERTION)
        after = snapshot(twin)
        require(after == expected and production_hash(after) == prod and after[IME] == current[IME],
                'Historical red changed the old production, current IME file or another input')
        require(snapshot(old_root) == old and snapshot(ROOT) == current, 'A checkout changed during historical red')
        no_apk(old_root)
    summary(f'**Red 2 · original 3.0.0 with only the current IME test substituted** — {observed}. '
            f'Git HEAD `{BASE_SHA}`; unchanged non-test SHA-256 `{prod}`; exact current Ime60201Test.java '
            f'SHA-256 `{current[IME]}`; all other tests are from 3.0.0. No APK.')
    outputs(ime_sha=after[IME])


def green(current, old_root):
    require(current[IME] == os.environ['OUTER_IME_SHA'], 'IME test differs from the proven historical red')
    original = required_tests(old_root)
    contract = required_tests(ROOT)
    old_only = {t for t in original if '.SplitBoardTest#' in t} | {
        CLASS + '#bothSidesKeepHostAndCandidateTouchesIndependent', CLASS + '#shortAndLongPressDispatchOncePerGesture'}
    require(len(original) == 55 and len(old_only & original.keys()) == 9, 'Unexpected original regression inventory')
    require(not old_only.intersection(contract), 'Retired ordinary-only cases belong only to 3.0.0')
    retained = (original.keys() - old_only) | {WIDE, OUTER}
    require(retained <= contract.keys(), f'Missing current regression selectors: {sorted(retained - contract.keys())}')
    require(len(contract) >= 53, 'Need 46 applicable original selectors and at least 7 new selectors')
    roles = {'entry', 'wrong-identity', 'touch-left', 'touch-right', 'root-switch', 'non-t9',
             'candidates', 'return', 'backspace-composing', 'backspace-plain', 'wide', 'outer-screen'}
    covered = {label for labels in contract.values() for label in labels}
    require(roles <= covered, f'Incomplete required-test contract: {roles - covered}')
    subprocess.run(['gradle', *FLAGS, 'testDebugUnitTest'], cwd=ROOT, check=True)
    require(snapshot(ROOT) == current, 'Green tests altered project inputs')
    cases = all_passing(ROOT, contract)
    require(not old_only.intersection(cases), 'Historical ordinary-only tests ran in the current project')
    no_apk(ROOT)
    # Do not even assemble the new release until all required XML cases have been proven green.
    subprocess.run(['gradle', *FLAGS, 'assembleRelease'], cwd=ROOT, check=True)
    require(snapshot(ROOT) == current, 'Release assembly altered project inputs')
    apks = list((ROOT / 'build/outputs').rglob('*.apk'))
    require(len(apks) == 1 and apks[0].parent.name == 'release' and apks[0].name.endswith('-unsigned.apk'),
            f'Expected one unsigned release and no debug output: {apks}')
    summary(f'**Green · 3.0.3**: {len(cases)} distinct passing JVM cases ({len(contract)} required); no skips. '
            f'Unchanged commit `{os.environ["GITHUB_SHA"]}`, src/test SHA-256 `{fixture_hash(current)}`; '
            f'same Ime60201Test.java SHA-256 in both reds and green: `{current[IME]}`. Not a device test.\n\n' +
            '\n'.join(f'- `{test}` — {", ".join(sorted(labels))}' for test, labels in contract.items()))


def main():
    require(os.environ.get('GITHUB_ACTIONS') == 'true', 'This gate is for GitHub Actions only')
    workspace = Path(os.environ['GITHUB_WORKSPACE']).resolve()
    require(ROOT == workspace / MODULE, 'Gate must run from the current project, not the baseline')
    require(len(sys.argv) == 2 and sys.argv[1] in ('red-registration', 'baseline-55', 'red-outer', 'green'),
            'Usage: test_gate.py red-registration|baseline-55|red-outer|green')
    mode = sys.argv[1]
    pristine(ROOT)
    current = checked_checkout(workspace, os.environ['GITHUB_SHA'])
    if mode == 'red-registration':
        registration(current)
        return
    old_repo = workspace / BASE_REPO
    old_root = old_repo / MODULE
    old = checked_checkout(old_repo, BASE_SHA)
    if mode == 'baseline-55':
        baseline55(old_root, old)
        return
    require(digest(current) == os.environ['REGISTRATION_SOURCE_SHA'] and current[IME] == os.environ['REGISTRATION_IME_SHA'],
            'Current project/IME test does not match the registration red inputs')
    if mode == 'red-outer':
        historical_red(current, old_root, old)
    else:
        green(current, old_root)


if __name__ == '__main__':
    main()
