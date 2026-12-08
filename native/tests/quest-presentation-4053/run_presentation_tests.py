#!/usr/bin/env python3
"""Compile/execute the production recorder on POSIX; no fake driver success claims."""
from pathlib import Path
import argparse, hashlib, json, os, shutil, subprocess
p=argparse.ArgumentParser()
p.add_argument('--output',required=True,type=Path)
p.add_argument('--ndk',required=True,type=Path)
p.add_argument('--openxr-include',required=True,type=Path)
p.add_argument('--compiler',default='g++')
a=p.parse_args();src=Path(__file__).resolve().parent;cpp=src.parents[1]/'shared/src/main/cpp'
out=a.output.resolve();out.mkdir(parents=True,exist_ok=True);headers=out/'headers'
include=next((a.ndk/'toolchains/llvm/prebuilt').glob('*/sysroot/usr/include'))
for folder in ['EGL','KHR']:shutil.copytree(include/folder,headers/folder,dirs_exist_ok=True)
bins={}
for profile in ['production','small_normal_budget']:
    binary=out/('presentation-'+profile)
    command=[a.compiler,'-std=c++17','-O1','-g','-pthread','-DANDROID','-I'+str(cpp),'-I'+str(headers),'-I'+str(a.openxr_include),str(src/'presentation_fixture.cpp'),str(cpp/'xr_presentation_diagnostics.cpp'),'-o',str(binary)]
    if profile!='production':command.insert(1,'-DSPUDZWARE_PRESENTATION_SMALL_HOST_BOUNDS')
    result=subprocess.run(command,capture_output=True,text=True,timeout=120)
    (out/(profile+'-compile.txt')).write_text(result.stdout+result.stderr,encoding='utf-8')
    assert result.returncode==0,(profile,result.stdout,result.stderr);bins[profile]=binary

def records(folder):
    items=[]
    for file in folder.glob('*.ndjson'):
        text=file.read_text(encoding='utf-8');rows=[json.loads(line) for line in text.splitlines()]
        if '-tail-' in file.name:
            if not rows:continue # An unused alternating slot starts empty.
            assert rows[0]['kind']=='TAIL_HEADER' and rows[-1]['kind']=='TAIL_COMPLETE'
            assert rows[0]['generation']==rows[-1]['generation']
            assert len([r for r in rows if 'seq' in r])<=8192
        items.extend(rows)
    dedup={r['seq']:r for r in items if 'seq' in r}
    return sorted(dedup.values(),key=lambda r:r['seq']),items

results=[]
for mode in ['disabled','knowncolor','missing','noncanonical','symlinkdir','collision','flow','array','anomalies','limits','invalid_flags','nonfinite','concurrent','budget','loss_pending']:
    folder=out/mode;folder.mkdir(exist_ok=False);target=str(folder);sentinel=out/(mode+'-sentinel')
    if mode=='missing':target=str(folder/'absent')
    if mode=='noncanonical':target=str(folder)+'/.'
    if mode=='symlinkdir':
        link=out/'directory-link';link.symlink_to(folder);target=str(link)
    if mode=='collision':
        sentinel.write_text('UNCHANGED_SENTINEL',encoding='utf-8');(folder/'xr-presentation-tail-a.ndjson').symlink_to(sentinel)
    profile='small_normal_budget' if mode=='budget' else 'production'
    result=subprocess.run([str(bins[profile]),mode,target],text=True,capture_output=True,timeout=30)
    (out/(mode+'.txt')).write_text(result.stdout+result.stderr,encoding='utf-8')
    assert result.returncode==0,(mode,result.stdout,result.stderr)
    files=[f for f in folder.iterdir() if not f.is_symlink()]
    if mode in ['disabled','knowncolor','missing','noncanonical','symlinkdir','collision']:
        assert not files,(mode,files)
        if mode=='collision':assert sentinel.read_text()=='UNCHANGED_SENTINEL'
        results.append({'fixture':mode,'status':'PASS','files':0});continue
    rows,allrows=records(folder);assert rows and len(files)==3
    for row in rows:
        if row['kind']!='RECORD_OVERFLOW':
            assert row['boottimeNs']>0 and row['monotonicNs']>0 and row['realtimeNs']>0
            assert row['pid']>0 and row['tid']>0
        assert not row['recordTruncated'],(mode,row)
    assert all(f.stat().st_size <= (16*1024 if mode=='budget' else 16*1024*1024) if f.name=='xr-presentation.ndjson' else f.stat().st_size<=8192*1280+4096 for f in files)
    kind=lambda k:[r for r in rows if r['kind']==k]
    if mode in ['flow','nonfinite']:
        waits=kind('WAIT_IMAGE_RETURN');assert waits[0]['data']['index']==2 and waits[0]['data']['result']==1
        releases=kind('RELEASE_IMAGE_RETURN');assert [r['data']['index'] for r in releases[:3]]==[2,2,2]
        assert [r['data']['result'] for r in releases[:3]]==[-37,-2,0]
        images=kind('END_FRAME_IMAGE');projection=[r for r in images if 'fov' in r['data'] or 'fovFinite' in r['data']]
        assert projection[0]['data']['releasedIndex']==2 and projection[0]['data']['releasedTexture']==3002
        assert projection[1]['data']['releasedIndex']==1 and projection[1]['data']['releasedTexture']==3101
        assert projection[0]['data']['queueDepth']==2 and projection[0]['data']['hasSuccessfulRelease']
        assert kind('API_RETURN')[2]['data']['result']==9 # second endFrame is discarded
        assert kind('PIXEL_CAPTURE_ANNOTATION')[0]['data']['index']==projection[0]['data']['releasedIndex']
        assert any(r['data']['sessionState']==4 for r in kind('END_FRAME_ENTRY'))
        assert any(not r['data']['chainKnown'] for r in images)
        assert any(r['data'].get('hasSuccessfulRelease') is False for r in images)
        if mode=='nonfinite':assert projection[0]['data']['positionFinite'] is False
    if mode=='array':
        images=[r['data'] for r in kind('END_FRAME_IMAGE') if r['data']['layer']==0]
        assert [r['arrayIndex'] for r in images]==[0,1]
        assert [r['releasedIndex'] for r in images]==[1,1]
    if mode=='loss_pending':
        waits=kind('WAIT_IMAGE_RETURN');assert [r['data']['result'] for r in waits]==[1,3]
        assert [r['data']['alreadyWaited'] for r in waits]==[False,False]
        entry=kind('END_FRAME_ENTRY')[0]['data'];assert entry['frame']==2 and entry['predictedDisplayTime']==99887766
        image=kind('END_FRAME_IMAGE')[0]['data'];assert image['mappingKnown'] and image['releasedIndex']==1 and image['releaseFrame']==2
        assert kind('RELEASE_IMAGE_RETURN')[0]['data']['result']==3
    if mode=='anomalies':
        assert kind('ACQUIRE_RETURN')[1]['data']['duplicatePendingIndex']
        assert any(r['data']['callOrderAnomaly'] for r in kind('WAIT_IMAGE_RETURN'))
        assert all(not r['data']['mappingKnown'] for r in kind('END_FRAME_IMAGE'))
    if mode=='limits':
        assert kind('LAYER_CAPACITY_LIMIT') and kind('VIEW_CAPACITY_LIMIT')
        assert not kind('ACQUIRE_RETURN')[-1]['data']['mappingKnown']
    if mode=='invalid_flags':
        for r in kind('LOCATED_VIEW'):
            assert not r['data']['positionValid'] and 'position' not in r['data']
            assert r['data']['orientationValid'] and r['data']['orientation']==[0,0,0,1]
    if mode=='concurrent':
        calls=[r['call'] for r in kind('API_BEGIN')];assert len(calls)==2000 and len(set(calls))==2000
        assert len({r['tid'] for r in kind('API_BEGIN')})==4
    if mode=='budget':
        headers=[r for r in allrows if r['kind']=='TAIL_HEADER'];assert any(r['normalBudgetReached'] for r in headers)
        assert any(r['data'].get('marker')=='AFTER_NORMAL_BUDGET_EXIT_TAIL' for r in rows)
        assert any(r['overwrittenTotal']>0 for r in headers)
    results.append({'fixture':mode,'status':'PASS','recordsRetained':len(rows),'bytes':sum(f.stat().st_size for f in files),'profile':profile})
report={'status':'PASS','scope':'Production metadata recorder on POSIX; no OpenXR runtime, headset, GL, or presentation repair verified','normalLimitProduction':16*1024*1024,'tailLimitEach':8192*1280+4096,'fixtures':results,'sourceSha256':hashlib.sha256((cpp/'xr_presentation_diagnostics.cpp').read_bytes()).hexdigest()}
(out/'result.json').write_text(json.dumps(report,indent=2)+'\n',encoding='utf-8');print(json.dumps(report,indent=2))
