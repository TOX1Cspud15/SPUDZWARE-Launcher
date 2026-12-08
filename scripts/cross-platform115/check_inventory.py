from pathlib import Path
import os,subprocess
R=Path('D:/SPUDZWARE/New');classes=R/'Build/cross-quest4136/host-checks';classes.mkdir(exist_ok=True)
cache=Path.home()/'.gradle/caches/modules-2/files-2.1'
deps=[next((cache/'org.ow2.asm'/name/'9.9').rglob('*.jar')) for name in ['asm','asm-tree','asm-analysis']]
deps+=[next((cache/'org.json/json/20250517').rglob('*.jar'))]
deps+=[R/'Build/cross-quest4136/launcher/shared/intermediates/javac/release/compileReleaseJavaWithJavac/classes']
deps+=list((cache/'com.squareup.okhttp3/okhttp/4.12.0').rglob('*.jar'))+list((cache/'com.squareup.okio/okio-jvm').rglob('*.jar'))+list((cache/'org.jetbrains.kotlin/kotlin-stdlib').rglob('*.jar'))
cp=os.pathsep.join(map(str,deps));jdk=R.parent/'TOOLS/jdk21/bin'
subprocess.run([str(jdk/'javac.exe'),'-cp',cp,'-d',str(classes),str(R/'scripts/cross-platform115/VerifyInventory.java')],check=True)
result=subprocess.check_output([str(jdk/'java.exe'),'-Xmx256m','-cp',str(classes)+os.pathsep+cp,'net.spudzware.nativecore.runtime.vr.VerifyInventory',str(R)],stderr=subprocess.STDOUT,text=True)
(R/'Reports/cross-platform115/quest/INVENTORY-COVERAGE.txt').write_text(result,encoding='utf-8');print(result)
