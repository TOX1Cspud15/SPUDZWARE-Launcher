"""Serial Android builds using the existing signing identity and frozen native assets."""
from pathlib import Path
import ast,hashlib,json,os,shutil,subprocess,sys,time,zipfile
ROOT=Path(__file__).resolve().parents[2]
REPORT=ROOT/'Reports/mobile-meta-live4043-4113'
BUILD=ROOT/'Build/mobile-meta-live4043-4113'
requested=sys.argv[1]
candidate=requested in {f'meta-{code}' for code in range(4114,4134)}
assert requested in ('mobile','meta') or candidate
platform='meta' if candidate else requested
if candidate:
    workspace={'meta-4114':'quest-loader-review4114','meta-4115':'quest-modpack4115','meta-4116':'quest-pack-identity4116','meta-4117':'quest-grip4117','meta-4118':'quest-launch4118','meta-4119':'quest-quick4119','meta-4120':'quest-pack-name4120','meta-4121':'quest-pack-auto4121','meta-4122':'quest-pack-archive4122','meta-4123':'quest-pack-native4123','meta-4124':'quest-pack-emi4124','meta-4125':'quest-zombie-pack4125','meta-4126':'quest-zombie-bridge4126','meta-4127':'quest-forge-resume4127','meta-4128':'quest-forge-split4128','meta-4129':'quest-forge-patch4129','meta-4130':'quest-forge-classpath4130','meta-4131':'quest-forge-client4131','meta-4132':'quest-release-catalog4132','meta-4133':'quest-tool-grip4133'}[requested]
    REPORT=ROOT/'Reports'/workspace
    BUILD=ROOT/'Build'/workspace
assert shutil.disk_usage(ROOT).free>3*1024**3
REPORT.mkdir(parents=True,exist_ok=True);BUILD.mkdir(parents=True,exist_ok=True)
if platform=='mobile':
    base=ROOT/'Output/Mobile-4042/SPUDZWARE Launcher Mobile.apk'
    expected='3e405dae0131ab8af3181710edba81e5b84f7862548e93627eed3345111f8448'
    previous=ROOT/'scripts/mobile-loading4041/phone-staging.gradle'
    assets=BUILD/'mobile-assets'
    with zipfile.ZipFile(base) as apk:
        for name in apk.namelist():
            if not name.startswith('assets/') or name.endswith('/'):continue
            target=assets/name[7:];assert target.resolve().is_relative_to(assets.resolve())
            data=apk.read(name)
            if not target.is_file() or target.read_bytes()!=data:target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(data)
    staging=previous.read_text().replace(str(ROOT/'Output/SPUDZWARE-ANDROID-4040-PURPLE-HOME-SIGNED.apk').replace('\\','/'),str(base).replace('\\','/')).replace('acb685902b06961e17d4f537ef431fb9eae847339ccde0b437e86172639fd0db',expected).replace('D:/SPUDZWARE/New/Build/mobile-loading4041/baseline-assets',str(assets).replace('\\','/')).replace('Reports/mobile-loading4041/screenshots','Reports/mobile-meta-live4043-4113/mobile-ui')
    classroot=ROOT/'Build/mobile-hosting4020'
    projects=('android','shared')
else:
    base=ROOT/'Output/Meta-4112/SPUDZWARE Launcher Meta.apk';expected='ddfc8be408fff443725f1c0218008495d3927c8f5b656d47cf1f6c49974e977f'
    staging=(ROOT/'scripts/quest-living4111/native-staging.gradle').read_text().replace('Reports/quest-living4111','Reports/mobile-meta-live4043-4113/meta-ui')
    classroot=ROOT/'Build/quest-living4111/launcher';projects=('quest','shared')
if candidate:
    if requested=='meta-4114':
        base=ROOT/'Output/Meta-4113/SPUDZWARE Launcher Meta.apk'
        expected='7919624bdbe48bf6ab2f08baea48054b4772091bc8206c7d1f1554005b743e71'
    elif requested=='meta-4115':
        base=ROOT/'Output/Meta-4114/SPUDZWARE Launcher Meta.apk'
        expected='ff43f57dcdb3c35fdd98d93bd9f377e8f8cec5da6779558fd757b36808ab28eb'
    elif requested=='meta-4116':
        base=ROOT/'Output/Meta-4115/SPUDZWARE Launcher Meta.apk'
        expected='6bf4b62e4c87a68347ccd8b9a5021b435afce61854e6ab3665b1decd9ca73fdf'
    elif requested=='meta-4117':
        base=ROOT/'Output/Meta-4116/SPUDZWARE Launcher Meta.apk'
        expected='da3d84b467d77811e8612662f344e95a905c108bb9d72ee8588a9d9eb21f6a0a'
    elif requested=='meta-4118':
        base=ROOT/'Output/Meta-4117/SPUDZWARE Launcher Meta.apk'
        expected='7cc6f2ba6f3f6f77dd3ff02d616cc639962f4190a264fbf431b018562f556067'
    elif requested=='meta-4119':
        base=ROOT/'Output/Meta-4118/SPUDZWARE Launcher Meta.apk'
        expected='22f0c8a70eef27192a26327474881ae0eb451349c3de6a507cfc8b7ed5d391d5'
    elif requested=='meta-4120':
        base=ROOT/'Output/Meta-4119/SPUDZWARE Launcher Meta.apk'
        expected='fa6c98391d4bbb58cb390f94027e5c8c87f6056843b31b8401570ae63bf16391'
    elif requested=='meta-4121':
        base=ROOT/'Output/Meta-4120/SPUDZWARE Launcher Meta.apk'
        expected='ea1c2b5592c4f5b48b77af3cf9b1131a21cfd1143f104a0a2cd3ad3f3deb2133'
    elif requested=='meta-4122':
        base=ROOT/'Output/Meta-4121/SPUDZWARE Launcher Meta.apk'
        expected='68f8bac1ad2c2c1171a5c822ce3f4b318235121b0e9143c11e35762e87cc92d8'
    elif requested=='meta-4123':
        base=ROOT/'Output/Meta-4122/SPUDZWARE Launcher Meta.apk'
        expected='abdce4d1be67ba258838405987d5182b6394d8e6c4e19ff76a310b2347776849'
    elif requested=='meta-4124':
        base=ROOT/'Output/Meta-4123/SPUDZWARE Launcher Meta.apk'
        expected='743bc31a8fbbf80dbeaeca74777bef4c1b8654d898e8e48442587f9896e9bd64'
    elif requested=='meta-4125':
        base=ROOT/'Output/Meta-4124/SPUDZWARE Launcher Meta.apk'
        expected='4a6adc497949ec8f0caac96670af2e4897e5462a0dad945f1e31058a354156c5'
    elif requested=='meta-4126':
        base=ROOT/'Output/Meta-4125/SPUDZWARE Launcher Meta.apk'
        expected='44e4900edf267e28878191ada0c7fadcc07575cac21eb5f5caf94badbf86e7d7'
    elif requested=='meta-4127':
        base=ROOT/'Output/Meta-4126/SPUDZWARE Launcher Meta.apk'
        expected='1f9b2da321003b1756e7516d0ceef06b5180e878a77252b1ab9b9d27b66d297e'
    elif requested=='meta-4128':
        base=ROOT/'Output/Meta-4127/SPUDZWARE Launcher Meta.apk'
        expected='ac10f8c00e76e45e472bf500cdadef7aa72b3f3b804fcb8efdbfde76390801d0'
    elif requested=='meta-4129':
        base=ROOT/'Output/Meta-4128/SPUDZWARE Launcher Meta.apk'
        expected='89b4e20ff83ffb7a31860a8be244be7080e534e3e3d5ef00f084f24e1c9b244c'
    elif requested=='meta-4130':
        base=ROOT/'Output/Meta-4129/SPUDZWARE Launcher Meta.apk'
        expected='afd3ae0f8c4fdf21c61a9053f2a6255c31e92eb8024f0307527e0cdd6d55627e'
    elif requested=='meta-4131':
        base=ROOT/'Output/Meta-4130/SPUDZWARE Launcher Meta.apk'
        expected='ad2df8d05195366264441d9ac63cae2a510238efd20011975bc7dd95bea8546b'
    elif requested=='meta-4132':
        base=ROOT/'Output/Meta-4131/SPUDZWARE Launcher Meta.apk'
        expected='8b1f319b06558652155ad2b7b308cb5f32b051bd0452dd017e848d021f0c8044'
    else:
        base=ROOT/'Output/Meta-4132/SPUDZWARE Launcher Meta.apk'
        expected='a63e49aabdf8df5b5968c187c8d96d88a3bd1966e90a4c7548c9c8eefce7c5f3'
    overlay=BUILD/'asset-overlay'
    overlay.mkdir(exist_ok=True)
    for name in ('quest-confirmed-play.json','quest-vr-profiles.json'):
        shutil.copy2(ROOT/'native/quest/src/main/assets'/name,overlay/name)
    staging=staging.replace("project(':quest').android.sourceSets.main.assets.setSrcDirs([])",
                            f"project(':quest').android.sourceSets.main.assets.setSrcDirs([new File('{overlay.as_posix()}')])")
    staging=staging.replace('Reports/mobile-meta-live4043-4113/meta-ui',f'Reports/{workspace}')
    if requested in ('meta-4117','meta-4118','meta-4119','meta-4120','meta-4121','meta-4122','meta-4123','meta-4124','meta-4125','meta-4126','meta-4127','meta-4133'):
        staging += f"\nallprojects {{ tasks.withType(Test).configureEach {{ systemProperty 'spudzware.quest.grip.root','{ROOT.as_posix()}' }} }}\n"
    if requested in ('meta-4125','meta-4126','meta-4127'):
        fixture=ROOT/'Build/quest-zombie-pack4125'
        staging += f"\nallprojects {{ if (path == ':shared') tasks.withType(Test).configureEach {{ systemProperty 'spudzware.quest.zombie.fixture','{fixture.as_posix()}' }} }}\n"
    if requested=='meta-4127':
        staging += f"\nallprojects {{ if (path == ':shared') tasks.withType(Test).configureEach {{ systemProperty 'spudzware.quest.forge.resume.fixture','{BUILD.as_posix()}' }} }}\n"
    if requested in ('meta-4128','meta-4129','meta-4130','meta-4131','meta-4132','meta-4133'):
        frozen=ROOT/'Build/quest-living4111/assets'
        processor_assets=BUILD/'frozen-assets-without-processor'
        processor_files={'loader-processor-bootstrap.jar','loader-processor-bootstrap.jar.sha256'}
        shutil.copytree(frozen,processor_assets,dirs_exist_ok=True,
                        ignore=lambda path,names: processor_files if Path(path)==frozen/'runtime' else ())
        staging=staging.replace("android.sourceSets.main.assets.setSrcDirs([assets])",
                                f"android.sourceSets.main.assets.setSrcDirs([new File('{processor_assets.as_posix()}'), new File('{(classroot/'shared/generated/loader-assets').as_posix()}')])")
        fixture=ROOT/'Build/quest-zombie-pack4125'
        resume=ROOT/'Build/quest-forge-resume4127'
        staging += f"\nallprojects {{ if (path == ':shared') tasks.withType(Test).configureEach {{ systemProperty 'spudzware.quest.zombie.fixture','{fixture.as_posix()}'; systemProperty 'spudzware.quest.forge.resume.fixture','{resume.as_posix()}' }} }}\n"
    if requested=='meta-4129':
        sdk=Path(os.environ['LOCALAPPDATA'])/'Android/Sdk'
        cmake=sdk/'cmake/3.22.1/bin'
        ndk=sdk/'ndk/27.2.12479018'
        helper=BUILD/'forge-deflate-android'
        with (REPORT/'DEFLATE-BUILD.log').open('w',encoding='utf-8') as log:
            subprocess.run([str(cmake/'cmake.exe'),'-G','Ninja','-S',str(ROOT/'native/shared/src/processor/c'),
                            '-B',str(helper),f'-DCMAKE_MAKE_PROGRAM={cmake/"ninja.exe"}',
                            f'-DCMAKE_TOOLCHAIN_FILE={ndk/"build/cmake/android.toolchain.cmake"}',
                            '-DANDROID_ABI=arm64-v8a','-DANDROID_PLATFORM=android-29','-DCMAKE_BUILD_TYPE=Release'],
                           check=True,stdout=log,stderr=subprocess.STDOUT)
            subprocess.run([str(cmake/'cmake.exe'),'--build',str(helper),'--parallel','1'],
                           check=True,stdout=log,stderr=subprocess.STDOUT)
        libs=BUILD/'frozen-with-forge-deflate'
        previous_libs=ROOT/'Build/quest-living4111/frozen-libs'
        shutil.copytree(previous_libs,libs,dirs_exist_ok=True)
        shutil.copy2(helper/'libspudzware_forge_deflate.so',libs/'arm64-v8a')
    if requested in ('meta-4129','meta-4130','meta-4131','meta-4132','meta-4133'):
        libs=ROOT/'Build/quest-forge-patch4129/frozen-with-forge-deflate'
        previous_libs=ROOT/'Build/quest-living4111/frozen-libs'
        staging=staging.replace(previous_libs.as_posix(),libs.as_posix()).replace('names.size()==20','names.size()==21')
        staging=staging.replace("maxHeapSize='384m';maxParallelForks=1;forkEvery=1",
                                "maxHeapSize='192m';maxParallelForks=1;forkEvery=1; jvmArgs '-XX:ActiveProcessorCount=2','-XX:+UseSerialGC','-XX:ReservedCodeCacheSize=48m'")
with base.open('rb') as f:assert hashlib.file_digest(f,'sha256').hexdigest()==expected
init=BUILD/(platform+'-staging.gradle');init.write_text(staging,encoding='utf-8')
snapshot=REPORT/(platform+'-CLASSES-BEFORE.json')
if not snapshot.exists():
    classes={}
    for project in projects:
        jar=classroot/project/'intermediates/compile_library_classes_jar/release/bundleLibCompileToJarRelease/classes.jar'
        folder=classroot/project/'intermediates/javac/release/compileReleaseJavaWithJavac/classes'
        if folder.is_dir():
            for f in folder.rglob('*.class'):classes[project+'/'+f.relative_to(folder).as_posix()]=hashlib.sha256(f.read_bytes()).hexdigest()
        else:
            with zipfile.ZipFile(jar) as z:
                for name in z.namelist():
                    if name.endswith('.class'):classes[project+'/'+name]=hashlib.sha256(z.read(name)).hexdigest()
    snapshot.write_text(json.dumps(classes,indent=2),encoding='utf-8')
private=Path('C:/Users/dmcgu/Documents/Codex/2026-10-17/files-mentioned-by-the-user-spudzware/work/run_gradle.py')
tree=ast.parse(private.read_text(encoding='utf-8'),str(private));changed=0
for node in tree.body:
    if isinstance(node,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='ROOT' for t in node.targets):
        if isinstance(node.value,ast.Call):node.value.args[0]=ast.Constant(str(ROOT/'native'))
        else:node.value=ast.Constant(str(ROOT/'native'))
        changed+=1
assert changed==1
if platform=='mobile':
    # Match by full original prefix; never read or print the secret values.
    class PhoneSigning(ast.NodeTransformer):
        def visit_Constant(self,node):
            if isinstance(node.value,str) and node.value.startswith('SPUDZWARE_QUEST_') and node.value[len('SPUDZWARE_QUEST_'):] in {'KEYSTORE','KEYSTORE_PASSWORD','KEY_ALIAS','KEY_PASSWORD','CERT_SHA256'}:
                return ast.copy_location(ast.Constant(node.value.replace('SPUDZWARE_QUEST_','SPUDZWARE_ANDROID_',1)),node)
            return node
    tree=PhoneSigning().visit(tree)
flags=['-PspudzwareVisualTests=true']
if platform=='mobile':flags+=['-PspudzwareQuestArm64Only=false','-PspudzwareQuestNativeDiagnostics=false','-PspudzwareQuestHeapTagging=on']
else:flags+=['-PspudzwareQuestReleaseUi=true','-PspudzwareQuestNativeDiagnostics=true','-PspudzwareQuestTaskIdentityTest=true','-PspudzwareQuestHeapTagging=off','-PspudzwareQuestRuntimeHost=true','-PspudzwareQuestRuntimeHostDefault=true','-PspudzwareQuestArm64Only=true']
jvm = '-Xmx640m -XX:MaxMetaspaceSize=256m -XX:ActiveProcessorCount=2 -Dfile.encoding=UTF-8'
if requested in ('meta-4129','meta-4130','meta-4131','meta-4132','meta-4133'):
    jvm = '-Xmx512m -XX:MaxMetaspaceSize=256m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC -XX:ReservedCodeCacheSize=64m -Dfile.encoding=UTF-8'
sys.argv=[str(private),'--init-script',str(init),*sys.argv[2:],'--stacktrace',*flags,'-Dorg.gradle.jvmargs='+jvm]
ast.fix_missing_locations(tree)
exec(compile(tree,str(private),'exec'),{'__file__':str(private),'__name__':'__main__'})
