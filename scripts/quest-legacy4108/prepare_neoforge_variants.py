"""Prepare genuine SDK-specific NeoForge variants for the missing6/9 minor releases."""
from pathlib import Path,PurePosixPath
import json,urllib.request,zipfile,hashlib,re,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[2];build=root/'Build/quest-legacy4108';dest=root/'Reports/quest-legacy4108';records=json.loads((dest/'COMPONENT_SOURCES.json').read_text());loaders=json.loads((dest/'LOADER_INPUTS.json').read_text())['pairs']
with urllib.request.urlopen('https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/maven-metadata.xml',timeout=30) as response:raw=response.read(2*1024*1024)
(dest/'FABRIC_API_METADATA.xml').write_bytes(raw);versions=[x.text for x in ET.fromstring(raw).findall('./versioning/versions/version')]
for game,base in [('1.21.6','1.21.8'),('1.21.9','1.21.10')]:
    if any(r['minecraftSource']==game for r in records):continue
    parent=next(r for r in records if r['minecraftSource']==base);commit=parent['commit'];archive=build/('source-'+commit+'.zip')
    if not archive.exists():
        with urllib.request.urlopen('https://codeload.github.com/QuestCraftPlusPlus/VivecraftMod/zip/'+commit,timeout=40) as response:source_bytes=response.read(12*1024*1024+1)
        assert len(source_bytes)<=12*1024*1024;archive.write_bytes(source_bytes)
    folder=build/('source-'+game+'-neoforge-'+commit[:8]);assert not folder.exists()
    with zipfile.ZipFile(archive) as source:
        assert source.testzip() is None;prefix=source.infolist()[0].filename.split('/')[0]+'/'
        for entry in source.infolist():
            if entry.is_dir():continue
            path=PurePosixPath(entry.filename[len(prefix):]);assert '..' not in path.parts and not path.is_absolute() and (entry.external_attr>>16)&0o170000!=0o120000
            target=folder/str(path);assert target.resolve().is_relative_to(folder.resolve());target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(source.read(entry))
    neo=next(x['loaderVersion'] for x in loaders if x['minecraftVersion']==game and x['loader']=='neoforge');api=sorted([x for x in versions if x.endswith('+'+game)],key=lambda s:tuple(int(x) for x in re.findall(r'\d+',s)))[-1]
    path=folder/'gradle.properties';text=path.read_text();text=re.sub(r'(?m)^minecraft_version=.*$','minecraft_version='+game,text);text=re.sub(r'(?m)^neoforge_version=.*$','neoforge_version='+neo,text);text=re.sub(r'(?m)^fabric_api_version=.*$','fabric_api_version='+api,text);path.write_text(text)
    path=folder/'neoforge/src/main/resources/META-INF/neoforge.mods.toml';text=path.read_text();text=re.sub(r'(modId = "neoforge"[\s\S]*?versionRange = ")[^"]+',r'\g<1>['+neo+',)',text);text=re.sub(r'(modId = "minecraft"[\s\S]*?versionRange = ")[^"]+',r'\g<1>['+game+']',text);path.write_text(text)
    records.append({'minecraftSource':game,'commit':commit,'source':str(folder),'archive':str(archive),'archiveSha256':hashlib.sha256(archive.read_bytes()).hexdigest(),'baseSourceVersion':base,'buildModules':['fabric','neoforge'],'buildTasks':[':neoforge:remapJar'],'sdkNeoForge':neo,'sdkFabricApi':api,'license':'LGPL-3.0','headsetTested':False})
    print(game,'NeoForge SDK variant prepared',neo,'Fabric API',api,flush=True)
(dest/'COMPONENT_SOURCES.json').write_text(json.dumps(records,indent=2))
