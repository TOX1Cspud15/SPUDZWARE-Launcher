// Original SPUDZWARE child-process adapter for the public OpenJDK JLI_Launch API.
// The executable is installed with the APK, not executed from writable app data.
#include <dlfcn.h>
#include <unistd.h>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>
#include <fcntl.h>
#include <limits.h>

using Launch=int(*)(int,char**,int,const char**,int,const char**,const char*,const char*,const char*,const char*,unsigned char,unsigned char,unsigned char,int);
int main(int argc,char** argv){
    if(argc<6||std::strcmp(argv[1],"--runtime")||std::strcmp(argv[3],"--workdir")){std::fprintf(stderr,"SPUDZWARE Java runtime arguments invalid.\n");return 64;}
    std::string root=argv[2],work=argv[4];if(root.empty()||root[0]!='/'||work.empty()||work[0]!='/'||chdir(work.c_str())){std::fprintf(stderr,"Server working directory unavailable.\n");return 65;}
    // This lock survives a service-process crash while the JVM child is still alive.
    int worldLock=open("spudzware-child.lock",O_CREAT|O_RDWR|O_NOFOLLOW,0600);struct flock lock{};lock.l_type=F_WRLCK;lock.l_whence=SEEK_SET;
    if(worldLock<0||fcntl(worldLock,F_SETLK,&lock)<0){std::fprintf(stderr,"Server world is in use; stop/recover the previous server first.\n");return 66;}
    setenv("JAVA_HOME",root.c_str(),1);setenv("JRE_HOME",root.c_str(),1);setenv("POJAV_JAVA_HOME",root.c_str(),1);
    char executable[PATH_MAX+1];ssize_t executableLength=readlink("/proc/self/exe",executable,PATH_MAX);
    if(executableLength<=0||executableLength>=PATH_MAX){std::fprintf(stderr,"APK Java runner location unavailable.\n");return 69;}
    executable[executableLength]='\0';std::string installed=executable;size_t slash=installed.rfind('/');
    if(slash==std::string::npos){std::fprintf(stderr,"APK Java runner directory unavailable.\n");return 69;}
    std::string apkLibraries=installed.substr(0,slash);
    // Match the parent's pre-exec search path and JLI's selected-JVM prefix.
    // A lib-first prefix makes JLI re-exec writable bin/java, denied by Android.
    std::string libraries=root+"/lib/server:"+root+"/lib:"+apkLibraries;setenv("LD_LIBRARY_PATH",libraries.c_str(),1);
    setenv("PATH","/system/bin:/system/xbin",1);setenv("TMPDIR",(work+"/tmp").c_str(),1);
    // The JDK depends on this APK-installed library, never a writable download.
    if(!dlopen((apkLibraries+"/libc++_shared.so").c_str(),RTLD_NOW|RTLD_GLOBAL)){std::fprintf(stderr,"Java C++ dependency failed: %s\n",dlerror());return 70;}
    // Preload by absolute path so Android's default linker never searches arbitrary directories.
    void* jvm=dlopen((root+"/lib/server/libjvm.so").c_str(),RTLD_NOW|RTLD_GLOBAL);
    if(!jvm){std::fprintf(stderr,"Java runtime failed: %s\n",dlerror());return 70;}
    void* jli=dlopen((root+"/lib/libjli.so").c_str(),RTLD_NOW|RTLD_GLOBAL);
    if(!jli){std::fprintf(stderr,"Java launcher failed: %s\n",dlerror());return 71;}
    for(const char* library:{"libverify.so","libjava.so","libnet.so","libnio.so","libzip.so","libjimage.so"}){
        if(!dlopen((root+"/lib/"+library).c_str(),RTLD_NOW|RTLD_GLOBAL)){std::fprintf(stderr,"Java dependency %s failed: %s\n",library,dlerror());return 72;}
    }
    auto launch=reinterpret_cast<Launch>(dlsym(jli,"JLI_Launch"));if(!launch){std::fprintf(stderr,"Java launcher entry point unavailable.\n");return 73;}
    std::string java=root+"/bin/java";std::vector<char*> args{const_cast<char*>(java.c_str())};for(int i=5;i<argc;i++)args.push_back(argv[i]);args.push_back(nullptr);
    int pidfile=open("spudzware.pid",O_CREAT|O_TRUNC|O_WRONLY|O_NOFOLLOW,0600);
    if(pidfile>=0){char value[32];int length=std::snprintf(value,sizeof(value),"%d",getpid());write(pidfile,value,length);close(pidfile);}
    std::fprintf(stdout,"SPUDZWARE_PID:%d\n",getpid());std::fflush(stdout);
    return launch(static_cast<int>(args.size()-1),args.data(),0,nullptr,0,nullptr,"SPUDZWARE Android OpenJDK","17+","java","openjdk",0,1,0,0);
}
