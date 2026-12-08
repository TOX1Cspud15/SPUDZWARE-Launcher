"""Retain VR-owned game surfaces across temporary Android window events."""
from pathlib import Path
import hashlib,json
R=Path('D:/SPUDZWARE/New');REPORT=R/'Reports/quest-startup-passthrough-20261123'
targets=[R/'native/shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeGameActivity.java',R/'Build/quest-surface4137/shared-runtime/net/spudzware/nativecore/runtime/RuntimeGameActivity.java']
changes=[]
for p in targets:
 b=p.read_bytes();s=b.decode('utf-8')
 replacements=[
  ('surfaceChanged(SurfaceHolder holder,int format,int w,int h){width=w;height=h;', 'surfaceChanged(SurfaceHolder holder,int format,int w,int h){if(quest&&questTakeover){lifecycle("surfaceChanged; retaining OpenXR-owned game surface");return;}width=w;height=h;'),
  ('if(!closed&&nativeReady){boolean ok=false;try{RuntimeNativeBridge.surface(changed);','if(!closed&&nativeReady&&(!quest||!questTakeover)){boolean ok=false;try{RuntimeNativeBridge.surface(changed);'),
  ('if(quest)recordQuestStartup("SURFACE_DESTROYED");if(!closed&&nativeReady)', 'if(quest)recordQuestStartup("SURFACE_DESTROYED");if(quest&&questTakeover){lifecycle("surfaceDestroyed; retaining OpenXR-owned game surface");return;}if(!closed&&nativeReady)'),
  ('if(!closed){boolean ok=false;try{input.release();QuestSdlRuntime.detachSurface();','if(!closed&&(!quest||!questTakeover)){boolean ok=false;try{input.release();QuestSdlRuntime.detachSurface();')
 ]
 for old,new in replacements:
  assert s.count(old)==1,(str(p),old)
  s=s.replace(old,new,1)
 out=s.encode('utf-8');p.write_bytes(out)
 changes.append({'path':str(p),'beforeSha256':hashlib.sha256(b).hexdigest(),'afterSha256':hashlib.sha256(out).hexdigest()})
gradle=R/'native/quest/build.gradle';b=gradle.read_bytes();old=b"versionCode 4136; versionName '0.7.24'";new=b"versionCode 4137; versionName '0.7.25'";assert b.count(old)==1;gradle.write_bytes(b.replace(old,new,1))
(REPORT/'FIX-CHANGES.json').write_text(json.dumps({'changes':changes,'version':'0.7.25','versionCode':4137,'scope':'Quest Android-window callbacks only; recheck actual XR ownership at queued execution time; keep renderer and native assets unchanged','oldBackupOverwritten':False,'physicalFriendFailureConfirmed':False},indent=2))
print('Applied guarded Quest surface handoff fix to current source and the minimal release overlay; version 0.7.25 / 4137.')
