"""Build the signed 4041 AAB using its original helper and staged runtime assets."""
from pathlib import Path
import datetime, hashlib, json, shutil, subprocess, sys, time

root = Path(__file__).resolve().parents[2]
report = root/'Reports/mobile-loading4041/aab'
report.mkdir(parents=True, exist_ok=True)
checkpoint = json.loads((report.parent/'SOURCE-CHECKPOINT.json').read_text())
def sha(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()
for name, digest in checkpoint['inputs'].items():
    assert sha(root/name) == digest, '4041 source differs: '+name
apk = root/'Output/SPUDZWARE-ANDROID-4041-LOADING-POLISH-SIGNED.apk'
assert sha(apk) == checkpoint['apkSha256']
assert shutil.disk_usage(root).free > 3*1024**3
sources = {}
for folder in ('native/android','native/shared'):
    for path in (root/folder).rglob('*'):
        if path.is_file() and 'build' not in path.relative_to(root/folder).parts:
            sources[path.relative_to(root).as_posix()] = sha(path)
(report/'SOURCE-BEFORE.json').write_text(json.dumps(sources,indent=2),encoding='utf-8')
args = [sys.executable,'-X','utf8',str(root/'scripts/mobile-loading4041/build.py'),':android:bundleRelease']
start = time.monotonic()
with (report/'BUILD.log').open('wb') as log:
    process = subprocess.Popen(args, cwd=root, stdout=log, stderr=subprocess.STDOUT,
                               creationflags=subprocess.CREATE_NO_WINDOW)
    (report/'PROCESS.json').write_text(json.dumps({'pid':process.pid,'startedUtc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'workers':1,'tasks':[':android:bundleRelease']},indent=2),encoding='utf-8')
    while process.poll() is None:
        if shutil.disk_usage(root).free < 768*1024**2:
            subprocess.run(['taskkill','/PID',str(process.pid),'/T','/F'],capture_output=True)
            raise RuntimeError('Stopped only owned bundle build: low disk space')
        time.sleep(2)
assert all(sha(root/name)==digest for name,digest in sources.items()), 'Source changed during build'
assert sha(apk) == checkpoint['apkSha256'], 'Delivered APK changed'
result = {'exitCode':process.returncode,'elapsedSeconds':round(time.monotonic()-start,1),'workers':1,'sourcesPreserved':len(sources),'deliveredApkPreserved':True,'installed':False,'uploaded':False,'published':False}
(report/'BUILD.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
print(json.dumps(result))
sys.exit(process.returncode)
