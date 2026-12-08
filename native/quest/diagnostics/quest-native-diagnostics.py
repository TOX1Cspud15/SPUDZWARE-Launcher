#!/usr/bin/env python3
"""Quest development-only profile control. Never clears app data or installs game files."""
import argparse,json,subprocess
from pathlib import Path
PACKAGE='net.spudzware.launcher.quest'
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--adb',default='adb');p.add_argument('--serial');sub=p.add_subparsers(dest='command',required=True)
profile=sub.add_parser('profile');profile.add_argument('name',choices=['baseline','no_stdio_tee','no_exit_hooks','no_sdl_hooks','no_allocator_probe'])
install=sub.add_parser('install');install.add_argument('apk',type=Path)
capture=sub.add_parser('capture');capture.add_argument('output',type=Path)
a=p.parse_args();adb=[a.adb]+(['-s',a.serial] if a.serial else [])
def run(*args,**kw):return subprocess.run([*adb,*args],timeout=60,check=True,**kw)
if a.command=='profile':
 run('shell','-T','run-as',PACKAGE,'tee','files/quest-native-diagnostics.json',input=json.dumps({'profile':a.name}).encode(),stdout=subprocess.PIPE)
 print('Saved development profile '+a.name+'. It applies to the NEXT runtime process. Close the current game normally, then PLAY the SAME existing instance. No instance data was modified.')
elif a.command=='install':
 if not a.apk.is_file():p.error('APK file missing')
 run('install','-r',str(a.apk.resolve()))
 print('Package-manager result above is authoritative. App data retained; no uninstall/clear requested. Open SPUDZWARE and select the SAME existing instance.')
else:
 a.output.mkdir(parents=True,exist_ok=True)
 for name,args in [('logcat.txt',['logcat','-b','main','-b','system','-b','crash','-d','-v','threadtime']),('exit-info.txt',['shell','dumpsys','activity','exit-info',PACKAGE]),('processes.txt',['shell','ps','-A','-T']),('activity.txt',['shell','dumpsys','activity','activities'])]:
  result=run(*args,stdout=subprocess.PIPE,stderr=subprocess.STDOUT);(a.output/name).write_bytes(result.stdout)
 print('Captured raw ADB evidence locally. Review logcat for credentials/private data before sharing. Also use the launcher Export Logs action for this attempt; it includes the bounded allocator trace and module list.')
