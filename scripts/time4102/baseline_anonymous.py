from pathlib import Path
import subprocess,json,hashlib
R=Path.cwd();B=R/'Build/loader-readiness';T=R/'Build/time4102/reference';src=T/'source/net/spudzware/launcher/quest/QuestActivity.java';src.parent.mkdir(parents=True,exist_ok=True);out=T/'classes';out.mkdir(exist_ok=True)
src.write_text(subprocess.check_output(['git','show','checkpoint/quest4101-voxel-world-candidate:native/quest/src/main/java/net/spudzware/launcher/quest/QuestActivity.java'],text=True),encoding='utf-8')
cp=['C:/Users/dmcgu/AppData/Local/Android/Sdk/platforms/android-35/android.jar',str(B/'shared/intermediates/javac/release/compileReleaseJavaWithJavac/classes'),str(B/'quest/intermediates/javac/release/compileReleaseJavaWithJavac/classes'),str(B/'quest/intermediates/compile_and_runtime_not_namespaced_r_class_jar/release/processReleaseResources/R.jar')]
cmd=['D:/SPUDZWARE/TOOLS/jdk17/bin/javac.exe','-J-Xmx256m','-J-XX:ActiveProcessorCount=2','-g','-source','17','-target','17','-encoding','UTF-8','-proc:none','-classpath',';'.join(cp),'-d',str(out),str(src)]
p=subprocess.run(cmd,capture_output=True,text=True,timeout=60);(R/'Reports/time4102/BASELINE_RECOMPILE.txt').write_text(p.stdout+p.stderr);assert p.returncode==0,p.stdout+p.stderr
pins=json.loads((R/'Reports/time4102/BASELINE_CLASSES.json').read_text())['quest']
for n in ['QuestActivity$1.class','QuestActivity$2.class','QuestActivity$3.class']:
 f=out/'net/spudzware/launcher/quest'/n;h=hashlib.sha256(f.read_bytes()).hexdigest();assert h==pins['net/spudzware/launcher/quest/'+n],('Baseline recompile mismatch',n,h)
 target=R/'Reports/time4102'/('BASELINE_'+n[:-6]+'.javap');target.write_text(subprocess.check_output(['D:/SPUDZWARE/TOOLS/jdk17/bin/javap.exe','-J-Dfile.encoding=UTF-8','-p','-c','-constants','-s',str(f)],text=True,encoding='utf-8'),encoding='utf-8')
print('All three baseline anonymous classes reproduced byte-for-byte; disassembly saved for current comparison.')
