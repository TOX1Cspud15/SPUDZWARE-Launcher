"""Run genuine loader composition/archive checks serially after source builds finish."""
from pathlib import Path
import subprocess,sys,json,time,shutil,datetime
root=Path(__file__).resolve().parents[2];dest=root/'Reports/quest-legacy4108'
assert shutil.disk_usage(root).free>3*1024**3
stamp=datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%d-%H%M%SZ');log=dest/('MATRIX_CHECK-'+stamp+'.log')
args=[sys.executable,str(root/'scripts/quest-legacy4108/build.py'),':quest:testReleaseUnitTest','--tests','net.spudzware.launcher.quest.QuestLegacyBatch4108Test']
start=time.monotonic()
with log.open('wb') as output:
    process=subprocess.Popen(args,cwd=root,stdout=output,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW)
    while process.poll() is None:
        if shutil.disk_usage(root).free<768*1024**2 or time.monotonic()-start>1200:
            subprocess.run(['taskkill','/PID',str(process.pid),'/T','/F'],capture_output=True)
            raise RuntimeError('Stopped only owned check: disk or time budget')
        time.sleep(2)
record={'exitCode':process.returncode,'seconds':round(time.monotonic()-start,1),'log':str(log),'hardwareExecuted':False}
(dest/('MATRIX_CHECK-'+stamp+'.json')).write_text(json.dumps(record,indent=2));print(json.dumps(record),flush=True)
raise SystemExit(process.returncode)
