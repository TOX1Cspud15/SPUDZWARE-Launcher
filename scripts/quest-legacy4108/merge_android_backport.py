"""Three-way port of the reviewed Android/OpenXR source changes onto official1.21.3.

Only clean merges are written. Conflicts are retained separately for explicit review.
"""
from pathlib import Path
import json,subprocess,tempfile,hashlib
root=Path(__file__).resolve().parents[2];dest=root/'Reports/quest-legacy4108';bases=json.loads((dest/'BACKPORT_SOURCE_BASES.json').read_text());records=json.loads((dest/'COMPONENT_SOURCES.json').read_text())
base=Path(next(x['source'] for x in bases if x['game']=='1.21.4'));target=Path(next(x['source'] for x in bases if x['game']=='1.21.3'));android=Path(next(x['source'] for x in records if x['minecraftSource']=='1.21.4'))
applied=[];conflicts=[];added=[]
for source in android.rglob('*'):
    if not source.is_file():continue
    relative=source.relative_to(android)
    if any(part in ['.git','.gradle','build'] for part in relative.parts):continue
    if source.suffix not in ['.java','.json','.gradle','.properties','.accesswidener','.toml']:continue
    if source.name in ['gradle-wrapper.properties']:continue
    previous=base/relative;selected=target/relative;new=source.read_bytes().replace(b'\r\n',b'\n')
    if not previous.exists():
        if selected.exists() and selected.read_bytes().replace(b'\r\n',b'\n')!=new:conflicts.append(str(relative));continue
        if not selected.exists():selected.parent.mkdir(parents=True,exist_ok=True);selected.write_bytes(new);added.append(str(relative))
        continue
    old=previous.read_bytes().replace(b'\r\n',b'\n')
    if new==old:continue
    if not selected.is_file():conflicts.append(str(relative));continue
    with tempfile.TemporaryDirectory(prefix='spudz4108-merge-') as temporary:
        a=Path(temporary)/'selected';b=Path(temporary)/'base';c=Path(temporary)/'android'
        a.write_bytes(selected.read_bytes().replace(b'\r\n',b'\n'));b.write_bytes(old);c.write_bytes(new)
        result=subprocess.run(['git','merge-file','-p','--diff3',str(a),str(b),str(c)],capture_output=True)
    if result.returncode==0:selected.write_bytes(result.stdout);applied.append(str(relative))
    else:
        report=dest/'port-conflicts'/relative;report.parent.mkdir(parents=True,exist_ok=True);report.write_bytes(result.stdout);conflicts.append(str(relative))
record={'officialTarget':str(target),'baseOfficial':str(base),'androidSource':str(android),'applied':applied,'added':added,'conflicts':conflicts,'compiled':False,'headsetTested':False}
# Android moved controller input to provider/control and removed the obsolete
# desktop-only compatibility sources. A source port must include deletions too.
removed=[]
for previous in base.rglob('*.java'):
    relative=previous.relative_to(base)
    if any(part in ['.git','.gradle','build'] for part in relative.parts):continue
    selected=target/relative
    if not (android/relative).exists() and selected.exists():
        assert selected.resolve().is_relative_to(target.resolve());selected.unlink();removed.append(str(relative))
record['removed']=removed
(dest/'BACKPORT_MERGE.json').write_text(json.dumps(record,indent=2));print('Clean Android/OpenXR merges:',len(applied),'new files:',len(added),'review conflicts:',len(conflicts),flush=True);print('\n'.join(conflicts))
