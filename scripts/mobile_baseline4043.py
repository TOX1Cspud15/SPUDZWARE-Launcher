"""The explicitly requested existing phone APK, installed in place; never clear data."""
from pathlib import Path
import hashlib,json,re,subprocess
root=Path(__file__).resolve().parents[1];out=root/'Reports/mobile-startup4044-pc116';out.mkdir(exist_ok=True)
adb='C:/Users/dmcgu/AppData/Local/Android/Sdk/platform-tools/adb.exe';device='R5CX927HTPX';package='net.spudzware.launcher.mobile'
apk=root/'Output/Mobile-4043/SPUDZWARE Launcher Mobile.apk';expected='4ea52c359c57da99d0ded71c632e5e70f68803c9e54bc84556199272c081dd90'
def run(*args):return subprocess.check_output([adb,'-s',device,*args],text=True,encoding='utf-8',stderr=subprocess.STDOUT,timeout=180).strip()
def current():
    text=run('shell','dumpsys','package',package);code=int(re.search(r'versionCode=(\d+)',text).group(1));name=re.search(r'versionName=([^\r\n]+)',text).group(1).strip()
    path=run('shell','pm','path',package).removeprefix('package:')
    assert re.fullmatch(r'/data/app/[A-Za-z0-9_~+=./-]+/base\.apk',path),path
    digest=run('shell','sha256sum',path).split()[0]
    return {'versionCode':code,'versionName':name,'sha256':digest}
assert run('get-state')=='device'
assert hashlib.file_digest(apk.open('rb'),'sha256').hexdigest()==expected
before=current();assert before['versionCode']<=4043,'Never downgrade a newer installed build'
# Compare installed code bytes to a locally signed delivered baseline rather
# than reading private app files. Android itself rechecks signer on update.
original=root/'Output/SPUDZWARE-ANDROID-4041-LOADING-POLISH-SIGNED.apk'
if before['versionCode']==4041:assert hashlib.file_digest(original.open('rb'),'sha256').hexdigest()==before['sha256']
processes=run('shell','ps','-A','-o','PID,NAME')
assert not any(package in line for line in processes.splitlines()),'Save and quit the app/game/server normally first'
if before['versionCode']!=4043:
    result=run('install','-r',str(apk));assert 'Success' in result,result
else:assert before['sha256']==expected,'Same code, different installed bytes; inspect first'
after=current();assert after['versionCode']==4043 and after['sha256']==expected
result={'status':'installed' if before['versionCode']!=4043 else 'already-exact','device':device,'package':package,'before':before,'after':after,'inPlace':True,'uninstall':False,'dataCleared':False,'gameStarted':False,'serverStarted':False,'new4044Installed':False}
(out/'MOBILE-BASELINE-INSTALL.json').write_text(json.dumps(result,indent=2),encoding='utf-8');print(json.dumps(result))
