from pathlib import Path
import os,subprocess
r=Path("D:/SPUDZWARE/New");b=r/"Build/quest-fresh4138";cache=Path(os.environ["USERPROFILE"])/".gradle/caches/modules-2/files-2.1"
cp=[b/"launcher/shared/intermediates/javac/release/compileReleaseJavaWithJavac/classes",b/"launcher/shared/intermediates/javac/releaseUnitTest/compileReleaseUnitTestJavaWithJavac/classes"]
for group,name,version in [("org.ow2.asm","asm","9.9"),("org.ow2.asm","asm-tree","9.9"),("junit","junit","4.13.2"),("org.hamcrest","hamcrest-core","1.3"),("org.json","json","20250517")]:
 found=list((cache/group/name/version).rglob("*.jar"));assert len(found)==1,(group,name,found);cp+=found
for p in cp:assert p.exists(),p
out=b/"matrix-classes";out.mkdir(exist_ok=True);classpath=os.pathsep.join(map(str,cp))
java=Path("D:/SPUDZWARE/TOOLS/jdk17/bin")
subprocess.run([str(java/"javac.exe"),"-cp",classpath,"-d",str(out),str(r/"native/shared/src/test/java/net/spudzware/nativecore/runtime/vr/QuestSessionFrames4138Test.java"),str(b/"VerifyRunningSessions.java")],check=True)
with (r/"Reports/quest-fresh-install4138/PROVIDER-MATRIX.log").open("w") as log:
 result=subprocess.run([str(java/"java.exe"),"-Xmx256m","-Dspudzware.project.root="+str(r),"-cp",str(out)+os.pathsep+classpath,"net.spudzware.nativecore.runtime.vr.VerifyRunningSessions",str(r)],stdout=log,stderr=subprocess.STDOUT)
print((r/"Reports/quest-fresh-install4138/PROVIDER-MATRIX.log").read_text()[-7000:]);raise SystemExit(result.returncode)
