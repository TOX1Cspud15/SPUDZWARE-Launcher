"""One bounded phone-only build. Stop only this process tree if storage is low."""
from pathlib import Path
import subprocess,sys,json,time,shutil,datetime
root=Path(__file__).resolve().parents[2];report=root/'Reports/mobile-loading4041';report.mkdir(exist_ok=True)
assert shutil.disk_usage(root).free>3*1024**3
args=sys.argv[1:] or [':android:testReleaseUnitTest','--tests','net.spudzware.launcher.mobile.PhoneHome4040Test',
    '--tests','net.spudzware.launcher.mobile.PhoneLoading4041Test',
    '--tests','net.spudzware.launcher.mobile.PhoneContent4039Test',
    '--tests','net.spudzware.launcher.mobile.PhoneQualityRenderTest',
    '--tests','net.spudzware.launcher.mobile.PhonePlayPreparationTest',
    '--tests','net.spudzware.nativecore.runtime.PhoneControlsTest',
    '--tests','net.spudzware.nativecore.runtime.PhoneTouch4031Test',
    '--tests','net.spudzware.nativecore.runtime.PhoneRuntimeExit4037Test',
    ':android:lintVitalRelease',':android:assembleRelease']
start=time.monotonic()
with (report/'BUILD.log').open('wb') as output:
    process=subprocess.Popen([sys.executable,'-X','utf8',str(root/'scripts/mobile-loading4041/build.py')]+args,cwd=root,stdout=output,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW)
    (report/'BUILD_PROCESS.json').write_text(json.dumps({'pid':process.pid,'startedUtc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'workers':1},indent=2),encoding='utf-8')
    while process.poll() is None:
        if shutil.disk_usage(root).free<768*1024**2:
            subprocess.run(['taskkill','/PID',str(process.pid),'/T','/F'],capture_output=True)
            raise RuntimeError('Stopped owned build: low storage')
        time.sleep(2)
(report/'BUILD.json').write_text(json.dumps({'exitCode':process.returncode,'seconds':round(time.monotonic()-start,1),'workers':1,'tasks':args},indent=2),encoding='utf-8')
print('Phone loading build exit',process.returncode,flush=True)
raise SystemExit(process.returncode)
