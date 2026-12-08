#!/usr/bin/env python3
"""Exact production C boundary + preserved real HOST JLI/capture regressions."""
import argparse,os,json,subprocess,signal
from pathlib import Path
p=argparse.ArgumentParser();p.add_argument('--jdk',type=Path,required=True);p.add_argument('--output',type=Path,required=True);a=p.parse_args();src=Path(__file__).resolve().parent;root=src.parents[1];cpp=root/'shared/src/main/cpp';out=a.output.resolve();out.mkdir(parents=True,exist_ok=True);jdk=a.jdk.resolve()
subprocess.run(['python3',str(root/'tests/quest-launch-4031/run_native_regressions.py'),'--jdk',str(jdk),'--output',str(out/'preserved-4031')],check=True)
stub=out/'stubs/android';stub.mkdir(parents=True,exist_ok=True);(stub/'log.h').write_text('#pragma once\n#define ANDROID_LOG_INFO 4\n#define ANDROID_LOG_WARN 5\n#define ANDROID_LOG_ERROR 6\n#define ANDROID_LOG_DEBUG 3\nint __android_log_print(int,const char*,const char*,...);\nint __android_log_write(int,const char*,const char*);\n')
flags=['-I'+str(out/'stubs'),'-I'+str(cpp),'-I'+str(cpp/'pojav'),'-I'+str(jdk/'include'),'-I'+str(jdk/'include/linux')]
subprocess.run(['gcc','-std=c11','-D_GNU_SOURCE','-Wno-incompatible-pointer-types','-pthread',*flags,'-c',str(src/'production_jli_test.c'),'-o',str(out/'production.o')],check=True)
subprocess.run(['g++','-std=c++17','-DSPUDZWARE_CAPTURE_HOST_TEST','-pthread','-I'+str(cpp),str(out/'production.o'),str(cpp/'java_output_capture.cpp'),str(cpp/'startup_trace_core.cpp'),'-ldl','-o',str(out/'production-boundary')],check=True)
subprocess.run(['gcc','-shared','-fPIC',str(src/'aborting_jli_fixture.c'),'-o',str(out/'aborting-jli.so')],check=True)
results=[]
for case,lib,expected in [('real-invalid-option',jdk/'lib/libjli.so',1),('controlled-native-abort',out/'aborting-jli.so',-signal.SIGABRT)]:
 d=out/case;d.mkdir(exist_ok=True);process=subprocess.run([str(out/'production-boundary'),str(d),str(lib),case],capture_output=True,timeout=15);assert process.returncode==expected,(case,process.returncode,process.stderr)
 marker=(d/'platform-handler.txt').read_text();assert 'PLATFORM_HANDLER_RETAINED_BEFORE_REAL_JLI_CALL' in marker
 if case=='controlled-native-abort':assert 'ORIGINAL_PLATFORM_HANDLER_CALLED' in marker
 text=(d/'stderr.log').read_text();assert 'JLI argv audit: argc=63 slots=64 strings=63' in text and 'sentinel=NULL lifetime=through-JLI-return' in text;assert sum(line.startswith('JLI argv[') for line in text.splitlines())==63
 events=[json.loads(line) for line in (d/'events.ndjson').read_text().splitlines()];assert any(row['type']=='JLI_LAUNCH_ENTER' for row in events);assert not any(row['type']=='NATIVE_SIGNAL' for row in events);assert not (d/'native-exit.json').exists()
 results.append({'fixture':case,'host_process_result':process.returncode,'original_SIGABRT_handler_retained':True,'all_63_owned_argv_and_NULL_sentinel_audited':True,'synthetic_exit134_absent':True})
result={'status':'PASS','production_jre_launcher_C_fixtures':results,'preserved_4031_native_regressions':'PASS','scope':'HOST Linux64 only. Controlled abort is a synthetic fixture, not a headset backtrace or a pointer-tag repair. No ARM64 Android/Meta device is connected.'};(out/'result.json').write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
