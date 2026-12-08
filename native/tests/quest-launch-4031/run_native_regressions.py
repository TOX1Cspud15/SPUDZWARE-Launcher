#!/usr/bin/env python3
"""Production boundary/capture regressions + actual HOST JLI, never Quest gameplay acceptance."""
import argparse,subprocess,json,os,shutil
from pathlib import Path
p=argparse.ArgumentParser();p.add_argument('--jdk',type=Path,required=True);p.add_argument('--output',type=Path,required=True);a=p.parse_args();src=Path(__file__).resolve().parent;root=src.parents[1];cpp=root/'shared/src/main/cpp';out=a.output.resolve();out.mkdir(parents=True,exist_ok=True)
subprocess.run(['python3',str(root/'tests/quest-launch-4030/run_native_regressions.py'),'--jdk',str(a.jdk),'--output',str(out/'preserved-capture-handoff')],check=True)
subprocess.run(['g++','-std=c++17','-Wall','-Wextra','-Werror','-fsanitize=address,undefined','-fno-omit-frame-pointer','-I'+str(cpp),str(src/'jli_boundary_test.cpp'),'-o',str(out/'boundary-test')],check=True)
subprocess.run([str(out/'boundary-test')],check=True,timeout=5,env={**os.environ,'ASAN_OPTIONS':'detect_leaks=0'})
subprocess.run(['g++','-std=c++17','-Wall','-Wextra','-Werror','-pthread','-DSPUDZWARE_CAPTURE_HOST_TEST','-I'+str(cpp),str(src/'capture_harness.cpp'),str(cpp/'java_output_capture.cpp'),'-ldl','-rdynamic','-o',str(out/'harness')],check=True)
subprocess.run([str(a.jdk/'bin/javac'),'-d',str(out),str(src/'HealthyFixture.java'),str(root/'tests/quest-runtime-4027/CaptureFixture.java')],check=True)
results=[]
for case,expected in [('success',0),('invalid-option',1),('missing-main',1),('exception',1),('direct-_exit',23),('first-error-persist',1)]:
 d=out/case
 if d.exists():shutil.rmtree(d)
 d.mkdir();proc=subprocess.run([str(out/'harness'),case,str(d),str(a.jdk.resolve()),str(out)],capture_output=True,timeout=15);assert proc.returncode==expected,(case,proc.returncode,proc.stderr.decode(errors='replace'))
 journal=json.loads((d/'native-exit.json').read_text());assert journal['javaExitCode']==expected and journal['outputDrained'];assert journal['threadId']>0;assert journal['method']==('_exit' if case=='direct-_exit' else 'exit')
 stdout=(d/'stdout.log').read_text();stderr=(d/'stderr.log').read_text();first=(d/'first-error.log').read_text();events=[json.loads(line) for line in (d/'events.ndjson').read_text().splitlines()]
 if case=='success':assert 'JAVA_MAIN_REACHED: real HOST healthy fixture' in stdout and not first
 elif case=='invalid-option':assert 'Unrecognized VM option' in stderr and 'Unrecognized VM option' in first
 elif case=='missing-main':assert 'Could not find or load main class' in first
 elif case=='exception':assert 'IllegalStateException: host JLI fixture root' in first and 'Caused by:' in stderr
 elif case=='direct-_exit':assert 'direct halt fixture' in first
 elif case=='first-error-persist':assert 'retained.FirstError' in first and 'retained.FirstError' not in (d/'runtime.log').read_text()[-128*1024:]
 if case not in ['direct-_exit','first-error-persist']:assert any(e['type']=='JVM_OUTPUT_ACTIVE' for e in events) and any(e['type']=='JLI_LAUNCH_ENTER' for e in events)
 results.append({'fixture':case,'actual_host_exit':proc.returncode,'journal':journal,'first_error_persisted':bool(first)})
result={'status':'PASS','ASAN_UBSAN_owned_argv_and_signal_boundary':'PASS (LeakSanitizer disabled only for this host fixture: ptrace/proc task scanning unsupported)','actual_host_JLI_fixtures':results,'preserved_4027_4030_capture_handoff':'PASS','scope':'Production POSIX/boundary helpers + HOST JDK17. Not Android ARM64, ByteHook, Meta task ownership, actual Minecraft or headset acceptance.'};(out/'result.json').write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
