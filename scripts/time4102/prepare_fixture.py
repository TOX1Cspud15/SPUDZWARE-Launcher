from pathlib import Path
import hashlib,json,re,shutil,subprocess
R=Path.cwd();D=R/'Reports/time4102';B=R/'Build/loader-readiness'
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
pin=D/'BASELINE_CLASSES.json'
if not pin.exists():
 config=B/'quest/generated/source/buildConfig/release/net/spudzware/launcher/quest/BuildConfig.java'
 assert 'VERSION_CODE = 4101' in config.read_text(), 'Compiled baseline must still be4101'
 classes={}
 for module in ['quest','shared']:
  folder=B/module/'intermediates/javac/release/compileReleaseJavaWithJavac/classes'
  classes[module]={p.relative_to(folder).as_posix():sha(p) for p in folder.rglob('*.class')}
  assert len(classes[module])>30
 pin.write_text(json.dumps(classes,indent=2))
 shutil.copy2(B/'quest/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml',D/'BASELINE_MANIFEST.xml')
for name in ['QuestActivity','BuildConfig']:
 if not (D/f'BASELINE_{name}.javap').exists():
  assert 'VERSION_CODE = 4101' in (B/'quest/generated/source/buildConfig/release/net/spudzware/launcher/quest/BuildConfig.java').read_text()
  p=B/'quest/intermediates/javac/release/compileReleaseJavaWithJavac/classes/net/spudzware/launcher/quest'/f'{name}.class'
  text=subprocess.check_output(['D:/SPUDZWARE/TOOLS/jdk17/bin/javap.exe','-J-Dfile.encoding=UTF-8','-p','-c','-constants','-s',str(p)],text=True,encoding='utf-8')
  (D/f'BASELINE_{name}.javap').write_text(text,encoding='utf-8')
source=R/'native/quest/src/visualTest/java/net/spudzware/launcher/quest/QuestValley4101RenderTest.java'
target=source.with_name('QuestTime4102RenderTest.java')
t=source.read_text().replace('QuestValley4101RenderTest','QuestTime4102RenderTest').replace('Reports/voxel4101','Reports/time4102')
anchor='capture(a,"APPEARANCE_PANEL.png");for(int id=5901;id<=5905;id++)assertTrue(button(a,id));'
assert t.count(anchor)==1
t=t.replace(anchor,'''capture(a,"APPEARANCE_PANEL.png");for(int id=5901;id<=5908;id++)assertTrue(button(a,id));
   SharedPreferences timePreferences=(SharedPreferences)get(a,"comfort");Map<String,?> beforeTime=new HashMap<>(timePreferences.getAll());
   for(int preset=0;preset<3;preset++){
    a.onVrAction(5906+preset);Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(preset,QuestEnvironmentTime.preset(timePreferences));
    assertEquals(preset,QuestEnvironmentTime.preset(a.getApplicationContext().getSharedPreferences("vr-comfort",0)));
    capture(a,"APPEARANCE_"+QuestEnvironmentTime.label(preset).toUpperCase(Locale.ROOT)+".png");
    Map<String,Object> afterTime=new HashMap<>(timePreferences.getAll());afterTime.remove(QuestEnvironmentTime.KEY);assertEquals(beforeTime,afterTime);
    for(int id=5901;id<=5908;id++)assertTrue(button(a,id));assertTrue(button(a,318));assertTrue(button(a,0));
    ArrayList<Integer> hit=(ArrayList<Integer>)get(a,"buttons");
    for(int i=0;i<hit.size();i+=5){int id=hit.get(i);if(id<5901||id>5908)continue;assertTrue(hit.get(i+3)>=48&&hit.get(i+4)>=48);
     for(int j=i+5;j<hit.size();j+=5){int other=hit.get(j);if(other<5901||other>5908)continue;assertFalse(new Rect(hit.get(i+1),hit.get(i+2),hit.get(i+1)+hit.get(i+3),hit.get(i+2)+hit.get(i+4)).intersect(new Rect(hit.get(j+1),hit.get(j+2),hit.get(j+1)+hit.get(j+3),hit.get(j+2)+hit.get(j+4))));}
    }
   }
   a.onVrAction(5907);Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(1,QuestEnvironmentTime.preset(timePreferences));''')
target.write_text(t)
print('4101 baseline saved;4102 actual panel/control fixture ready;launch methods unchanged.')
