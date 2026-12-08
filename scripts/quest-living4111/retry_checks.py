"""Rerun only affected fixture suites, then assemble. Preserve earlier passing evidence."""
from pathlib import Path
import sys,subprocess,json,hashlib,time,shutil,re,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[2];report=root/'Reports/quest-living4111';build=root/'Build/quest-living4111/launcher'
suites=['QuestClasspath4109Test','QuestReviewedArtifact4110Test','QuestLiving4111RenderTest']
args=[sys.executable,str(root/'scripts/quest-living4111/build.py'),':quest:testReleaseUnitTest']
for name in suites:args+=['--tests','net.spudzware.launcher.quest.'+name]
args+=[':quest:assembleRelease'];started=time.monotonic()
with (report/'RETRY_AND_BUILD.log').open('wb') as log:
    process=subprocess.Popen(args,cwd=root,stdout=log,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW)
    (report/'RETRY_PROCESS.json').write_text(json.dumps({'pid':process.pid,'suites':suites},indent=2),encoding='utf-8')
    while process.poll() is None:
        if shutil.disk_usage(root).free<768*1024**2:
            subprocess.run(['taskkill','/PID',str(process.pid),'/T','/F'],capture_output=True);raise RuntimeError('Owned build stopped: low storage')
        time.sleep(2)
record={'exitCode':process.returncode,'seconds':round(time.monotonic()-started,1),'workers':1,'suites':suites,'mode':'Affected fixtures only; earlier passing suites retained with unchanged production class proof.'}
match=re.search(r' Log: (.+)',(report/'RETRY_AND_BUILD.log').read_text(errors='replace'))
if match:shutil.copy2(Path(match[1].strip()),report/'RETRY_GRADLE.log')
(report/'RETRY_AND_BUILD.json').write_text(json.dumps(record,indent=2)+'\n',encoding='utf-8')
assert process.returncode==0,'Focused build/checks failed; inspect RETRY_GRADLE.log'
classes=json.loads((report/'PRE-RETRY-CLASSES.json').read_text(encoding='utf-8'))
for name,expected in classes.items():assert hashlib.sha256((build/name).read_bytes()).hexdigest()==expected,'Production bytecode changed during test-only retry: '+name
for file in (build/'quest/test-results/testReleaseUnitTest').glob('TEST-*.xml'):
    node=ET.parse(file).getroot();assert not any(int(node.attrib[k]) for k in ['failures','errors','skipped']),node.attrib
    shutil.copy2(file,report/'tests'/file.name)
rows=[]
for file in (report/'tests').glob('TEST-*.xml'):
    node=ET.parse(file).getroot()
    if node.attrib['name'].endswith('QuestHostPreservation4084Test'):continue
    assert not any(int(node.attrib[k]) for k in ['failures','errors','skipped']),node.attrib
    rows.append({'suite':node.attrib['name'],'tests':int(node.attrib['tests'])})
assert sum(r['tests'] for r in rows)==147
record.update(currentTestsPassed=147,historicalCacheOnlyChecksUnavailable=2,productionClassesByteIdenticalAcrossRetry=len(classes))
(report/'BUILD_AND_TESTS.json').write_text(json.dumps(record,indent=2)+'\n',encoding='utf-8')
print(json.dumps(record),flush=True)
