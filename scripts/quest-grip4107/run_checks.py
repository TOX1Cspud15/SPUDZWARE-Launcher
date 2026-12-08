from pathlib import Path
import subprocess,sys,json,time,shutil
R=Path(__file__).resolve().parents[2];D=R/'Reports/quest-grip4107';D.mkdir(exist_ok=True)
assert shutil.disk_usage(R).free>3*1024**3
suites=['QuestMetadataReview4107Test','QuestDiscord4107Test','QuestHotbar4107Test','QuestConfirmation4106Test','QuestFabricReview4105Test','QuestConfirmation4105Test','QuestLaunchAttempt4104Test','QuestMenuAsync4104Test','QuestItemGrip4103Test','QuestVersionFamily4103Test','QuestRelease4091Test','QuestAcceptance4094Test','QuestMenuWork4095Test','QuestMenuLatest4095Test','QuestRuntimeHostTest','QuestHostBoundaryTest.staleHomeRenderingAndInputHaveHostGuards','QuestBootOwnership4059Test','QuestHostAdmission4084Test','QuestHostPreservation4084Test','QuestLauncherHandoff4061Test','QuestDeck4098Test','QuestEnvironmentTime4102Test']
args=[sys.executable,str(R/'scripts/quest-grip4107/build.py'),':quest:testReleaseUnitTest']
for name in suites:args+=['--tests','net.spudzware.launcher.quest.'+name]
args+=[':quest:assembleRelease'];start=time.monotonic()
with (D/'BUILD_AND_TESTS.log').open('wb') as output:
    p=subprocess.Popen(args,cwd=R,stdout=output,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW)
    while p.poll() is None:
        if shutil.disk_usage(R).free<512*1024**2:
            subprocess.run(['taskkill','/PID',str(p.pid),'/T','/F'],capture_output=True)
            raise RuntimeError('Stopped owned build: low disk space')
        time.sleep(2)
code=p.returncode
(D/'BUILD_AND_TESTS.json').write_text(json.dumps({'exitCode':code,'seconds':round(time.monotonic()-start,1),'workers':1,'suites':suites,'log':str(D/'BUILD_AND_TESTS.log')},indent=2))
print('Quest4107 build + tests exit',code,flush=True)
raise SystemExit(code)
