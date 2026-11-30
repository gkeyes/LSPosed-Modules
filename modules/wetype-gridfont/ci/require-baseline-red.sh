#!/usr/bin/env bash
# Run on the GitHub runner only. A Gradle/dependency failure is NOT evidence of a red test.
set -euo pipefail
case "${1:-2.7.1}" in
  2.7.1) baseline=bb4f1cc032c0bd55f9ac8ec02785fdff96e03d66
         testcase=normalWithoutNativePanelShowsTwelveTouchableKeys; assertion=NORMAL_WITHOUT_PANEL_MUST_RENDER_TWELVE_KEYS;;
  2.7.2) baseline=f4a6554edb46b989bc54120903c556e3a29fc2be
         testcase=imeServiceStartWithoutPrivateEventsRendersTwelveKeys; assertion=IME_SERVICE_ENTRY_MUST_RENDER_TWELVE_KEYS;;
  *) echo 'Unknown baseline' >&2; exit 2;;
esac
base=$(mktemp -d "${RUNNER_TEMP:?}/wetype-old-red.XXXXXX")
cp -R src build.gradle gradle.properties settings.gradle "$base/"
file=src/main/java/local/wetype/gridfont/NumberPad.java
git show "$baseline:modules/wetype-gridfont/$file" > "$base/$file"
# The host, input fixtures, Android runtime, test and build configuration are identical.
# The old code must reach the specific 0-versus-12 UI assertion, not merely fail to compile.
if gradle --no-daemon -p "$base" testDebugUnitTest --tests "local.wetype.gridfont.NumberPadUiTest.$testcase"; then
  echo 'Old production implementation unexpectedly passed'; exit 1
fi
python3 - "$base" "$testcase" "$assertion" "${1:-2.7.1}" <<'PY'
import pathlib,sys,xml.etree.ElementTree as ET
reports=list(pathlib.Path(sys.argv[1]).glob('build/test-results/**/TEST-local.wetype.gridfont.NumberPadUiTest.xml'))
assert len(reports)==1,reports
root=ET.parse(reports[0]).getroot(); cases=root.findall('testcase'); assert len(cases)==1
case=cases[0]; assert case.get('name')==sys.argv[2]
f=case.find('failure'); msg='' if f is None else f.get('message','')
assert f is not None and f.get('type')=='java.lang.AssertionError' and sys.argv[3] in msg and 'expected:<12> but was:<0>' in msg, msg
print('EXPECTED RED — '+sys.argv[4]+':',msg)
PY
