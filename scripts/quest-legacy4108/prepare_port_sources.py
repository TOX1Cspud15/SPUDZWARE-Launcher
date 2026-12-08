"""Retain matching official LGPL sources for a measured1.21.2/1.21.3 Android backport."""
from pathlib import Path,PurePosixPath
import urllib.request,json,hashlib,zipfile
root=Path(__file__).resolve().parents[2];build=root/'Build/quest-legacy4108';dest=root/'Reports/quest-legacy4108';records=[]
def read(url):
    with urllib.request.urlopen(urllib.request.Request(url,headers={'User-Agent':'SPUDZWARE-source-port/4108'}),timeout=45) as response:return response.read(12*1024*1024+1)
for game in ['1.21.3','1.21.4']:
    tag=game+'-1.2.5';ref=json.loads(read('https://api.github.com/repos/Vivecraft/VivecraftMod/git/ref/tags/'+tag));obj=ref['object']
    if obj['type']=='tag':obj=json.loads(read(obj['url']))['object']
    assert obj['type']=='commit';commit=obj['sha'];url='https://codeload.github.com/Vivecraft/VivecraftMod/zip/'+commit
    archive=build/('official-'+commit+'.zip')
    if not archive.exists():archive.write_bytes(read(url))
    raw=archive.read_bytes();assert len(raw)<12*1024*1024;folder=build/('official-'+game+'-'+commit[:8])
    with zipfile.ZipFile(archive) as source:
        assert source.testzip() is None;entries=source.infolist();assert sum(e.file_size for e in entries)<160*1024*1024;prefix=entries[0].filename.split('/')[0]+'/'
        if not folder.exists():
            for entry in entries:
                if entry.is_dir():continue
                assert entry.filename.startswith(prefix);relative=PurePosixPath(entry.filename[len(prefix):]);assert '..' not in relative.parts and not relative.is_absolute() and (entry.external_attr>>16)&0o170000!=0o120000
                path=folder/str(relative);assert path.resolve().is_relative_to(folder.resolve());path.parent.mkdir(parents=True,exist_ok=True);path.write_bytes(source.read(entry))
    records.append({'game':game,'tag':tag,'commit':commit,'archive':str(archive),'archiveSha256':hashlib.sha256(raw).hexdigest(),'source':str(folder),'url':url,'license':'LGPL-3.0'})
    print(game,'official source pinned',commit,flush=True)
(dest/'BACKPORT_SOURCE_BASES.json').write_text(json.dumps(records,indent=2))
