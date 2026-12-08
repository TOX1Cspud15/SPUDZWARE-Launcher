"""Approved phone launcher UI observation only. Never starts a game/server."""
from pathlib import Path
import argparse,datetime,json,re,subprocess,xml.etree.ElementTree as ET

ROOT=Path(__file__).resolve().parents[2]
OUT=ROOT/'Reports/mobile-home4040/device-ui';OUT.mkdir(exist_ok=True)
ADB=r'C:\Users\dmcgu\AppData\Local\Android\Sdk\platform-tools\adb.exe'
DEVICE='R5CX927HTPX';PACKAGE='net.spudzware.launcher.mobile'
REMOTE='/data/local/tmp/spudzware-mobile4040-ui.xml'
def run(*args,binary=False):
    p=subprocess.run([ADB,'-s',DEVICE,*args],capture_output=True,timeout=35)
    if p.returncode:raise RuntimeError(p.stderr.decode('utf-8',errors='replace'))
    return p.stdout if binary else p.stdout.decode('utf-8',errors='replace')
def foreground():
    state=run('shell','dumpsys','activity','activities')
    rows=[line for line in state.splitlines() if 'mResumedActivity' in line or 'topResumedActivity' in line]
    if not rows or not all(PACKAGE+'/' in line for line in rows):raise RuntimeError('Phone is outside the approved launcher UI; no input was sent')
def capture(label):
    assert re.fullmatch(r'[A-Z0-9_-]+',label)
    foreground();run('shell','uiautomator','dump','--compressed',REMOTE)
    raw=run('shell','cat',REMOTE);tree=ET.fromstring(raw)
    assert any(n.get('package')==PACKAGE for n in tree.iter('node')),'No launcher nodes'
    png=run('exec-out','screencap','-p',binary=True);foreground()
    (OUT/(label+'.xml')).write_text(raw,encoding='utf-8');(OUT/(label+'.png')).write_bytes(png)
    nodes=[]
    for i,node in enumerate(tree.iter('node')):
        if node.get('package')!=PACKAGE:continue
        text=node.get('text','');description=node.get('content-desc','')
        if not text and not description:continue
        def safe(s):return re.sub(r'[\w.+-]+@[\w.-]+\.[A-Za-z]{2,}','[account email]',s)[:190]
        nodes.append({'node':i,'text':safe(text),'description':safe(description),'clickable':node.get('clickable'),'enabled':node.get('enabled'),'bounds':node.get('bounds')})
    (OUT/'CURRENT.json').write_text(json.dumps({'label':label,'capturedUtc':datetime.datetime.now(datetime.timezone.utc).isoformat()},indent=2),encoding='utf-8')
    print(json.dumps({'label':label,'screenshot':str(OUT/(label+'.png')),'nodes':nodes},ensure_ascii=False))
    return tree
def tap(pattern,field):
    current=json.loads((OUT/'CURRENT.json').read_text());source=OUT/(current['label']+'.xml')
    tree=ET.fromstring(source.read_text(encoding='utf-8'));nodes=[n for n in tree.iter('node') if n.get('package')==PACKAGE and n.get('clickable')=='true' and n.get('enabled')=='true' and re.fullmatch(pattern,n.get(field,''))]
    if len(nodes)!=1:raise RuntimeError(f'Expected exactly one observed clickable control, found {len(nodes)}')
    # Require the same UI immediately before input. User navigation invalidates
    # the earlier bounds rather than clicking whichever app moved underneath.
    foreground();run('shell','uiautomator','dump','--compressed',REMOTE)
    fresh=ET.fromstring(run('shell','cat',REMOTE))
    matches=[n for n in fresh.iter('node') if n.get('package')==PACKAGE and n.get(field)==nodes[0].get(field) and n.get('bounds')==nodes[0].get('bounds') and n.get('clickable')=='true' and n.get('enabled')=='true']
    if len(matches)!=1:raise RuntimeError('Launcher controls changed; capture a new state before input')
    bounds=[int(v) for v in re.findall(r'\d+',nodes[0].get('bounds',''))];assert len(bounds)==4
    x1,y1,x2,y2=bounds;assert x2>x1 and y2>y1
    run('shell','input','tap',str((x1+x2)//2),str((y1+y2)//2))

if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('action',choices=['open','capture','tap','back']);p.add_argument('label');p.add_argument('--text');p.add_argument('--description');args=p.parse_args()
    if args.action=='open':run('shell','am','start','-n',PACKAGE+'/.LauncherActivity')
    elif args.action=='tap':
        assert bool(args.text)!=bool(args.description);tap(args.text or args.description,'text' if args.text else 'content-desc')
    elif args.action=='back':foreground();run('shell','input','keyevent','4')
    capture(args.label)
