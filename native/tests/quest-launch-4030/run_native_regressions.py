#!/usr/bin/env python3
import argparse,subprocess,json
from pathlib import Path
p=argparse.ArgumentParser();p.add_argument('--jdk',type=Path,required=True);p.add_argument('--output',type=Path,required=True);args=p.parse_args();root=Path(__file__).resolve().parents[2];out=args.output.resolve();out.mkdir(parents=True,exist_ok=True)
subprocess.run(['python3',str(root/'tests/quest-runtime-4027/run_capture_tests.py'),'--jdk',str(args.jdk),'--output',str(out/'capture')],check=True)
for fixture in ['stdio','exception','missing-main']:
 d=out/'capture'/fixture;stdout=(d/'stdout.log').read_text();stderr=(d/'stderr.log').read_text();console=(d/'console.log').read_text();events=[json.loads(l) for l in (d/'events.ndjson').read_text().splitlines()]
 assert stderr and '[SPUDZWARE-JAVA-ERR]' in console
 assert any(e['type']=='JVM_EXIT' and e['code']==1 for e in events)
 for secret in ['literal-[secret](x)$\\','split-private-secret','dont-leak','also-private']:assert secret not in stdout+stderr+console
 if fixture=='exception':assert 'IllegalStateException: host JLI fixture root' in stderr and 'Java stdout alive before exit' in stdout
subprocess.run(['g++','-std=c++17','-Wall','-Wextra','-Werror','-pthread','-I'+str(root/'quest/src/main/cpp'),str(Path(__file__).with_name('handoff_test.cpp')),'-o',str(out/'handoff-test')],check=True)
subprocess.run([str(out/'handoff-test')],check=True,timeout=5)
report={'status':'PASS','nativeCaptureFixtures':4,'separateStreamsConsoleExitFacts':3,'actualProductionPanelCompletionHelper':'PASS: bounded wait, partial cleanup, repeated stop, completion acknowledgement','scope':'Linux native capture + HOST JDK17 and production coordination helper; NOT Meta/OpenXR/Android ARM64/headset execution'};(out/'result.json').write_text(json.dumps(report,indent=2));print(json.dumps(report,indent=2))
