from pathlib import Path
import hashlib, json, re, subprocess, sys, zipfile
tools, directory = map(Path,sys.argv[1:])
rows = [
 ('framefit-2.7.1.apk','dev.framefit.gravity','30','2.7.1','c890f505363bab601b958aaf02ebd3b04194974efa847c6a5db763bed1baef24'),
 ('haptic-gate-1.0.apk','local.hapticgate','1','1.0','ea654be7e3b131cbe43340edc2baeeb5df6d0628ed9edf76e39977e61b558367'),
 ('theme-import-18fold-0.13.0-api102.apk','io.github.gkeyes.themeimport','13','0.13.0-api102','a6d9e7fe757502e17e4198c5fbd4e97d37330e1b7f6a1bf4774919137959d201'),
 ('wetype-gridfont-2.6.1-api102.apk','local.wetype.gridfont','10','2.6.1-api102','5014a0a4d3dbef71c0cc51a2bdf0858c5a79b0375172745df045cc614ca748bd')]
assert sorted(p.name for p in directory.glob('*.apk')) == [r[0] for r in rows]
sums=[];signers=[]
for name,pkg,code,version,expected in rows:
 p=directory/name
 sig=subprocess.check_output([tools/'apksigner','verify','--verbose','--print-certs',p],text=True)
 assert re.findall(r'^Signer #\d+ certificate SHA-256 digest: (\w+)$',sig,re.M)==[expected],name
 manifest=subprocess.check_output([tools/'aapt','dump','badging',p],text=True)
 assert manifest.startswith(f"package: name='{pkg}' versionCode='{code}' versionName='{version}'") and 'application-debuggable' not in manifest and 'launchable-activity:' not in manifest,name
 subprocess.run([tools/'zipalign','-c','4',p],check=True)
 with zipfile.ZipFile(p) as z:
  assert z.testzip() is None
  prop=z.read('META-INF/xposed/module.prop').decode().splitlines()
  assert 'targetApiVersion=102' in prop and z.read('META-INF/xposed/java_init.list').strip()
  scopes=z.read('META-INF/xposed/scope.list').decode().splitlines()
 actual=hashlib.file_digest(p.open('rb'),'sha256').hexdigest()
 sums.append(f'{actual}  {name}');signers.append(f'{expected}  {name}')
 print(pkg,code,version,','.join(scopes),actual)
(directory/'SHA256SUMS.txt').write_text('\n'.join(sums)+'\n')
(directory/'SIGNING-CERT-SHA256.txt').write_text('\n'.join(signers)+'\n')
