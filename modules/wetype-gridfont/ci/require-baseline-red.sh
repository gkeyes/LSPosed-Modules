#!/usr/bin/env bash
# Run on the GitHub runner only. A Gradle/dependency failure is NOT evidence of a red test.
set -euo pipefail
baseline=bb4f1cc032c0bd55f9ac8ec02785fdff96e03d66
base=$(mktemp -d "${RUNNER_TEMP:?}/wetype-old-red.XXXXXX")
cp -R src build.gradle gradle.properties settings.gradle "$base/"
file=src/main/java/local/wetype/gridfont/NumberPad.java
git show "$baseline:modules/wetype-gridfont/$file" > "$base/$file"
# The host, input fixtures, Android runtime, test and build configuration are identical.
# The old code must reach the specific 0-versus-12 UI assertion, not merely fail to compile.
if gradle --no-daemon -p "$base" testDebugUnitTest --tests 'local.wetype.gridfont.NumberPadUiTest.normalWithoutNativePanelShowsTwelveTouchableKeys'; then
  echo 'Old production implementation unexpectedly passed'; exit 1
fi
python3 - "$base" <<'PY'
import pathlib,sys,xml.etree.ElementTree as ET
reports=list(pathlib.Path(sys.argv[1]).glob('build/test-results/**/TEST-local.wetype.gridfont.NumberPadUiTest.xml'))
assert len(reports)==1,reports
root=ET.parse(reports[0]).getroot(); cases=root.findall('testcase'); assert len(cases)==1
case=cases[0]; assert case.get('name')=='normalWithoutNativePanelShowsTwelveTouchableKeys'
f=case.find('failure'); msg='' if f is None else f.get('message','')
assert f is not None and f.get('type')=='java.lang.AssertionError' and 'NORMAL_WITHOUT_PANEL_MUST_RENDER_TWELVE_KEYS' in msg and 'expected:<12> but was:<0>' in msg, msg
print('EXPECTED RED — 2.7.1:',msg)
PY
