#!/usr/bin/env python3
"""Run exact native capture core + actual host JDK JLI. No Quest/device claims."""
import argparse,subprocess,json,hashlib
from pathlib import Path
p=argparse.ArgumentParser();p.add_argument('--jdk',type=Path,required=True);p.add_argument('--output',type=Path,required=True);a=p.parse_args();src=Path(__file__).resolve().parent;cpp=src.parents[1]/'shared/src/main/cpp';out=a.output.resolve();out.mkdir(parents=True,exist_ok=True)
subprocess.run(['g++','-std=c++17','-Wall','-Wextra','-Werror','-pthread','-DSPUDZWARE_CAPTURE_HOST_TEST','-I'+str(cpp),str(src/'capture_harness.cpp'),str(cpp/'java_output_capture.cpp'),'-ldl','-rdynamic','-o',str(out/'harness')],check=True)
subprocess.run([str(a.jdk/'bin/javac'),'-d',str(out),str(src/'CaptureFixture.java')],check=True)
results=[]
for fixture in ['failure','stdio','exception','missing-main']:
 d=out/fixture;d.mkdir(exist_ok=True)
 proc=subprocess.run([str(out/'harness'),fixture,str(d),str(a.jdk.resolve()),str(out)],capture_output=True,timeout=15)
 result={'fixture':fixture,'exit_code':proc.returncode}
 if fixture=='failure':assert proc.returncode==0 and b'original stdout remains open' in proc.stdout
 else:
  text=(d/'runtime.log').read_text();tags=(d/'tags.log').read_text();exit=json.loads((d/'native-exit.json').read_text());assert proc.returncode==1 and exit['javaExitCode']==1 and exit['outputDrained'],(fixture,proc.returncode,text,tags,exit)
  assert 'SPUDZWARE-JAVA-ERR' in tags
  if fixture=='stdio':
   for value in ['literal-[secret](x)$\\','split-private-secret','dont-leak','also-private']:assert value not in text and value not in tags,(value,text)
   for value in ['ClassNotFoundException','Quest 🎮 控制','[oversized Java output line omitted]','final line without newline']:assert value in text,(value,text)
   assert 'SPUDZWARE-JAVA-OUT' in tags
  elif fixture=='exception':
   for value in ['Java stdout alive before exit','IllegalStateException: host JLI fixture root','Caused by: java.lang.ClassNotFoundException: fixture.Missing']:assert value in text,(fixture,value,text)
  else:assert 'Could not find or load main class missing.fixture.Main' in text
  assert 'SPUDZWARE-DRAIN-' not in text
  result.update(journal=exit,log_sha256=hashlib.sha256((d/'runtime.log').read_bytes()).hexdigest())
 results.append(result)
report={'status':'PASS','scope':'Linux native core + host JDK17 JLI; not Android ARM64/Quest/ByteHook/device acceptance','fixtures':results};(out/'result.json').write_text(json.dumps(report,indent=2));print(json.dumps(report,indent=2))
