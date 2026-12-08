"""Run the existing optional processor-options test on the installed Windows Java25."""
from pathlib import Path
import json,subprocess
R=Path(__file__).resolve().parents[2];D=R/'Reports/loader-readiness'
java25=Path('C:/Users/dmcgu/AppData/Local/net.spudzware.launcher/java/temurin-25-x64/jdk-25.0.4.1+1-jre/bin/java.exe')
assert java25.is_file()
cache=Path('C:/Users/dmcgu/.gradle/caches/modules-2/files-2.1')
junit=next((cache/'junit/junit/4.13.2').rglob('*.jar'))
hamcrest=next((cache/'org.hamcrest/hamcrest-core/1.3').rglob('*.jar'))
compiled=R/'Build/loader-readiness/shared/intermediates/javac'
production=R/'Build/mobile-hosting4020/shared/intermediates/javac/release/compileReleaseJavaWithJavac/classes'
assert (production/'net/spudzware/nativecore/runtime/loader/LoaderProcessorJvmArguments.class').is_file()
cp=';'.join(str(p) for p in [compiled/'releaseUnitTest/compileReleaseUnitTestJavaWithJavac/classes',production,junit,hamcrest])
result=subprocess.run(['D:/SPUDZWARE/TOOLS/jdk17/bin/java.exe','-Xmx128m','-Dspudzware.host.java25.exe='+str(java25),'-cp',cp,'org.junit.runner.JUnitCore','net.spudzware.nativecore.runtime.LoaderProcessorJvmArgumentsTest'],capture_output=True,text=True,timeout=30)
(D/'HOST_JAVA25.txt').write_text(result.stdout+result.stderr)
assert result.returncode==0 and 'OK (2 tests)' in result.stdout,result.stdout+result.stderr
(D/'HOST_JAVA25.json').write_text(json.dumps({'exitCode':result.returncode,'tests':2,'passed':2,'scope':'Actual installed Windows Java25 starts with the selected modern processor JVM options. Does not run Android processors or Minecraft.'},indent=2))
print(result.stdout)
