from pathlib import Path
import subprocess,sys,time,shutil,json
R=Path.cwd();D=R/'Reports/time4102'
assert shutil.disk_usage(R).free>3*1024**3
suites=['QuestDeck4098Test','QuestEnvironmentTime4102Test','QuestTime4102RenderTest','QuestValley4099QualityTest','QuestRelease4091Test','QuestAcceptance4094Test','QuestMenuWork4095Test','QuestMenuLatest4095Test','QuestRuntimeHostTest','QuestHostBoundaryTest','QuestBootOwnership4059Test','QuestHostAdmission4084Test','QuestHostPreservation4084Test','QuestLauncherHandoff4061Test']
args=[sys.executable,str(R/'scripts/time4102/build.py'),':quest:testReleaseUnitTest']
for s in suites:args+=['--tests','net.spudzware.launcher.quest.'+s]
args+=[':quest:assembleRelease']
start=time.monotonic()
with (D/'GRADLE_BUILD.log').open('wb') as out:
 p=subprocess.Popen(args,cwd=R,stdout=out,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW)
 while p.poll() is None:
  if shutil.disk_usage(R).free<512*1024**2:
   subprocess.run(['taskkill','/PID',str(p.pid),'/T','/F'],capture_output=True)
   raise SystemExit('Stopped owned build:free space below512MiB')
  time.sleep(2)
code=p.returncode
(D/'GRADLE_BUILD.json').write_text(json.dumps(dict(result='PASSED' if code==0 else 'FAILED',exitCode=code,seconds=round(time.monotonic()-start,1),workers=1,scope='Quest scenery and Appearance preset controls only; game launch operations and game libraries unchanged'),indent=2))
print('Quest build and selected tests', 'PASSED' if code==0 else 'FAILED',flush=True)
raise SystemExit(code)
