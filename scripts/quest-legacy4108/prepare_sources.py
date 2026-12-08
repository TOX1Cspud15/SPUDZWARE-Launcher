"""Retain pinned LGPL component source; never clone or replace the launcher tree."""
from pathlib import Path,PurePosixPath
import urllib.request,json,hashlib,zipfile,io,re
root=Path(__file__).resolve().parents[2];build=root/'Build/quest-legacy4108';dest=root/'Reports/quest-legacy4108';build.mkdir(exist_ok=True)
pins={'1.21.8':'e2721516060a053fd78617f6cc3e1bd68bb16e0c','1.21.5':'612a11ca6a30791cae34d410328bc75d08246970','1.21.4':'60ffc92889fed3d1a92127b1b66516dd2354bbeb','1.21.1':'29599bbd50aa61d9408c5bc80299e1a7a406d7c4'}
records=[]
for game,commit in pins.items():
    folder=build/('source-'+game+'-'+commit[:8]);archive=build/('source-'+commit+'.zip');url='https://codeload.github.com/QuestCraftPlusPlus/VivecraftMod/zip/'+commit
    if not archive.exists():
        with urllib.request.urlopen(urllib.request.Request(url,headers={'User-Agent':'SPUDZWARE-source-retention'}),timeout=50) as response:raw=response.read(12*1024*1024+1)
        assert len(raw)<=12*1024*1024;archive.write_bytes(raw)
    raw=archive.read_bytes();pin=hashlib.sha256(raw).hexdigest()
    with zipfile.ZipFile(io.BytesIO(raw)) as source:
        assert source.testzip() is None;entries=source.infolist();assert len(entries)<15000 and sum(e.file_size for e in entries)<160*1024*1024
        prefix=entries[0].filename.split('/')[0]+'/'
        if not folder.exists():
            for entry in entries:
                if entry.is_dir():continue
                assert entry.filename.startswith(prefix);relative=PurePosixPath(entry.filename[len(prefix):]);assert not relative.is_absolute() and '..' not in relative.parts and (entry.external_attr>>16)&0o170000!=0o120000
                target=folder/str(relative);assert target.resolve().is_relative_to(folder.resolve());target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(source.read(entry))
        assert (folder/'LICENSE.md').is_file() or (folder/'LICENSE').is_file()
    record={'minecraftSource':game,'commit':commit,'sourceUrl':url,'archive':str(archive),'archiveSha256':pin,'source':str(folder),'modules':[name for name in ['fabric','forge','neoforge'] if (folder/name/'build.gradle').exists()],'license':'LGPL-3.0','launcherSourceDuplicated':False}
    records.append(record);print(game,'pinned source retained; modules',record['modules'],flush=True)
records.append({'minecraftSource':'1.21.10','commit':'0747838801a9083daae41227b9208915d6c3c3c0','source':str(root/'Build/version-rollout4095/quest-vivecraft-1.21.10'),'modules':['fabric','forge','neoforge'],'reuseExisting':True})
(dest/'COMPONENT_SOURCES.json').write_text(json.dumps(records,indent=2))
