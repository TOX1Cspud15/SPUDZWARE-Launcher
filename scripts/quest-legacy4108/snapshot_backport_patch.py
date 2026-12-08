"""Save the exact component port delta against its retained LGPL source archive."""
from pathlib import Path
import json,zipfile,difflib,hashlib
root=Path(__file__).resolve().parents[2];dest=root/'Reports/quest-legacy4108';rows=json.loads((dest/'BACKPORT_SOURCE_BASES.json').read_text());record=next(x for x in rows if x['game']=='1.21.3');folder=Path(record['source']);patch=[];changed=[]
with zipfile.ZipFile(record['archive']) as original:
    prefix=original.infolist()[0].filename.split('/')[0]+'/';old={x.filename[len(prefix):]:original.read(x) for x in original.infolist() if not x.is_dir()};current={str(p.relative_to(folder)).replace('\\','/'):p for p in folder.rglob('*') if p.is_file() and not any(t in ['.gradle','build','.git'] for t in p.relative_to(folder).parts)}
    for name in sorted(set(old)|set(current)):
        before=old.get(name,b'');after=current[name].read_bytes() if name in current else b''
        if before.replace(b'\r\n',b'\n')==after.replace(b'\r\n',b'\n'):continue
        if b'\0' in before or b'\0' in after:raise RuntimeError('Unexpected binary component source change: '+name)
        patch+=difflib.unified_diff(before.decode('utf-8').splitlines(True),after.decode('utf-8').splitlines(True),fromfile='a/'+name if name in old else '/dev/null',tofile='b/'+name if name in current else '/dev/null');changed.append(name)
out=dest/'ANDROID_1.21.3_SOURCE.patch';out.write_text(''.join(patch),encoding='utf-8');(dest/'BACKPORT_CHECKPOINT.json').write_text(json.dumps({'original':record,'source':str(folder),'patch':str(out),'patchSha256':hashlib.sha256(out.read_bytes()).hexdigest(),'changedFiles':changed,'compiled':False,'headsetTested':False},indent=2));print('Source checkpoint:',len(changed),'files, patch bytes',out.stat().st_size)
