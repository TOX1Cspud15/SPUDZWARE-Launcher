#!/usr/bin/env python3
"""Run real host allocator/unwinder fixtures. Never call fake pointers as memory."""
import argparse,json,os,signal,subprocess
from pathlib import Path
p=argparse.ArgumentParser();p.add_argument('--output',type=Path,required=True);a=p.parse_args();src=Path(__file__).resolve().parent;cpp=src.parents[1]/'shared/src/main/cpp';out=a.output.resolve();out.mkdir(parents=True,exist_ok=True)
results=[]
for sanitizer in (False,True):
 executable=out/('allocator-sanitized' if sanitizer else 'allocator-host')
 flags=['-fsanitize=address,undefined','-fno-sanitize-recover=all'] if sanitizer else []
 subprocess.run(['g++','-std=c++17','-O1','-g','-fno-omit-frame-pointer','-rdynamic','-Wall','-Wextra','-Werror','-Wno-use-after-free',*flags,'-pthread','-I'+str(cpp),str(src/'allocator_fixture.cpp'),str(cpp/'startup_trace_core.cpp'),'-ldl','-o',str(executable)],check=True)
 for case in ('tag-observation','abort','protected-slot','concurrent','disabled'):
  if sanitizer and case in ('abort','tag-observation'):continue
  directory=out/(('sanitized-' if sanitizer else '')+case);directory.mkdir(exist_ok=True)
  env=os.environ.copy();env['ASAN_OPTIONS']='detect_leaks=0:abort_on_error=1';run=subprocess.run([str(executable),str(directory),case],env=env,capture_output=True,timeout=20)
  (directory/'host-stderr.txt').write_bytes(run.stderr);assert run.returncode==(-signal.SIGABRT if case=='abort' else 0),(case,sanitizer,run.returncode,run.stderr)
  data=(directory/'native-allocator.ring').read_bytes();assert len(data)==4096+64*16384
  records=[data[4096+i*16384:4096+(i+1)*16384].split(b'\0',1)[0].decode() for i in range(64)];records=[r for r in records if r]
  if case=='tag-observation':
   assert len(records)==1;record=records[0];assert 'allocation=0xb4000078adb380e0' in record and 'input=0x78adb380e0' in record and 'allocationKnown=true tagChanged=true' in record
   assert 'ALLOCATION_CALLER' in record and 'CALLER_LR' in record and 'FRAME_00' in record and 'tid=' in record
  if case=='abort':assert any(r.startswith('STATE=ENTERED') and 'FRAME_00' in r for r in records)
  if case=='protected-slot':assert any(r.startswith('STATE=ENTERED') and '\nsequence=1\n' in r for r in records)
  if case=='concurrent':assert len(records)==64 and all(r.startswith('STATE=COMPLETED') for r in records)
  if case=='disabled':assert records==[]
  if case!='disabled':assert 'buildId=' in (directory/'native-modules.txt').read_text()
  results.append({'fixture':case,'sanitizers':sanitizer,'status':'PASS','hostReturn':run.returncode})
result={'status':'PASS','fixtures':results,'scope':'Linux x86_64 host only. No Android/Quest native crash reproduced, no headset backtrace, no pointer repair or A/B result claimed. ASan/UBSan used; container LeakSanitizer disabled.'};(out/'result.json').write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
