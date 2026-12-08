"""Bounded read-only evidence for the selected Quest instance; never launches a game."""
from pathlib import Path
import argparse,datetime,json,re,subprocess,sys
root=Path(__file__).resolve().parents[2];sys.path.insert(0,str(root/'native/tools'))
from quest_handoff_4049 import sanitize
base=['C:/Users/dmcgu/AppData/Local/Android/Sdk/platform-tools/adb.exe','-s','340YC10G9Z02D1'];package='net.spudzware.launcher.quest'
def read(path,limit=262144,tail=False):
    command=base+['exec-out','run-as',package,'tail' if tail else 'head','-c',str(limit),path]
    result=subprocess.run(command,capture_output=True,timeout=15)
    if result.returncode or result.stdout.startswith((b'cat:',b'head:',b'tail:',b'run-as:')):return None
    assert len(result.stdout)<=limit
    return result.stdout.decode('utf-8',errors='replace')
def obj(path):
    text=read(path,32768)
    return json.loads(text) if text else None
parser=argparse.ArgumentParser();parser.add_argument('--instance');args=parser.parse_args()
selected={'id':args.instance} if args.instance else obj('files/native-selection.json');assert selected and re.fullmatch('[a-f0-9-]{36}',selected['id'])
iid=selected['id'];current=obj('files/native-content/'+iid+'/launches/current.json');sid=(current or {}).get('sessionId')
stamp=datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%d-%H%M%SZ');out=root/'Reports/quest-legacy4108/device-snapshots'/stamp;out.mkdir(parents=True,exist_ok=False)
record={'capturedUtc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'instanceId':iid,'sessionId':sid,'readOnly':True,'hardwareVisibility':'AWAITING_USER_REPORT'}
if sid:
    assert re.fullmatch(r'\d{8}-\d{6}-[a-f0-9-]{36}',sid);folder='files/native-content/'+iid+'/launches/'+sid+'/'
    for name in ['events.ndjson','runtime.log','stdout.log','stderr.log','xr-visual-state.json','instance.json','native-diagnostic-profile.json']:
        text=read(folder+name,262144,True)
        if text:(out/name).write_text(sanitize(text),encoding='utf-8')
    path=out/'instance.json'
    if path.exists():
        instance=json.loads(path.read_text());record['minecraftVersion']=instance.get('minecraftVersion');record['loader']=instance.get('loader');record['loaderVersion']=instance.get('loaderVersion')
    path=out/'events.ndjson'
    if path.exists():
        events=[]
        for line in path.read_text().splitlines():
            try:events.append(json.loads(line))
            except ValueError:pass
        record['latestEvents']=[{'type':e.get('type'),'time':e.get('time'),'detail':str(e.get('detail',''))[:500]} for e in events[-10:]]
    visual=out/'xr-visual-state.json'
    if visual.exists():
        data=json.loads(visual.read_text());record['visual']={k:data.get(k) for k in ['frame','sessionState','sampledAtMonotonicMs','gameFrameSubmitted','gameFrameCount'] if k in data}
(out/'SNAPSHOT.json').write_text(json.dumps(record,indent=2));print(json.dumps(record,indent=2));print('Saved:',out)
