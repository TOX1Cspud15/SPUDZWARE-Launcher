import argparse,json,os,pathlib,subprocess
p=argparse.ArgumentParser();p.add_argument('--output',type=pathlib.Path,required=True);a=p.parse_args()
src=pathlib.Path(__file__).resolve().parent;cpp=src.parents[1]/'shared/src/main/cpp';out=a.output.resolve();out.mkdir(parents=True,exist_ok=True)
subprocess.run(['g++','-std=c++17','-pthread','-shared','-fPIC',str(src/'fake_exit_panel.cpp'),'-o',str(out/'libspudzware_quest.so')],check=True)
subprocess.run(['g++','-std=c++17','-pthread','-DSPUDZWARE_CAPTURE_HOST_TEST','-I'+str(cpp),str(src/'exit_panel_fixture.cpp'),str(cpp/'java_output_capture.cpp'),'-ldl','-o',str(out/'exit-panel')],check=True)
results=[]
for mode in ('normal','fork','immediate'):
    d=out/mode;d.mkdir(exist_ok=True);(d/'runtime.log').touch()
    run=subprocess.run([str(out/'exit-panel'),str(d),mode],env=dict(os.environ,LD_LIBRARY_PATH=str(out)),capture_output=True,text=True,timeout=8)
    assert run.returncode==0,(mode,run.returncode,run.stderr)
    events=[json.loads(x) for x in (d/'events.ndjson').read_text().splitlines()]
    journal=json.loads((d/'native-exit.json').read_text());assert journal['javaExitCode']==(1 if mode=='immediate' else -1)
    release=[x for x in events if x['type']=='XR_BOOTSTRAP_PROCESS_EXIT_RELEASE']
    assert len(release)==(0 if mode=='immediate' else 1)
    if release:assert release[0]['code']==1
    if mode=='fork':assert len([x for x in events if x['type']=='CHILD_PROCESS_EXIT'])==1
    results.append({'case':mode,'result':'PASS'})
(out/'results.json').write_text(json.dumps({'scope':'Linux host production observer + explicit fake threaded XR panel; not Meta runtime or native crash reproduction','tests':results},indent=2)+'\n')
print(json.dumps(results))
