"""Only the five background-drawing hooks may differ in the existing VR loop."""
from pathlib import Path
import hashlib,json,re
root=Path(__file__).resolve().parents[2];report=root/'Reports/quest-living4111'
text=(root/'native/quest/src/main/cpp/vr_home.cpp').read_bytes().decode('utf-8')
hooks=[
 ('#include "vr_valley_shaders.h"\r\n#include "vr_living_panorama.h"','#include "vr_valley_shaders.h"'),
 ('spudzware::PlayerRenderer player;spudzware::LivingPanorama panorama;','spudzware::PlayerRenderer player;'),
 ('        if(!panorama.init(env,activity))__android_log_write(ANDROID_LOG_WARN,"SPUDZWARE-SCENE","Panorama unavailable; retaining original procedural sky");\r\n',''),
 ('if(!panorama.draw(matrix,views[eye].pose.position.x,views[eye].pose.position.y,views[eye].pose.position.z,environment.skyCount,float(frame.predictedDisplayTime%1000000000000LL)/1000000000.f,launchPanel?1.f:float(homeTimePreset.load(std::memory_order_relaxed))))',''),
 ('if(context!=EGL_NO_CONTEXT){panorama.destroy();player.destroy();','if(context!=EGL_NO_CONTEXT){player.destroy();')]
for current,original in hooks:
    assert text.count(current)==1,current
    text=text.replace(current,original,1)
assert text.encode('utf-8')==(report/'vr_home.before.cpp.txt').read_bytes(),'Non-scenery renderer/launch change'
pins=json.loads((report/'PRESERVED.json').read_text(encoding='utf-8'))
fixtureTest='native/quest/src/visualTest/java/net/spudzware/launcher/quest/QuestClasspath4109Test.java'
original=(report/'QuestClasspath4109Test.before.java.txt').read_bytes().decode('utf-8')
assert hashlib.sha256(original.encode('utf-8')).hexdigest()==pins[fixtureTest]
expected=original.replace('    File artifact(String name)throws Exception{return new File(inputs().getJSONObject(name).getString("path"));}',
    '    File fixtureFile(String path){String normalized=path.replace(\'\\\\\',\'/\');String previous="C:/SPUDZWARE/New/";return normalized.startsWith(previous)?new File(root,normalized.substring(previous.length())):new File(path);}\r\n    File artifact(String name)throws Exception{return fixtureFile(inputs().getJSONObject(name).getString("path"));}',1)
expected=expected.replace('new File(inputs().getJSONObject(game).getString("path")).toPath()','fixtureFile(inputs().getJSONObject(game).getString("path")).toPath()',1)
assert expected.encode('utf-8')==(root/fixtureTest).read_bytes(),'Unexpected fixture-test change'
reviewTest='native/quest/src/visualTest/java/net/spudzware/launcher/quest/QuestReviewedArtifact4110Test.java'
original=(report/'QuestReviewedArtifact4110Test.before.java.txt').read_bytes().decode('utf-8')
assert hashlib.sha256(original.encode('utf-8')).hexdigest()==pins[reviewTest]
helper='    File fixtureFile(String path){String normalized=path.replace(\'\\\\\',\'/\');String previous="C:/SPUDZWARE/New/";return normalized.startsWith(previous)?new File(root,normalized.substring(previous.length())):new File(path);}\r\n'
expected=original.replace('    JSONObject copy(JSONObject value)throws Exception',helper+'    JSONObject copy(JSONObject value)throws Exception',1)
expected=expected.replace('new File(witnesses.getJSONObject(pin.getString("minecraftVersion")).getString("path")).toPath()','fixtureFile(witnesses.getJSONObject(pin.getString("minecraftVersion")).getString("path")).toPath()',1)
assert expected.encode('utf-8')==(root/reviewTest).read_bytes(),'Unexpected review fixture-test change'
for name,expected in pins.items():
    if name in [fixtureTest,reviewTest]:continue
    with (root/name).open('rb') as stream:actual=hashlib.file_digest(stream,'sha256').hexdigest()
    assert actual==expected,'Protected file changed: '+name
for name in ['vr_living_panorama.h','vr_panorama_data.h','vr_panorama_shaders.h']:
    source=(root/'native/quest/src/main/cpp'/name).read_text(encoding='utf-8')
    assert not re.search(r'\b(?:xr[A-Z]\w*|egl[A-Z]\w*|JNIEXPORT|JLI_Launch|launchAction)\s*\(',source),name
result={'sceneryHooks':5,'allOtherVrLoopBytesUnchanged':True,'protectedFilesUnchanged':len(pins),
 'openXrEglLifecycleInputFadeAndMinecraftHandoffUnchanged':True,'questJavaAndAllExistingShadersAndGeometryUnchanged':True,
 'phoneAndWindowsWorkUnchanged':True,'onlyAdditionalTestChangeIsHistoricalFixturePathRebase':True}
(report/'SCOPE-VERIFICATION.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf-8')
print(json.dumps(result))
