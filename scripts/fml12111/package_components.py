"""Prepare two Quest-only components after real isolated recipe/archive tests pass."""
from pathlib import Path
import difflib,hashlib,json,re,shutil,zipfile
R=Path(__file__).resolve().parents[2];D=R/'Reports/fml12111';A=R/'native/quest/src/main/assets'
host=json.loads((D/'HOST_CHECKS.json').read_text())['rows']
assert len(host)==2 and all(x['status']=='HOST_RECIPE_AND_ARCHIVE_PASSED_NOT_ANDROID_OR_VR_TESTED' and not x['hardwareVerified'] for x in host)
source=json.loads((D/'QC_SOURCE_PREPARATION.json').read_text());S=Path(source['sourcePath'])
fixture=json.loads((D/'FIXTURE.json').read_text())
base=R/'Output/SPUDZWARE-QUEST-4096-LEGACY-LOADERS-SIGNED.apk'
assert hashlib.file_digest(base.open('rb'),'sha256').hexdigest()=='0e42fab28b69cce9712ed64faed50ea58883d136d162dbd70926dce0da76307e'
with zipfile.ZipFile(base) as z:
    components=json.loads(z.read('assets/quest-vivecraft-components.json'));support=json.loads(z.read('assets/quest-loader-support.json'))
    runtime=json.loads(z.read('assets/spudzware-runtime.json'))['quest']
out=R/'Output/quest4097-runtime-source';out.mkdir(exist_ok=True)
archive=out/('Vivecraft-'+source['revision']+'.zip')
if archive.exists():assert hashlib.file_digest(archive.open('rb'),'sha256').hexdigest()==source['sha256']
else:shutil.copy2(source['sourceArchive'],archive)
for name,path in [('LICENSE.md',S/'LICENSE.md'),('BUILD-ONLY.patch',D/'BUILD-ONLY.patch'),('SOURCE.json',D/'QC_SOURCE_PREPARATION.json'),('PUBLISHER_INPUTS.json',D/'PUBLISHER_INPUTS.json')]:shutil.copy2(path,out/name)
shutil.copy2(Path(__file__),out/Path(__file__).name)
shutil.copy2(R/'scripts/fml12111/build_components.py',out/'build_components.py')
patches=[]
with zipfile.ZipFile(archive) as src:
    prefix=src.namelist()[0].split('/')[0]+'/'
    for name in ['forge/build.gradle','neoforge/build.gradle']:
        patches.extend(difflib.unified_diff(src.read(prefix+name).decode().splitlines(True),(S/name).read_text().splitlines(True),fromfile='a/'+name,tofile='b/'+name))
assert ''.join(patches)==(D/'BUILD-ONLY.patch').read_text()
prepared=[]
for c in fixture['components']:
    assert c['adapterContract'] in [runtime['adapterContract']]+runtime['adapterContracts']
    loader=c['nativeLoader'];raw=Path(fixture['artifacts'][c['artifact']['asset']]);assert hashlib.file_digest(raw.open('rb'),'sha256').hexdigest()==c['artifact']['checksum']
    relative=f'runtime/vivecraft/fml12111/vivecraft-1.21.11-1.3.7-{loader}-android4097.jar'
    target=A/relative;target.parent.mkdir(parents=True,exist_ok=True)
    temporary=R/f'Build/fml12111/prepared-{loader}-4097.jar';removed=[];class_count=0
    provenance=dict(repository=source['repository'],sourceRevision=source['revision'],sourceArchiveSha256=source['sha256'],buildPatchSha256=hashlib.sha256((D/'BUILD-ONLY.patch').read_bytes()).hexdigest(),rawCompiledSha256=c['artifact']['checksum'],compiledClassesModified=False,headsetTested=False,
                    note='QuestCraft-derived native FML source, existing Android dependency enabled for FML packaging. Official desktop availability is not Quest verification.')
    with zipfile.ZipFile(raw) as z,zipfile.ZipFile(temporary,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=9) as dest:
        assert z.testzip() is None
        for name in sorted(z.namelist()):
            if name.endswith('/'):continue
            if name.lower().endswith(('.dll','.dylib','.so','.exe','.jnilib')) or re.fullmatch(r'(?i)META-INF/[^/]+\.(SF|RSA|DSA|EC)',name):removed.append(name);continue
            info=zipfile.ZipInfo(name,date_time=(2000,1,1,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;dest.writestr(info,z.read(name));class_count+=name.endswith('.class')
        for name,data in [('LICENSE-SPUDZWARE-COMPONENT.md',(S/'LICENSE.md').read_bytes()),('SOURCE-SPUDZWARE-COMPONENT.json',json.dumps(provenance,indent=2).encode())]:
            assert name not in z.namelist();info=zipfile.ZipInfo(name,date_time=(2000,1,1,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;dest.writestr(info,data)
    with zipfile.ZipFile(raw) as original,zipfile.ZipFile(temporary) as after:
        assert after.testzip() is None and len(removed)==15
        for name in original.namelist():
            if not name.endswith('/') and name not in removed:assert original.read(name)==after.read(name),name
    checksum=hashlib.file_digest(temporary.open('rb'),'sha256').hexdigest()
    if target.exists():assert hashlib.file_digest(target.open('rb'),'sha256').hexdigest()==checksum,'Refusing to overwrite different component'
    else:shutil.copy2(temporary,target)
    artifact=c['artifact']|dict(asset=relative,checksum=checksum,size=target.stat().st_size,filename=target.name,compatibilityNote='Exact QuestCraft-derived1.21.11 Android/OpenXR1.3.7 source; native FML module. Build/host checks only; headset gameplay unverified.')
    assert not any(x.get('nativeLoader')==loader and '1.21.11' in x['minecraftVersions'] for x in components['components'])
    components['components'].append(c|dict(artifact=artifact));prepared.append(dict(loader=loader,artifact=artifact,unchangedCompiledClasses=class_count,removedDesktopPayloads=removed))
components['revision']='quest4097-native-fml12111'
(A/'quest-vivecraft-components.json').write_text(json.dumps(components,indent=2))
for row in support['rows']:
    case=next((x for x in host if x['minecraftVersion']==row['minecraftVersion'] and x['loader']==row['loader']),None)
    if case:row.update(status='SOURCE_COMPONENT_AVAILABLE',physicalVerified=False,loaderVersion=case['loaderVersion'],reason='Source-built native1.21.11 Android/OpenXR component passed local recipe/ABI/archive checks. Resolve and review; Android installation and physical VR gameplay remain untested.')
support['revision']='quest4097';(A/'quest-loader-support.json').write_text(json.dumps(support,separators=(',',':')))
record=dict(components=prepared,source=source,correspondingSource=str(archive),existingRuntimeContractsUnchanged=True,physicalAcceptanceUnchanged=True,installed=False)
(D/'COMPONENTS.json').write_text(json.dumps(record,indent=2));shutil.copy2(D/'COMPONENTS.json',out/'COMPONENTS.json')
(out/'BUILD-REPRODUCE.md').write_text('''# Corresponding native FML runtime source
Exact CADIndie/VivecraftMod source023dfb875b6b6a3afe7153a6af7dbec8d22939b6.
Keep the included LGPLv3 license and all dependency notices. Apply BUILD-ONLY.patch;
it enables the existing Android OpenXR binding declarations in Forge/NeoForge only.
JDK21, Gradle8.11.1, legitimate upstream Maven dependencies. Run --no-daemon
--no-parallel --max-workers=1 -Dfabric.loom.ci=true
-Dorg.gradle.jvmargs="-Xmx1024m -XX:MaxMetaspaceSize=256m -XX:ActiveProcessorCount=2"
:forge:remapJar :neoforge:remapJar. Preserve complete source and build patch.
package_components.py records stripping15desktop native resources and adding
license/provenance entries; every retained compiled class and resource is exact.
These host scripts expect the surrounding launcher report tree for input pins.
No Minecraft SDK artifacts are redistributed here. No physical gameplay claim.
''')
print(json.dumps(dict(newComponents=len(prepared),runtimeContractsChanged=False,physicallyVerified=False),indent=2))
