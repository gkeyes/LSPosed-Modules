import pathlib
import re
import sys
import xml.etree.ElementTree as ET
import zipfile

apk, manifest, mode = sys.argv[1:]
assert mode in {'debug', 'release'}
package = 'io.github.gkeyes.themeimport'
entries = {f'{package}.{name}'.encode() for name in (
    'ImportHook', 'MixHook', 'PhoneCatalogHook', 'DesktopWidgetCatalogHook')}
with zipfile.ZipFile(apk) as z:
    assert 'assets/xposed_init' not in z.namelist()
    expected = {b'minApiVersion=102', b'targetApiVersion=102', b'staticScope=true', b'autoHotReload=false'}
    assert expected <= set(z.read('META-INF/xposed/module.prop').splitlines()), 'Module API or scope settings mismatch'
    assert set(z.read('META-INF/xposed/scope.list').splitlines()) == {b'com.android.thememanager', b'com.miui.personalassistant'}
    assert set(z.read('META-INF/xposed/java_init.list').splitlines()) == entries
    dex = [z.read(name) for name in z.namelist() if re.fullmatch(r'classes\d*\.dex', name)]
    for data in dex:
        assert b'de/robv/android/xposed' not in data
        assert b'Lio/github/gkeyes/themeimport/MainActivity;' not in data
    for entry in entries:
        descriptor = b'L' + entry.replace(b'.', b'/') + b';'
        assert any(descriptor in data for data in dex), entry

root = ET.parse(manifest).getroot()
android = '{http://schemas.android.com/apk/res/android}'
assert root.get('package') == package
app = root.find('application')
assert app is not None
activities = app.findall('activity')
assert len(activities) == 1 and not app.findall('activity-alias'), 'Expected only SettingsActivity'
activity = activities[0]
assert activity.get(android + 'name') in ('.SettingsActivity', package + '.SettingsActivity')
assert activity.get(android + 'exported') == 'true'
filters = activity.findall('intent-filter')
assert len(filters) == 1
assert {e.get(android + 'name') for e in filters[0].findall('action')} == {'android.intent.action.MAIN'}
assert {e.get(android + 'name') for e in filters[0].findall('category')} == {'de.robv.android.xposed.category.MODULE_SETTINGS'}
assert all(e.get(android + 'name') != 'android.intent.category.LAUNCHER' for e in root.iter('category'))
if mode == 'release':
    assert app.get(android + 'debuggable', 'false') == 'false', 'Refusing to publish a debuggable APK'
    assert app.get(android + 'testOnly', 'false') == 'false', 'Refusing to publish a test-only APK'
code, version = (root.get(android + attr, '') for attr in ('versionCode', 'versionName'))
assert re.fullmatch(r'[1-9]\d*', code), 'Invalid versionCode'
assert re.fullmatch(r'\d+\.\d+\.\d+(?:-[A-Za-z0-9.-]+)?', version), 'Invalid versionName'
print(f'version_code={code}\nversion_name={version}\ntag={code}-{version}')
