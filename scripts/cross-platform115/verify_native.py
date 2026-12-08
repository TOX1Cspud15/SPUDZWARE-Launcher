from pathlib import Path
import sys,shutil,json,xml.etree.ElementTree as ET,re
from zipfile import ZipFile
R=Path('D:/SPUDZWARE/New');sys.path.insert(0,str(R/'scripts/serverpc-releases'))
from verify_apk import CERT,JAVA,SDK,manifest_without_version,payload,run,sha
phone=sys.argv[1]=='mobile';assert sys.argv[1] in ('mobile','quest')
folder,code,prior,version,module,workspace=('Mobile',4051,4050,'0.6.8','android','cross-mobile4051') if phone else ('Meta',4136,4135,'0.7.24','quest','cross-quest4136')
name=f'SPUDZWARE Launcher {folder}.apk';base=R/f'Output/{folder}-{prior}'/name
apk=R/f'Build/{workspace}/launcher/{module}/outputs/apk/release/{module}-release.apk'
report=R/f'Reports/cross-platform115/{module}';report.mkdir(parents=True,exist_ok=True)
with ZipFile(base) as before,ZipFile(apk) as after:
 assert after.testzip() is None
 changes={}
 for prefix in ('assets/','lib/','res/'):
  a,b=payload(before,prefix),payload(after,prefix)
  changes[prefix]=[key for key in a.keys()|b.keys() if a.get(key)!=b.get(key)]
 assert all(not rows for rows in changes.values()),changes
 assert payload(before,'classes')!=payload(after,'classes')
signed=run(JAVA,'-Xmx128m','-jar',SDK/'lib/apksigner.jar','verify','--verbose','--print-certs',apk)
assert f'Signer #1 certificate SHA-256 digest: {CERT}' in signed and 'Number of signers: 1' in signed
badging=run(SDK/'aapt2.exe','dump','badging',apk);package=f'net.spudzware.launcher.{"mobile" if phone else "quest"}'
assert f"name='{package}' versionCode='{code}' versionName='{version}'" in badging
assert 'testOnly' not in '\n'.join(manifest_without_version(apk))
normalize=lambda p:[re.sub(r' \(line=\d+\)$','',row) for row in manifest_without_version(p)]
assert normalize(base)==normalize(apk),'Unexpected manifest change'
run(SDK/'zipalign.exe','-c','4',apk)
passed=0
for project in ['shared',module]:
 for suite in (R/f'Build/{workspace}/launcher/{project}/test-results/testReleaseUnitTest').glob('TEST-*.xml'):
  result=ET.parse(suite).getroot();assert result.attrib['failures']=='0' and result.attrib['errors']=='0',str(suite)
  passed+=int(result.attrib['tests']);shutil.copy2(suite,report/suite.name)
assert passed>0
out=R/f'Output/{folder}-{code}';out.mkdir(exist_ok=True);target=out/name;shutil.copy2(apk,target);digest=sha(target)
notes=('Inventory quick move and place-one controls; keyboard reopen; resumable hosting downloads and safe connection recovery. Shared download connections and less idle UI polling.' if phone else 'Quest pack download and estimated RAM review, renderer warnings, clearer transfer speed and elapsed time, and inventory scale/cursor controls in SPUDZWARE VR Quick Settings. Shared download connections reduce transfer overhead.')
(out/'RELEASE-NOTES.txt').write_text(notes+'\n',encoding='utf-8');(out/'SHA256SUMS.txt').write_text(f'{digest}  {name}\n')
proof=dict(version=version,versionCode=code,packageId=package,artifact=str(target),size=target.stat().st_size,sha256=digest,signerSha256=CERT,unchangedPayload=changes,automatedTests=passed,installed=False,published=False)
(report/'VERIFIED.json').write_text(json.dumps(proof,indent=2)+'\n');(report/'SIGNATURE.txt').write_text(signed);(report/'BADGING.txt').write_text(badging)
print(json.dumps(proof))
