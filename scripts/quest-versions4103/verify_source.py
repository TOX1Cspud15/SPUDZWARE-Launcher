from pathlib import Path
import subprocess,json,hashlib
R=Path(__file__).resolve().parents[2];B=R/'Build/quest-versions4103/methods';B.mkdir(exist_ok=True)
TOOL=R/'Build/deck4098/host';JAVA=Path('D:/SPUDZWARE/TOOLS/jdk21/bin/java.exe')
def methods(path):
    text=subprocess.check_output([str(JAVA),'-Xmx128m','-cp',str(TOOL),'MethodSourceAudit',str(path)],text=True)
    return dict(line.split('\t') for line in text.splitlines())
p='native/quest/src/main/java/net/spudzware/launcher/quest/QuestActivity.java'
old=subprocess.check_output(['git','show','quest/environment-time4102:'+p]);baseline=B/'QuestActivity.java';baseline.write_bytes(old)
current=(R/p).read_text();normalized=B/'QuestActivityNormalized.java'
normalized.write_text(current.replace('QuestItemGrip.applyDefault(instances,profile);\n                ',''))
a=methods(baseline);c=methods(R/p);n=methods(normalized);changed=[k for k in a if a[k]!=c.get(k)]
assert set(changed)=={'launchGame(JSONObject,boolean)','onVrAction(int)','settingsPage(Canvas)'},changed
for k in a:
    if k.startswith('launchGame('):assert a[k]==n[k],k
assert a.keys()==c.keys()
result={'QuestActivity':{'methods':len(a),'unchanged':len(a)-len(changed),'changed':changed,
    'launchMethodsExactAfterRemovingOnlyItemPreferenceCall':True,'noNewLaunchAuthorizationCaching':True}}
for name in ['runtime/RuntimeGameActivity.java','MicrosoftAuth.java']:
    path='native/shared/src/main/java/net/spudzware/nativecore/'+name
    original=subprocess.check_output(['git','show','HEAD:'+path])
    assert original.replace(b'\r\n',b'\n')==(R/path).read_bytes().replace(b'\r\n',b'\n')
    result[name]={'sourceUnchangedFromCurrentWindowsPhoneCheckpoint':True,'sha256':hashlib.sha256((R/path).read_bytes()).hexdigest()}
(R/'Reports/quest-versions4103/METHOD_BOUNDARY.json').write_text(json.dumps(result,indent=2))
print(json.dumps(result,indent=2))
