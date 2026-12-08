"""Retain exact LGPL deltas, including SDK-specific changes, without build caches."""
from pathlib import Path
import json,zipfile,difflib,hashlib
root=Path(__file__).resolve().parents[2];dest=root/'Reports/quest-legacy4108';rows=json.loads((dest/'COMPONENT_SOURCES.json').read_text());results=[];official=json.loads((dest/'BACKPORT_SOURCE_BASES.json').read_text())
for record in rows:
    game=record['minecraftSource'];folder=Path(record['source']);patch=[];changed=[]
    archive=Path(record['archive']) if record.get('archive') else Path(next(x['archive'] for x in official if x['game']==game)) if game=='1.21.3' else root/'Build/quest-legacy4108'/('source-'+record['commit']+'.zip')
    with zipfile.ZipFile(archive) as original:
        assert original.testzip() is None
        prefix=original.infolist()[0].filename.split('/')[0]+'/'
        old={x.filename[len(prefix):]:original.read(x) for x in original.infolist() if not x.is_dir()}
        current={str(p.relative_to(folder)).replace('\\','/'):p for p in folder.rglob('*') if p.is_file() and not any(t in ['.gradle','build','.git'] for t in p.relative_to(folder).parts)}
        for name in sorted(set(old)|set(current)):
            before=old.get(name,b'');after=current[name].read_bytes() if name in current else b''
            if before.replace(b'\r\n',b'\n')==after.replace(b'\r\n',b'\n'):continue
            if b'\0' in before or b'\0' in after:raise RuntimeError('Unexpected binary source change: '+name)
            patch+=difflib.unified_diff(before.decode('utf-8').splitlines(True),after.decode('utf-8').splitlines(True),fromfile='a/'+name if name in old else '/dev/null',tofile='b/'+name if name in current else '/dev/null');changed.append(name)
    path=dest/('ANDROID_'+game+'_SOURCE.patch');path.write_text(''.join(patch),encoding='utf-8')
    results.append({'minecraftSource':game,'source':str(folder),'archive':str(archive),'archiveSha256':hashlib.sha256(archive.read_bytes()).hexdigest(),'patch':str(path),'patchSha256':hashlib.sha256(path.read_bytes()).hexdigest(),'changedFiles':changed,'license':'LGPL-3.0'})
    print(game,'exact source delta:',len(changed),'files,',path.stat().st_size,'bytes',flush=True)
(dest/'CORRESPONDING_SOURCE.json').write_text(json.dumps(results,indent=2))
