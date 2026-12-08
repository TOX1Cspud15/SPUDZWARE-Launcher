"""Reconstruct every allowed integration edit against4101; reject other changes."""
from pathlib import Path
import re,subprocess
R=Path(__file__).resolve().parents[2];BASE='checkpoint/quest4101-voxel-world-candidate'
def run(*args):return subprocess.check_output([str(x) for x in args],cwd=R,text=True,encoding='utf-8')
def old(p):return run('git','show',BASE+':'+p)
def verify_source():
 activity='native/quest/src/main/java/net/spudzware/launcher/quest/QuestActivity.java'
 expected=old(activity).replace('    private native void nativeAppearance(int side,int pose);','    private native void nativeAppearance(int side,int pose);\n    private native void nativeEnvironmentTime(int preset);')
 expected=expected.replace('case 5905:QuestHomeAppearance.savePose(comfort,2);break;','case 5905:QuestHomeAppearance.savePose(comfort,2);break;case 5906:QuestEnvironmentTime.save(comfort,QuestEnvironmentTime.DAY);break;case 5907:QuestEnvironmentTime.save(comfort,QuestEnvironmentTime.SUNSET);break;case 5908:QuestEnvironmentTime.save(comfort,QuestEnvironmentTime.NIGHT);break;')
 expected=expected.replace('if(!HOST_RENDER){nativeAppearance(QuestHomeAppearance.side(comfort),QuestHomeAppearance.pose(comfort));}','if(!HOST_RENDER){nativeEnvironmentTime(QuestEnvironmentTime.preset(comfort));nativeAppearance(QuestHomeAppearance.side(comfort),QuestHomeAppearance.pose(comfort));}')
 actual=(R/activity).read_text()
 def remove_appearance(s):
  a=s.index('    private void appearancePage(');b=s.index('    private void checkGame(',a)
  return s[:a]+'<APPEARANCE_PAGE>\n'+s[b:],s[a:b]
 stripped,body=remove_appearance(actual);assert stripped==remove_appearance(expected)[0],'Unrelated Activity operation changed'
 calls=set(re.findall(r'\b([A-Za-z_]\w*)\s*\(',re.sub(r'"(?:[^"\\]|\\.)*"','""',body)))
 assert calls<={'appearancePage','glass','text','button','preset','label','toUpperCase','side','pose'},calls
 for p in run('git','ls-tree','-r','--name-only',BASE,'--','native/quest/src/main/java').splitlines():
  if p!=activity:assert (R/p).read_text()==old(p),p
 cpp='native/quest/src/main/cpp/vr_home.cpp';expected=old(cpp)
 expected=expected.replace('struct Layout {','// Cosmetic home state; never read by the game or launch-panel lifecycle.\nstd::atomic<int> homeTimePreset{1};\nstruct Layout {')
 expected=expected.replace('glUniform1f(glGetUniformLocation(program,"homeScene"),launchPanel?0.f:1.f);','glUniform1f(glGetUniformLocation(program,"homeScene"),launchPanel?0.f:1.f);glUniform1f(glGetUniformLocation(program,"timePreset"),launchPanel?1.f:float(homeTimePreset.load(std::memory_order_relaxed)));')
 expected+='''
// A home-only uniform update. No surface, scene rebuild or lifecycle request.
extern "C" JNIEXPORT void JNICALL Java_net_spudzware_launcher_quest_QuestActivity_nativeEnvironmentTime(JNIEnv*,jobject,jint preset){
 if(launchPanel.load())return;homeTimePreset.store(preset>=0&&preset<=2?int(preset):1,std::memory_order_relaxed);
}
'''
 assert (R/cpp).read_text()==expected,'Native session/frame/input/loading/handoff operation changed'
 allowed={'native/quest/build.gradle',activity,'native/quest/src/main/java/net/spudzware/launcher/quest/QuestEnvironmentTime.java',cpp,
 'native/quest/src/main/cpp/vr_enchanted_valley.h','native/quest/src/main/cpp/vr_valley_shaders.h','native/quest/src/main/cpp/shaders/valley.frag','native/quest/src/main/cpp/shaders/valley.vert',
 'native/quest/src/visualTest/java/net/spudzware/launcher/quest/QuestTime4102RenderTest.java','native/quest/src/visualTest/java/net/spudzware/launcher/quest/QuestEnvironmentTime4102Test.java'}
 changes=run('git','diff','--name-only',BASE,'--','native').splitlines();assert set(changes)<=allowed,changes
 frozen=['native/shared','native/phone','native/quest/src/main/AndroidManifest.xml','native/quest/src/main/cpp/vr_environment.h',
 'native/quest/src/main/cpp/vr_player_renderer.h','native/quest/src/main/cpp/vr_player_mesh.h','native/quest/src/main/cpp/vr_home_appearance.h']
 assert not run('git','diff',BASE,'--',*frozen).strip()
 assert (R/'native/quest/build.gradle').read_text()==old('native/quest/build.gradle').replace('versionCode 4101','versionCode 4102').replace('0.7.0-quest-voxel-world101','0.7.0-quest-day-night102')
 vertex='native/quest/src/main/cpp/shaders/valley.vert'
 previous=old(vertex).split('void main(){',1)[1]
 current=(R/vertex).read_text().split('void main(){',1)[1].replace('    nightWarmth=homeScene>.5&&timePreset>1.5?warmPool():0.;\n','')
 assert current==previous,'Vertex position/motion/decode operation changed'
 return dict(baseline=BASE,allExistingJavaOperationsPreservedExceptAppearancePageAndNewCosmeticActionsUniformCall=True,
 existingFrameSessionCompositionEglInputLifecycleLoadingAndGameHandoffOperationsPreserved=True,
 loadingUniformExplicitlyLockedToSunsetAndSetterRefusesDuringLoading=True,manifestUnchangedExceptVersion=True,
 sharedPhoneAndAllOtherQuestJavaSourceUnchanged=True,vertexPositionsMotionsAndPlayerPlacementUnchanged=True,
 changedNativeFiles=changes,addedJniExport='Java_net_spudzware_launcher_quest_QuestActivity_nativeEnvironmentTime')

def compare_compiled_activity(before,after):
 def methods(s):
  chunks=re.split(r'(?m)^(  (?:public|private|protected) [^\n]*\([^\n]*\);)\n',s);out={}
  for i in range(1,len(chunks),2):
   if '    Code:' in chunks[i+1]:out[chunks[i]]=re.sub(r'#\d+','#CP',chunks[i+1].strip())
  return out
 oldMethods=methods(before);newMethods=methods(after);assert oldMethods.keys()<=newMethods.keys()
 changed=[n.strip() for n in oldMethods if oldMethods[n]!=newMethods[n]]
 for n in changed:assert any(x in n for x in [' appearancePage(',' drawMenuPanel(',' lambda$onVrAction$']),('Unrelated compiled method changed',n)
 assert oldMethods.keys()==newMethods.keys()
 assert '  private native void nativeEnvironmentTime(int);' in after
 return dict(unchangedExistingMethods=len(oldMethods)-len(changed),changedMethods=changed,addedNativeDeclaration='private native void nativeEnvironmentTime(int);')

if __name__=='__main__':
 import json
 print(json.dumps(verify_source(),indent=2))
