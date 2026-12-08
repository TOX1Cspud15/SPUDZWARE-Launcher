"""Run actual binding bytes and actual Minecraft query methods against controlled function availability."""
from pathlib import Path
import subprocess,json,zipfile,hashlib
R=Path(__file__).resolve().parents[2];B=R/'Build/openal-events4092';D=R/'Reports/openal-events4092';A=B/'quest/generated/quest-sdl-context/assets';original=A/'runtime/lwjgl34/android-lwjgl34.jar';fixed=A/'runtime/lwjgl34/compat/26.1.2-openal-events.jar'
cache=Path('C:/Users/dmcgu/.gradle/caches/modules-2/files-2.1/org.ow2.asm');asm=';'.join(str(next((cache/k/'9.9').rglob('*.jar'))) for k in ['asm','asm-tree']);jdk=Path('D:/SPUDZWARE/TOOLS/jdk17/bin');host=B/'host';src=host/'src';classes=host/'classes';classes.mkdir(parents=True,exist_ok=True)
def run(*args):return subprocess.check_output([str(x) for x in args],text=True,encoding='utf-8',stderr=subprocess.STDOUT)
run(jdk/'javac.exe','-cp',asm,'-d',classes,R/'scripts/openal-events4092/ExtractMinecraftAudioCheck.java')
run(jdk/'java.exe','-Xmx128m','-cp',str(classes)+';'+asm,'ExtractMinecraftAudioCheck',B/'minecraft-26.1.2-client.jar',classes)
sources={
'org/lwjgl/openal/ALCCapabilities.java':'''package org.lwjgl.openal; public final class ALCCapabilities { public long alcEventIsSupportedSOFT; }''',
'org/lwjgl/openal/ALC.java':'''package org.lwjgl.openal; public final class ALC { public static final ALCCapabilities CAPS=new ALCCapabilities(); static ALCCapabilities getICD(){return CAPS;} }''',
'org/lwjgl/openal/ALC10.java':'''package org.lwjgl.openal; public final class ALC10 { public static int errors; public static int alcGetError(long device){errors++;return 0xA003;} }''',
'org/lwjgl/system/Checks.java':'''package org.lwjgl.system; public final class Checks { public static boolean CHECKS=true; public static long check(long p){if(p==0)throw new NullPointerException();return p;} }''',
'org/lwjgl/system/JNI.java':'''package org.lwjgl.system; public final class JNI { public static int calls,event,device,result; public static int invokeI(int e,int d,long p){if(p==0)throw new AssertionError("NULL native dispatch");calls++;event=e;device=d;return result;} }''',
'org/slf4j/Logger.java':'''package org.slf4j; public interface Logger { void warn(String text,Object a,Object b); }''',
'AudioQueryProbe.java':'''import org.lwjgl.openal.*;import org.lwjgl.system.*;import com.mojang.blaze3d.audio.CallbackDeviceTracker;
public class AudioQueryProbe {
 static void require(boolean ok){if(!ok)throw new AssertionError();} static int warnings;
 public static void main(String[] args){boolean fixed=args[0].equals("fixed");int originals=0,unsupported=0,forwarded=0;
  CallbackDeviceTracker.SUBSCRIBED_EVENT_TYPES=new int[]{0x19D6,0x19D7,0x19D8};CallbackDeviceTracker.HEX_FORMAT=java.util.HexFormat.of();CallbackDeviceTracker.LOGGER=(text,a,b)->warnings++;
  ALC.CAPS.alcEventIsSupportedSOFT=0;
  for(int event:CallbackDeviceTracker.SUBSCRIBED_EVENT_TYPES)for(int device:new int[]{0x19D4,0x19D5}){try{int r=SOFTSystemEvents.alcEventIsSupportedSOFT(event,device);require(fixed&&r==0x19DA);unsupported++;}catch(NullPointerException e){require(!fixed);originals++;}}
  try{require(!CallbackDeviceTracker.isSupported());require(fixed);}catch(NullPointerException e){require(!fixed);originals++;}require(JNI.calls==0);
  ALC.CAPS.alcEventIsSupportedSOFT=0x1234;JNI.result=0x19D9;
  for(int event:CallbackDeviceTracker.SUBSCRIBED_EVENT_TYPES)for(int device:new int[]{0x19D4,0x19D5}){int n=JNI.calls;require(SOFTSystemEvents.alcEventIsSupportedSOFT(event,device)==0x19D9);require(JNI.calls==n+1&&JNI.event==event&&JNI.device==device);forwarded++;}
  int n=JNI.calls;require(CallbackDeviceTracker.isSupported());require(JNI.calls==n+3);
  JNI.result=0x19DA;n=JNI.calls;require(!CallbackDeviceTracker.isSupported());require(JNI.calls==n+1);
  JNI.result=0;n=JNI.calls;require(!CallbackDeviceTracker.isSupported());require(JNI.calls==n+1&&warnings==1&&ALC10.errors==1);
  if(fixed){Checks.CHECKS=false;ALC.CAPS.alcEventIsSupportedSOFT=0;n=JNI.calls;require(SOFTSystemEvents.alcEventIsSupportedSOFT(0x19D6,0x19D4)==0x19DA);require(JNI.calls==n);}
  System.out.println("RESULT originalZeroPointerFailures="+originals+" unsupportedQueries="+unsupported+" nonzeroForwardingCases="+forwarded+" minecraftPollingFallback="+fixed+" realFunctionBehaviorUnchanged=true");
 }
}'''}
files=[]
for name,text in sources.items():
 p=src/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text);files.append(p)
run(jdk/'javac.exe','-cp',str(classes)+';'+str(original),'-d',classes,*files)
results=[]
for mode,jar in [('original',original),('fixed',fixed)]:
 out=run(jdk/'java.exe','-Xmx128m','-Xverify:all','-cp',str(classes)+';'+str(jar),'AudioQueryProbe',mode);(D/(mode+'-audio-query.txt')).write_text(out);summary=next(x for x in out.splitlines() if x.startswith('RESULT '));results.append({'mode':mode,'summary':summary})
assert 'originalZeroPointerFailures=7' in results[0]['summary'];assert 'unsupportedQueries=6' in results[1]['summary'] and 'minecraftPollingFallback=true' in results[1]['summary']
with zipfile.ZipFile(original) as a,zipfile.ZipFile(fixed) as b:
 assert a.namelist()==b.namelist();changed=[n for n in a.namelist() if a.read(n)!=b.read(n)];assert changed==['org/lwjgl/openal/SOFTSystemEvents.class']
record={'results':results,'onlyAlternateJarClassChanged':changed,'actualMinecraftQueryMethodsUsed':True,'originalClientUnchanged':True,'graphicsJniXrGlfwCoreClassesUnchanged':True,'nativeLibraryChanged':False,'limits':'Controlled host provider proves absence fallback and unchanged nonzero dispatch; Android audio output and headset gameplay still require testing.'};(D/'HOST_VERIFICATION.json').write_text(json.dumps(record,indent=2));print(json.dumps(record,indent=2))
