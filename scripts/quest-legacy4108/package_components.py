"""Prepare checked component candidates; production catalogs remain untouched here."""
from pathlib import Path
import json,hashlib,zipfile,re,shutil,io,tomllib,datetime
root=Path(__file__).resolve().parents[2];dest=root/'Reports/quest-legacy4108';store=root/'Build/quest-legacy4108/components';store.mkdir(exist_ok=True)
sources=json.loads((dest/'COMPONENT_SOURCES.json').read_text());catalog=json.loads((root/'native/quest/src/main/assets/quest-vivecraft-components.json').read_text())['components'];template=next(c for c in catalog if c.get('nativeLoader')=='forge' and '1.21.10' in c['minecraftVersions']);fabric_template=next(c for c in catalog if '1.21.10' in c['minecraftVersions'] and c.get('bootstrap')=='FABRIC_ENTRYPOINT')
targets=json.loads((dest/'UPSTREAM_INVENTORY.json').read_text())['targets'];published={(r['minecraftVersion'],r['loader']) for r in json.loads((dest/'LOADER_INPUTS.json').read_text())['pairs'] if r['published']};builds=[]
for path in sorted(dest.glob('*RESULTS-*.json')):
    if path.name.startswith(('NATIVE_RESULTS-','PLATFORM_RESULTS-')):builds+=json.loads(path.read_text())
chosen={}
for build in builds:
    if build['exitCode']!=0:continue
    for item in build['jars']:
        path=Path(item)
        if not path.is_file():continue
        match=re.search(r'-(fabric|forge|neoforge)\.jar$',path.name)
        if match:chosen[(build['minecraft'],match[1])]=(build,path)
records=[];contracts={}
def version_key(v):return tuple(int(x) for x in v.split('.'))
def matches(v,text):
    if isinstance(text,list):return any(matches(v,x) for x in text)
    if text.startswith('[') and text.endswith(']') and ',' not in text:return v==text[1:-1]
    if text and text[0] in '[(' and text[-1] in '])':
        left,right=text[1:-1].split(',');key=version_key(v)
        return (not left or key>=version_key(left) if text[0]=='[' else not left or key>version_key(left)) and (not right or key<=version_key(right) if text[-1]==']' else not right or key<version_key(right))
    return v==text
for (game,loader),(build,path) in sorted(chosen.items()):
    if loader=='fabric' and game!='1.21.3':continue
    source=next(x for x in sources if x['minecraftSource']==game);out=store/('vivecraft-'+game+'-'+loader+'-android4108.jar');raw_sha=hashlib.sha256(path.read_bytes()).hexdigest();removed=[]
    with zipfile.ZipFile(path) as original:
        assert original.testzip() is None;assert len(original.namelist())==len(set(original.namelist()))
        classes={name:hashlib.sha256(original.read(name)).hexdigest() for name in template['adapterContract']['classes']}
        if loader=='fabric':
            metadata=json.loads(original.read('fabric.mod.json'));mod_version=metadata['version'];declared=metadata['depends']['minecraft'];contract={'openxrBindingSha256':fabric_template['adapterContract']['openxrBindingSha256'],'classes':classes};native_loader=None
            nested=[name for name in original.namelist() if name.endswith('.jar') and 'openxr' in name and 'natives-' not in name]
            assert nested and all(hashlib.sha256(original.read(name)).hexdigest()==contract['openxrBindingSha256'] for name in nested),'Nested OpenXR binding differs from the preserved Quest runtime'
        else:
            metadata=tomllib.loads(original.read('META-INF/'+('mods.toml' if loader=='forge' else 'neoforge.mods.toml')).decode());mod_version=next(m['version'] for m in metadata['mods'] if m['modId']=='vivecraft');dependencies=metadata['dependencies']['vivecraft'];declared=next(x['versionRange'] for x in dependencies if x['modId']=='minecraft');native_loader=loader
            bindings={name:hashlib.sha256(original.read(name)).hexdigest() for name in original.namelist() if name.startswith('org/lwjgl/openxr/') and name.endswith('.class')}
            assert bindings==template['adapterContract']['bindingClasses'],'OpenXR Java/native ABI changed; investigate rather than admitting it'
            contract={'bindingMode':'ROOT_SHADED','classes':classes,'bindingClasses':bindings}
        games=[v for v in targets if matches(v,declared) and (loader=='fabric' or (v,loader) in published)];assert games,(game,loader,declared)
        contract_key=hashlib.sha256(json.dumps(contract,sort_keys=True,separators=(',',':')).encode()).hexdigest();contracts[contract_key]=contract
        with zipfile.ZipFile(out,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=6) as adapted:
            for name in sorted(original.namelist()):
                if name.endswith('/'):continue
                if name.lower().endswith(('.dll','.dylib','.so','.exe','.jnilib')) or re.fullmatch(r'(?i)META-INF/[^/]+\.(SF|RSA|DSA|EC)',name):removed.append(name);continue
                entry=zipfile.ZipInfo(name,date_time=(2000,1,1,0,0,0));entry.compress_type=zipfile.ZIP_DEFLATED
                with original.open(name) as inp,adapted.open(entry,'w') as output:shutil.copyfileobj(inp,output,65536)
            patch=dest/('ANDROID_'+game+'_SOURCE.patch');assert patch.is_file(),'Snapshot the restored source settings first'
            provenance={'sourceCommit':source['commit'],'upstreamCompiledSha256':raw_sha,'adaptation':'Remove desktop native resources only; all class bytes preserved','sourcePortPatch':patch.name,'sourcePatchSha256':hashlib.sha256(patch.read_bytes()).hexdigest(),'license':'LGPL-3.0','headsetTested':False}
            for name,data in [('SPUDZWARE-COMPONENT-SOURCE.json',json.dumps(provenance,indent=2).encode()),('SPUDZWARE-COMPONENT-LICENSE.md',(Path(source['source'])/'LICENSE.md').read_bytes())]:
                assert name not in original.namelist();entry=zipfile.ZipInfo(name,date_time=(2000,1,1,0,0,0));entry.compress_type=zipfile.ZIP_DEFLATED;adapted.writestr(entry,data)
        with zipfile.ZipFile(out) as adapted:
            assert adapted.testzip() is None
            for name in original.namelist():
                if not name.endswith('/') and name not in removed:assert original.read(name)==adapted.read(name),name
    pin=hashlib.sha256(out.read_bytes()).hexdigest();asset='runtime/vivecraft/quest4108/'+out.name
    record={'minecraftVersions':games,'artifact':{'name':'Source-built Quest Android OpenXR '+loader,'version':mod_version,'filename':out.name,'asset':asset,'checksum':pin,'size':out.stat().st_size,'source':'https://github.com/Vivecraft/VivecraftMod' if game=='1.21.3' else 'https://github.com/QuestCraftPlusPlus/VivecraftMod','sourceRevision':source['commit'],'license':'LGPL-3.0','provider':'DeviceCompat.Mobile + MCOpenXR','adaptation':'STRIP_DESKTOP_NATIVE_PAYLOADS_V1'},'adapterContract':contract,'minimumJava':21,'depends':metadata['depends'] if loader=='fabric' else {},'bootstrap':'FABRIC_ENTRYPOINT' if loader=='fabric' else 'NATIVE_FML'}
    if native_loader:record.update(nativeLoader=loader,platformBootstrap=template.get('platformBootstrap',{}))
    records.append({'sourceVersion':game,'loader':loader,'preparedJar':str(out),'component':record,'removed':removed,'compiledSha256':raw_sha,'headsetTested':False});print(game,loader,'prepared for',','.join(games),'classes unchanged',flush=True)
(dest/'PREPARED_COMPONENTS.json').write_text(json.dumps({'components':records,'contracts':contracts,'productionCatalogModified':False},indent=2));print('Prepared',len(records),'real source-built component candidates')
