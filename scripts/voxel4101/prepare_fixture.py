from pathlib import Path
import hashlib,json,re,shutil,subprocess
R=Path.cwd();D=R/'Reports/voxel4101';B=R/'Build/loader-readiness'
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
pin=D/'BASELINE_CLASSES.json'
if not pin.exists():
 config=B/'quest/generated/source/buildConfig/release/net/spudzware/launcher/quest/BuildConfig.java'
 assert 'VERSION_CODE = 4100' in config.read_text(), 'Compiled baseline must still be4100'
 classes={}
 for module in ['quest','shared']:
  folder=B/module/'intermediates/javac/release/compileReleaseJavaWithJavac/classes'
  classes[module]={p.relative_to(folder).as_posix():sha(p) for p in folder.rglob('*.class')}
  assert len(classes[module])>30
 pin.write_text(json.dumps(classes,indent=2))
 shutil.copy2(B/'quest/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml',D/'BASELINE_MANIFEST.xml')
for name in ['QuestActivity','BuildConfig']:
 if not (D/f'BASELINE_{name}.javap').exists():
  assert 'VERSION_CODE = 4100' in (B/'quest/generated/source/buildConfig/release/net/spudzware/launcher/quest/BuildConfig.java').read_text()
  p=B/'quest/intermediates/javac/release/compileReleaseJavaWithJavac/classes/net/spudzware/launcher/quest'/f'{name}.class'
  text=subprocess.check_output(['D:/SPUDZWARE/TOOLS/jdk17/bin/javap.exe','-J-Dfile.encoding=UTF-8','-p','-c','-constants','-s',str(p)],text=True,encoding='utf-8')
  (D/f'BASELINE_{name}.javap').write_text(text,encoding='utf-8')
source=R/'native/quest/src/visualTest/java/net/spudzware/launcher/quest/QuestValley4100RenderTest.java'
target=source.with_name('QuestValley4101RenderTest.java')
target.write_text(source.read_text().replace('QuestValley4100RenderTest','QuestValley4101RenderTest').replace('Reports/valley4100','Reports/voxel4101'))
print('4100 compiled classes and manifest checkpointed;4100 render fixture ready; production Java unchanged.')
