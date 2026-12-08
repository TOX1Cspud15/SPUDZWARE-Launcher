"""Execute the real server adapter on Linux with fixture libraries, never a JVM/server."""
from pathlib import Path
import subprocess,os,shutil,json
r=Path(__file__).resolve().parents[2];b=r/'Build/mobile-touch4034/host-fixture';d=r/'Reports/mobile-touch4034';b.mkdir(parents=True,exist_ok=True);apk=b/'apk-libs';apk.mkdir(exist_ok=True);checks=[]
def build(*args):subprocess.run(['g++','-std=c++17']+list(map(str,args)),check=True)
def write(name,s):p=b/name;p.write_text(s);return p
cxx=write('cxx.cpp','extern "C" int fixture_cxx(){return 7;}');build('-shared','-fPIC',cxx,'-Wl,-soname,libc++_shared.so','-o',apk/'libc++_shared.so')
jvm=write('jvm.cpp','extern "C" int fixture_cxx();extern "C" int fixture_jvm(){return fixture_cxx();}')
stub=write('empty.cpp','extern "C" int fixture_java(){return 1;}')
jli=write('jli.cpp',r'''#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <unistd.h>
extern "C" int JLI_Launch(int argc,char** argv,int,const char**,int,const char**,const char*,const char*,const char*,const char*,unsigned char,unsigned char,unsigned char,int){
std::string home=getenv("JAVA_HOME"),path=getenv("LD_LIBRARY_PATH");
if(path.rfind(home+"/lib/server:",0)!=0){puts("FIXTURE_PREFIX_REEXEC_REQUIRED");return 91;}
if(path.find("apk-libs")==std::string::npos){puts("FIXTURE_APK_PATH_MISSING");return 92;}
if(argc!=2)return 93;
if(!strcmp(argv[1],"--fixture-wait")){puts("FIXTURE_WAIT_READY");fflush(stdout);sleep(2);return 0;}
if(strcmp(argv[1],"-version"))return 94;
printf("FIXTURE_JLI_OK %s\n",home.c_str());return 0;}
''')
runner=apk/'libspudzware_java.so';build(r/'native/android/src/main/cpp/java_runner.cpp','-ldl','-o',runner)
roots=[]
for major in [17,21,25]:
 home=b/('java-'+str(major));(home/'lib/server').mkdir(parents=True,exist_ok=True);work=b/('work-'+str(major));work.mkdir(exist_ok=True);roots.append((home,work))
 build('-shared','-fPIC',jvm,'-L'+str(apk),'-l:libc++_shared.so','-o',home/'lib/server/libjvm.so');build('-shared','-fPIC',jli,'-o',home/'lib/libjli.so')
 for name in ['libverify.so','libjava.so','libnet.so','libnio.so','libzip.so','libjimage.so']:build('-shared','-fPIC',stub,'-o',home/'lib'/name)
 env=os.environ.copy();env['LD_LIBRARY_PATH']=str(home/'lib/server')+':'+str(home/'lib')+':'+str(apk)
 args=[str(runner),'--runtime',str(home),'--workdir',str(work),'-version'];x=subprocess.run(args,env=env,capture_output=True,text=True);assert x.returncode==0 and 'FIXTURE_JLI_OK' in x.stdout,(x.stdout,x.stderr);checks.append('Java'+str(major)+' prefix and APK dependency path at JLI entry')
 if major==25:
  env.pop('LD_LIBRARY_PATH');x=subprocess.run(args,env=env,capture_output=True,text=True);assert x.returncode==0,(x.stdout,x.stderr);checks.append('absolute APK C++ preload resolves JVM DT_NEEDED without inherited search path')
  baseline=b/'baseline.cpp';baseline.write_bytes(subprocess.check_output(['git','show','7ab21a9:native/android/src/main/cpp/java_runner.cpp'],cwd=r));old=apk/'old-runner';build(baseline,'-ldl','-o',old);env['LD_LIBRARY_PATH']=str(home/'lib/server')+':'+str(home/'lib')+':'+str(apk)
  x=subprocess.run([str(old)]+args[1:],env=env,capture_output=True,text=True);assert x.returncode==91 and 'FIXTURE_PREFIX_REEXEC_REQUIRED' in x.stdout,(x.stdout,x.stderr);checks.append('old adapter reproduces RequiresSetenv prefix trigger; correction passes')
  wait=subprocess.Popen(args[:-1]+['--fixture-wait'],env=env,stdout=subprocess.PIPE,stderr=subprocess.PIPE,text=True)
  try:
   for line in wait.stdout:
    if 'FIXTURE_WAIT_READY' in line:break
   x=subprocess.run(args,env=env,capture_output=True,text=True);assert x.returncode==66 and 'world is in use' in x.stderr;checks.append('concurrent child refused while world lock held')
  finally:wait.wait(timeout=5)
  missing=b/'missing-apk-libs';missing.mkdir(exist_ok=True);shutil.copy2(runner,missing/runner.name);x=subprocess.run([str(missing/runner.name)]+args[1:],env=env,capture_output=True,text=True);assert x.returncode==70 and 'Java C++ dependency failed:' in x.stderr and 'SPUDZWARE_PID' not in x.stdout;checks.append('missing APK C++ library refuses before JLI or PID publication')
x=subprocess.run([str(runner)],capture_output=True,text=True);assert x.returncode==64;checks.append('invalid adapter command refused')
(d/'NATIVE_RUNNER_FIXTURE.json').write_text(json.dumps({'passed':len(checks),'checks':checks,'scope':'real C++ adapter on Linux with fixture dlopen libraries; not Android JDK or actual server'},indent=2));print('PASS',len(checks),'native adapter fixture checks')
