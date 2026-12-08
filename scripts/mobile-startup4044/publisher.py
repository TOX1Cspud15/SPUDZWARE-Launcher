from pathlib import Path
import json,hashlib,shutil
r=Path(__file__).resolve().parents[2];report=r/'Reports/mobile-startup4044-pc116';base=r/'Output/SPUDZWARE-Mobile-Meta-Update-Publisher-4043-4113-Retention';out=r/'Output/SPUDZWARE-Mobile-Meta-Update-Publisher-4044-4113'
assert not out.exists(),'Preserve already prepared publisher; inspect it before reusing'
out.mkdir()
for p in base.rglob('*'):
 if not p.is_file() or p.name=='SHA256SUMS.json':continue
 t=out/p.relative_to(base);t.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(p,t)
mobile=json.loads((report/'mobile-VERIFIED.json').read_text());catalog=json.loads((out/'publisher/apk-builds.json').read_text())
row=next(x for x in catalog['builds'] if x['platform']=='android')
for key in ['version','versionCode','packageId','signerSha256','sha256','size']:row[key]=mobile[key]
row['artifact']='../../Mobile-4044/SPUDZWARE Launcher Mobile.apk';row['notes']=(r/'Output/Mobile-4044/RELEASE-NOTES.txt').read_text().strip()
(out/'publisher/apk-builds.json').write_text(json.dumps(catalog,indent=2),encoding='utf-8')
(out/'README.txt').write_text('SPUDZWARE Mobile + Meta Publisher\n\nOpen OPEN SPUDZWARE APK PUBLISHER.vbs. Choose Mobile for0.6.2/build4044. This new phone candidate adds the animated account-restore startup and optional SPUDZWARE Mobile Discord activity. Meta4113 is preserved and is not part of this phone test.\n\nUpload is private; Publish makes the selected application/channel live. Both require your review. Existing storage policy keeps one Mobile and one Meta APK total across channels: publishing a replacement retires that application’s older APKs only. Windows and the other app are preserved. No release is uploaded or published by opening this tool.\n\nPhone4043 is installed as the in-app update starting point. After publishing Mobile0.6.2, check the phone launcher for its update and accept Android’s installer yourself. Do not uninstall or clear data. No new signing key or Windows .sig file is needed for a signed APK.\n\nExisting encrypted publisher credentials are reused locally, and no credentials are included in this package.\n',encoding='utf-8')
(out/'SHA256SUMS.json').write_text(json.dumps({p.relative_to(out).as_posix():hashlib.sha256(p.read_bytes()).hexdigest() for p in out.rglob('*') if p.is_file() and p.name!='SHA256SUMS.json'},indent=2))
(report/'APK-PUBLISHER-READY.json').write_text(json.dumps({'path':str(out),'mobile':mobile['artifact'],'version':'0.6.2','sha256':mobile['sha256'],'metaUnchanged':True,'uploaded':False,'published':False,'opened':False},indent=2))
print(out)
