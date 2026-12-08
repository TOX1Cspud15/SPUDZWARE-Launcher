"""Regress working Quest behavior and check the real promoted assets before signing."""
from pathlib import Path
import subprocess,sys,json,time,shutil,re,ast
root=Path(__file__).resolve().parents[2];dest=root/'Reports/quest-living4111';assert shutil.disk_usage(root).free>3*1024**3
tree=ast.parse((root/'scripts/quest-grip4107/run_checks.py').read_text());suites=next(ast.literal_eval(n.value) for n in tree.body if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='suites' for t in n.targets))
suites.remove('QuestHostPreservation4084Test') # Historical 4083/4084-only comparison caches were removed; direct 4110 preservation is checked by package.py.
suites+=['QuestRolloutPreservation4108Test','QuestClasspath4109Test','QuestReviewedArtifact4110Test','QuestContinuousLoadingTest','QuestLiving4111RenderTest'];args=[sys.executable,str(root/'scripts/quest-living4111/build.py'),':quest:testReleaseUnitTest']
for suite in suites:args+=['--tests','net.spudzware.launcher.quest.'+suite]
args+=[':quest:assembleRelease'];start=time.monotonic();log=dest/'BUILD_AND_TESTS.log'
with log.open('wb') as output:
    process=subprocess.Popen(args,cwd=root,stdout=output,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW)
    while process.poll() is None:
        if shutil.disk_usage(root).free<768*1024**2:
            subprocess.run(['taskkill','/PID',str(process.pid),'/T','/F'],capture_output=True);raise RuntimeError('Stopped only owned build: low free disk')
        time.sleep(2)
match=re.search(r' Log: (.+)',log.read_text(errors='replace'))
if match:
    source=Path(match[1].strip())
    if source.is_file():shutil.copy2(source,dest/'BUILD_AND_TESTS_GRADLE.log')
record={'exitCode':process.returncode,'seconds':round(time.monotonic()-start,1),'workers':1,'suites':suites,'log':str(log),'hardwareExecuted':False}
(dest/'BUILD_AND_TESTS.json').write_text(json.dumps(record,indent=2));print(json.dumps(record),flush=True)
raise SystemExit(process.returncode)

