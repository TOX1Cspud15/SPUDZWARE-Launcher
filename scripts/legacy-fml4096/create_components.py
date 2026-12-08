"""Prepare exact Quest-only older FML assets, preserving all old runtime recipes."""
from pathlib import Path
import datetime,difflib,hashlib,json,re,urllib.request,zipfile,shutil
R=Path(__file__).resolve().parents[2];D=R/'Reports/legacy-fml4096';A=R/'native/quest/src/main/assets';P=R/'Reports/version-rollout4095'
base=R/'Output/SPUDZWARE-QUEST-4095-VERSION-AND-LOADER-CATALOG-SIGNED.apk'
assert hashlib.file_digest(base.open('rb'),'sha256').hexdigest()=='8a68c620d8922df1f7475bbfe7c0e2dbfda50d2aa64c525f8b5e1092f7c4d226'
with zipfile.ZipFile(base) as apk:
    runtime=json.loads(apk.read('assets/spudzware-runtime.json'))
    components=json.loads(apk.read('assets/quest-vivecraft-components.json'))
    support=json.loads(apk.read('assets/quest-loader-support.json'))
host=json.loads((D/'HOST_CHECKS.json').read_text())['rows']
assert len(host)==3 and all(x['status']=='HOST_RECIPE_AND_ARCHIVE_PASSED_NOT_ANDROID_OR_VR_TESTED' for x in host)
fixture=json.loads((D/'FIXTURE.json').read_text());contract=fixture['contract']
assert len(contract['bindingClasses'])==829
assert contract['classes']==runtime['quest']['adapterContract']['classes']
assert contract not in runtime['quest']['adapterContracts'];runtime['quest']['adapterContracts'].append(contract)

source=json.loads((P/'SOURCE_BUILD_1.21.10.json').read_text())
output=R/'Output/quest4096-runtime-source';output.mkdir(exist_ok=True)
archive=output/'QuestCraft-Vivecraft-0747838801a9083daae41227b9208915d6c3c3c0.zip'
if not archive.exists():
    with urllib.request.urlopen(urllib.request.Request(source['url'],headers={'User-Agent':'SPUDZWARE-LGPL-source-retention'}),timeout=40) as response:data=response.read(8*1024*1024+1)
    assert len(data)==source['archiveBytes'] and hashlib.sha256(data).hexdigest()==source['archiveSha256']
    archive.write_bytes(data)
assert hashlib.file_digest(archive.open('rb'),'sha256').hexdigest()==source['archiveSha256']
source_root=Path(source['sourcePath']);license=(source_root/'LICENSE.md').read_bytes()
patch=[]
with zipfile.ZipFile(archive) as original:
    prefix=original.namelist()[0].split('/')[0]+'/'
    for name in ['settings.gradle','gradle.properties']:
        patch.extend(difflib.unified_diff(original.read(prefix+name).decode().splitlines(True),(source_root/name).read_text().splitlines(True),fromfile='a/'+name,tofile='b/'+name))
(output/'BUILD-ONLY.patch').write_text(''.join(patch))
shutil.copy2(source_root/'LICENSE.md',output/'LICENSE.md')
(output/'BUILD-REPRODUCE.md').write_text('''# Corresponding runtime component source
The ZIP is the exact pinned upstream QuestCraft Vivecraft source, not the launcher.
Apply BUILD-ONLY.patch: it enables existing Forge/NeoForge modules only.
Use JDK21, Gradle8.11.1 and legitimate configured Maven dependencies.
Run --no-daemon --no-parallel --max-workers=1 -Dfabric.loom.ci=true
-Dorg.gradle.jvmargs="-Xmx1024m -XX:MaxMetaspaceSize=256m -XX:ActiveProcessorCount=2"
:forge:remapJar :neoforge:remapJar. Do not redistribute Minecraft SDK outputs.
SPUDZWARE subsequently removes only desktop native resources and adds source/license
notices; no compiled game, bridge or OpenXR binding class changes. create_components.py
and COMPONENTS.json record the exact recipe and hashes. LGPLv3/dependency licenses
are retained. This source-built1.3.4 Android branch matches the reviewed mobile ABI;
newer official desktop releases do not establish Android/OpenXR compatibility.
These components are unverified on the headset and do not replace existing instances.
''')
prepared=[]
for c in fixture['components']:
    old=c['artifact'];loader=c['nativeLoader'];raw=Path(fixture['artifacts'][old['asset']]);pin=hashlib.file_digest(raw.open('rb'),'sha256').hexdigest();assert pin==old['checksum']
    relative=f'runtime/vivecraft/legacy12110/vivecraft-1.21.10-1.3.4-{loader}-android4096.jar';target=A/relative;target.parent.mkdir(parents=True,exist_ok=True)
    temporary=R/f'Build/version-rollout4095/prepared-{loader}-4096.jar';removed=[];unchanged=0
    provenance=dict(sourceRevision=source['commit'],sourceArchiveSha256=source['archiveSha256'],sourceUrl=source['url'],originalCompiledSha256=pin,
        buildOnlyPatch='Enable genuine upstream Forge/NeoForge modules',compiledClassesModified=False,headsetTested=False,
        note='Reviewed older Android/OpenXR source branch; not an official published FML release or physical certification.')
    with zipfile.ZipFile(raw) as src,zipfile.ZipFile(temporary,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=9) as dest:
        assert src.testzip() is None;assert len(src.namelist())==len(set(src.namelist()))
        for n in sorted(src.namelist()):
            if n.endswith('/'):continue
            if n.lower().endswith(('.dll','.dylib','.so','.exe','.jnilib')) or re.fullmatch(r'(?i)META-INF/[^/]+\.(SF|RSA|DSA|EC)',n):removed.append(n);continue
            info=zipfile.ZipInfo(n,date_time=(2000,1,1,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;dest.writestr(info,src.read(n));unchanged+=n.endswith('.class')
        for n,data in [('LICENSE-SPUDZWARE-COMPONENT.md',license),('SOURCE-SPUDZWARE-COMPONENT.json',json.dumps(provenance,indent=2).encode())]:
            assert n not in src.namelist();info=zipfile.ZipInfo(n,date_time=(2000,1,1,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;dest.writestr(info,data)
    assert len(removed)==15
    with zipfile.ZipFile(raw) as before,zipfile.ZipFile(temporary) as after:
        assert after.testzip() is None
        for n in before.namelist():
            if not n.endswith('/') and n not in removed:assert before.read(n)==after.read(n),n
    checksum=hashlib.file_digest(temporary.open('rb'),'sha256').hexdigest()
    if target.exists():assert hashlib.file_digest(target.open('rb'),'sha256').hexdigest()==checksum,'Never overwrite a different component'
    else:shutil.copy2(temporary,target)
    artifact=old|dict(name='SPUDZWARE source-built QuestCraft OpenXR '+loader,asset=relative,filename=target.name,checksum=checksum,size=target.stat().st_size,
        compatibilityNote='Source-built Android/OpenXR1.3.4 branch; newer desktop Vivecraft releases do not provide the reviewed Android bridge. Headset gameplay unverified.')
    new=c|dict(artifact=artifact,adapterContract=contract,platformBootstrap='ARCHITECTURY_STATIC')
    assert all(x.get('nativeLoader')!=loader or '1.21.10' not in x['minecraftVersions'] for x in components['components'])
    components['components'].append(new);prepared.append(dict(loader=loader,minecraftVersions=c['minecraftVersions'],artifact=artifact,unchangedCompiledClasses=unchanged,removedDesktopPayloads=removed))
components['revision']='quest4096-native-legacy12110'
runtime_encoded=json.dumps(runtime,separators=(',',':')).encode();assert len(runtime_encoded)<1024*1024
contract_file=R/'native/quest/runtime/legacy-fml-contract.json';contract_file.parent.mkdir(exist_ok=True)
contract_file.write_text(json.dumps(contract,indent=2))
(D/'PREPARED_RUNTIME_MANIFEST.json').write_bytes(runtime_encoded)
(A/'quest-vivecraft-components.json').write_text(json.dumps(components,indent=2))
for record in support['rows']:
    row=next((x for x in host if x['minecraftVersion']==record['minecraftVersion'] and x['loader']==record['loader']),None)
    if row:
        record.update(status='SOURCE_COMPONENT_AVAILABLE',physicalVerified=False,loaderVersion=row['loaderVersion'],
            reason='Source-built Android/OpenXR component passed host recipe, ABI and archive checks. Select this loader to resolve and review its exact runtime. Android installer and physical headset gameplay remain untested.')
support['revision']='quest4096';support['checkedDate']='2026-10-21'
(A/'quest-loader-support.json').write_text(json.dumps(support,separators=(',',':')))
report=dict(scope='Quest-only source-built components; no device installation or gameplay test',components=prepared,runtimeManifestBytes=len(runtime_encoded),
    oldProfilesChanged=0,physicalAcceptanceChanged=False,nativeLibrariesChanged=0,sourceArchive=str(archive),sourceArchiveSha256=source['archiveSha256'])
(D/'COMPONENTS.json').write_text(json.dumps(report,indent=2));print(json.dumps({k:v for k,v in report.items() if k!='components'},indent=2))
