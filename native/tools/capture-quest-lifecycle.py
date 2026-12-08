#!/usr/bin/env python3
"""Capture every required logcat buffer. Never stop/uninstall/reset the game or clear logs."""
import argparse,datetime,json,subprocess
from pathlib import Path

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--adb',default='adb')
    parser.add_argument('--serial')
    parser.add_argument('--seconds',type=int,default=180)
    parser.add_argument('--output',type=Path,required=True)
    args=parser.parse_args()
    if not 10<=args.seconds<=1800:parser.error('--seconds must be 10..1800')
    out=args.output.resolve();out.mkdir(parents=True,exist_ok=True)
    adb=[args.adb]+(['-s',args.serial] if args.serial else [])
    def save(name,command):
        result=subprocess.run(adb+command,capture_output=True,timeout=30)
        (out/name).write_bytes(result.stdout+b'\n'+result.stderr)
        return result
    devices=save('devices.txt',['devices','-l'])
    if not any(line.rstrip().endswith(b'\tdevice') or b'\tdevice ' in line for line in devices.stdout.splitlines()):
        raise SystemExit('No authorized ADB device. Connect/authorize the Quest; no app data was changed.')
    started=datetime.datetime.now(datetime.timezone.utc).isoformat()
    save('package.txt',['shell','dumpsys','package','net.spudzware.launcher.quest'])
    save('tasks-before.txt',['shell','dumpsys','activity','activities'])
    print('Recording MAIN, SYSTEM, CRASH and EVENTS. Select the EXISTING instance, PLAY, then RETURN/CLOSE. Ctrl+C finishes capture. No app data is changed.',flush=True)
    with (out/'SPUDZWARE-QUEST-LIFECYCLE-ALL.txt').open('wb') as stream:
        process=subprocess.Popen(adb+['logcat','-b','all','-v','threadtime','-T','1'],stdout=stream,stderr=subprocess.STDOUT)
        try:process.wait(timeout=args.seconds)
        except (subprocess.TimeoutExpired,KeyboardInterrupt):
            process.terminate()  # Only this host logcat client, never the Quest app/process.
            try:process.wait(timeout=5)
            except subprocess.TimeoutExpired:process.kill();process.wait(timeout=5)
    for name,command in [
        ('tasks-after.txt',['shell','dumpsys','activity','activities']),
        ('processes-after.txt',['shell','ps','-A']),
        ('exit-history.txt',['shell','dumpsys','activity','exit-info','net.spudzware.launcher.quest']),
        ('crash-buffer-retained.txt',['logcat','-b','crash','-d','-v','threadtime'])]:
        try:save(name,command)
        except subprocess.TimeoutExpired:(out/name).write_text('ADB command timed out; no runtime exit was inferred.\n')
    (out/'capture.json').write_text(json.dumps({'startedUTC':started,'finishedUTC':datetime.datetime.now(datetime.timezone.utc).isoformat(),'buffers':'all; includes main/system/crash/events','logsCleared':False,'appDataChanged':False,'note':'Retained crash buffer may contain earlier runs. Match PID/time/package version.'},indent=2))
    print('Capture saved in '+str(out),flush=True)
if __name__=='__main__':main()
