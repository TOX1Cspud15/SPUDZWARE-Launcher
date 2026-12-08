/* SPUDZWARE Quest Java stdio capture. No ART dependency after configuration.
 * Read complete UTF-8 lines, redact before either sink, append/flush continuously.
 * A bounded pipe barrier drains both streams before the JVM's own libc exit.
 * No exit(), _exit() or JNI call is issued by this observer. An already-loaded
 * Quest bootstrap may be stopped through its bounded native worker callback. */
#include "java_output_capture.h"
#ifndef SPUDZWARE_CAPTURE_HOST_TEST
#include "startup_trace.h"
#endif
#include <algorithm>
#include <atomic>
#include <cerrno>
#include <cctype>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <dlfcn.h>
#include <fcntl.h>
#include <poll.h>
#include <pthread.h>
#include <string>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <time.h>
#include <unistd.h>
#include <vector>

namespace {
constexpr size_t line_limit=65536, disk_limit=4*1024*1024;
struct Stream {int fd=-1;std::string pending;bool dropping=false;unsigned barrier=0;};
Stream streams[2];int separate[2]={-1,-1},console=-1,events=-1,first_error=-1,native_error=-1;unsigned error_context=0,native_context=0;std::atomic<const char*> last_milestone{"CAPTURE_ARMED"};int output=-1;std::string exit_path;
std::vector<std::string> secrets;spudzware_log_sink sink;
std::atomic<bool> active{false},observed{false};
// Initialized before the capture is published. fork/vfork descendants inherit
// this immutable identity; they must not change parent state or wait on its locks.
pid_t runtime_owner=0;
// Immutable before active=true; safe for the inherited fork-child exit path.
char launch_session_id[64]="UNATTRIBUTED";
pthread_mutex_t barrier_lock=PTHREAD_MUTEX_INITIALIZER;
pthread_cond_t barrier_changed=PTHREAD_COND_INITIALIZER;
unsigned requested=0,completed=0;
std::string marker;
bool write_all(int fd,const char* text,size_t length){while(length){ssize_t n=write(fd,text,length);if(n<0&&errno==EINTR)continue;if(n<=0)return false;text+=n;length-=size_t(n);}return true;}
std::string lower(std::string text){for(char& c:text)c=char(std::tolower((unsigned char)c));return text;}
std::string redact(std::string text){
 for(const auto& secret:secrets){size_t at=0;while((at=text.find(secret,at))!=std::string::npos){text.replace(at,secret.size(),"[REDACTED]");at+=10;}}
 // Treat credentials as literal data, never interpolate into a regex.
 const char* keys[]={"access_token","access-token","accesstoken","refresh_token","refresh-token","refreshtoken","xbox_token","xsts_token","client_secret","device_code","password","authorization","session id","token","bearer"};
 for(const char* key:keys){size_t pos=0;std::string normalized=lower(text);while((pos=normalized.find(key,pos))!=std::string::npos){size_t end=pos+strlen(key);if(pos&&std::isalnum((unsigned char)normalized[pos-1])){pos=end;continue;}if(end<text.size()&&(std::isalnum((unsigned char)text[end])||text[end]=='_')){pos=end;continue;}
   size_t value=end;while(value<text.size()&&(std::isspace((unsigned char)text[value])||text[value]=='"'||text[value]=='\''||text[value]==':'||text[value]=='='))value++;
   if(value==end||value==text.size()){pos=end;continue;}
   if(normalized.compare(value,7,"bearer ")==0)value+=7;else if(normalized.compare(value,6,"basic ")==0)value+=6;
   size_t last=value;while(last<text.size()&&!std::isspace((unsigned char)text[last])&&text[last]!='"'&&text[last]!='\''&&text[last]!=','&&text[last]!=';'&&text[last]!='&'&&text[last]!='}')last++;
   if(last>value){text.replace(value,last-value,"[REDACTED]");normalized=lower(text);pos=value+10;}else pos=end;
 }}return text;
}
bool error_line(std::string text){
 while(!text.empty()&&std::isspace((unsigned char)text[0]))text.erase(0,1);
 for(int i=0;i<16&&!text.empty()&&text[0]=='[';i++){auto end=text.find(']');if(end==std::string::npos)break;text.erase(0,end+1);while(!text.empty()&&std::isspace((unsigned char)text[0]))text.erase(0,1);}
 std::string value=lower(text);if(value.rfind("-x",0)==0||value.rfind("-d",0)==0||value.rfind("/",0)==0||value.rfind("runtime environment ",0)==0)return false;
 for(const char* prefix:{"exception in thread ","caused by:","error:","fatal error:","error occurred during initialization of vm","unrecognized vm option","could not create the java virtual machine","could not find or load main class","incompatible mods found!","mod resolution encountered","a fatal error has been detected by the java runtime"})if(value.rfind(prefix,0)==0)return true;
 auto end=text.find_first_of(": \t");std::string type=text.substr(0,end);if(type.size()<5)return false;for(char c:type)if(!(std::isalnum((unsigned char)c)||c=='.'||c=='_'||c=='$'))return false;
 return (type.size()>=9&&type.compare(type.size()-9,9,"Exception")==0)||type.compare(type.size()-5,5,"Error")==0;
}
// Reader-thread metadata only. The optional bridge parser keeps typed render-target
// allocation/menu facts, not Java output, and performs no GL or JNI work here.
void note_eye_capture(const std::string& text){
 const char* directory=std::getenv("SPUDZWARE_XR_IMAGE_DIAGNOSTICS_DIR");
 if(!directory||!*directory||std::getenv("SPUDZWARE_XR_KNOWN_COLOR")!=nullptr||getpid()!=runtime_owner||text.size()>2048)return;
 size_t begin=0;while(begin<text.size()&&std::isspace((unsigned char)text[begin]))begin++;
 bool candidate=text.find("Vivecraft RenderTarget:")!=std::string::npos||text.compare(begin,5,"Size:")==0||text.compare(begin,7,"Tex ID:")==0||
     text.find("Vivecraft: MenuWorlds: Built ")!=std::string::npos||text.find("Vivecraft: MenuWorlds: Used ")!=std::string::npos;
 if(!candidate)return;
 // Resolve only an already-loaded bridge. A later allocation line may retry if
 // the first arrived before the bridge; never retain an unsuccessful lookup.
 void* bridge=dlopen("libspudzware_openxr.so",RTLD_NOW|RTLD_NOLOAD);if(!bridge)return;
 auto note=reinterpret_cast<void(*)(const char*)>(dlsym(bridge,"spudzware_eye_capture_note_line"));
 if(note)note(text.c_str());
 dlclose(bridge);
}
void emit(int index,const std::string& raw){
#ifndef SPUDZWARE_CAPTURE_HOST_TEST
 if((raw.find("Loading Minecraft")!=std::string::npos&&raw.find("Fabric Loader")!=std::string::npos)||raw.rfind("Exception in thread ",0)==0||raw.rfind("Caused by:",0)==0)spudzware_trace_stop();
#endif
 std::string text=redact(raw);note_eye_capture(text);std::string native=lower(text);if(!native_context&&(native.rfind("pointer tag for ",0)==0||native.rfind("abort message:",0)==0||native.rfind("fortify:",0)==0||native.rfind("scudo error:",0)==0||native.rfind("jni detected error",0)==0))native_context=41;
 if(native_context&&native_error>=0){struct stat size{};if(fstat(native_error,&size)==0&&size.st_size<65536){write_all(native_error,text.data(),std::min(text.size(),size_t(65536-size.st_size)));write_all(native_error,"\n",1);}native_context--;}
 if(!error_context&&error_line(text)){error_context=41;}
 if(error_context&&first_error>=0){struct stat size{};if(fstat(first_error,&size)==0&&size.st_size<65536){write_all(first_error,text.data(),std::min(text.size(),size_t(65536-size.st_size)));write_all(first_error,"\n",1);}error_context--;}text+='\n';struct stat st{};
 if(fstat(output,&st)==0&&size_t(st.st_size)+text.size()<=disk_limit){if(!write_all(output,text.data(),text.size())&&sink)sink("SPUDZWARE-JAVA-CAPTURE","runtime.log write failed");}
 if(separate[index]>=0){struct stat s{};if(fstat(separate[index],&s)==0&&size_t(s.st_size)+text.size()<=disk_limit)write_all(separate[index],text.data(),text.size());}
 if(console>=0){time_t now=time(nullptr);tm local{};localtime_r(&now,&local);char prefix[64];strftime(prefix,sizeof(prefix),"[%H:%M:%S] ",&local);std::string line=std::string(prefix)+(index?"[SPUDZWARE-JAVA-ERR] ":"[SPUDZWARE-JAVA-OUT] ")+text;struct stat s{};if(fstat(console,&s)==0&&size_t(s.st_size)+line.size()<=disk_limit)write_all(console,line.data(),line.size());}
 text.pop_back();if(!sink)return;
 if(text.empty()){sink(index?"SPUDZWARE-JAVA-ERR":"SPUDZWARE-JAVA-OUT","");return;}
 for(size_t at=0;at<text.size();){size_t end=std::min(at+3000,text.size());while(end<text.size()&&end>at&&((unsigned char)text[end]&0xc0)==0x80)end--;if(end==at)end=std::min(at+3000,text.size());std::string part=text.substr(at,end-at);sink(index?"SPUDZWARE-JAVA-ERR":"SPUDZWARE-JAVA-OUT",part.c_str());at=end;}
}
void flush_pending(int index){auto& stream=streams[index];if(stream.dropping)emit(index,"[oversized Java output line omitted]");else if(!stream.pending.empty())emit(index,stream.pending);stream.pending.clear();stream.dropping=false;}
/* Reader-side nonblocking barrier: control wakes poll, then each pipe is read up
 * to a random per-process sentinel, including output not terminated by newline. */
void consume_stream(int index,const char* bytes,size_t length){
 auto& stream=streams[index];for(size_t i=0;i<length;i++){
  stream.pending+=bytes[i]?bytes[i]:'?';
  if(stream.pending.size()>=marker.size()&&stream.pending.compare(stream.pending.size()-marker.size(),marker.size(),marker)==0){stream.pending.resize(stream.pending.size()-marker.size());flush_pending(index);stream.barrier++;
   pthread_mutex_lock(&barrier_lock);if(streams[0].barrier&&streams[1].barrier){completed=std::min(streams[0].barrier,streams[1].barrier);pthread_cond_broadcast(&barrier_changed);}pthread_mutex_unlock(&barrier_lock);continue;}
  if(bytes[i]=='\n'){stream.pending.pop_back();if(stream.dropping)emit(index,"[oversized Java output line omitted]");else emit(index,stream.pending);stream.pending.clear();stream.dropping=false;}
  if(stream.pending.size()>line_limit){stream.pending.clear();stream.dropping=true;}
 }
}
void* reader(void*){pollfd fds[2]={{streams[0].fd,POLLIN,0},{streams[1].fd,POLLIN,0}};char bytes[4096];
 for(;;){int ready=poll(fds,2,-1);if(ready<0){if(errno==EINTR)continue;return nullptr;}
 for(int i=0;i<2;i++)if(fds[i].revents&(POLLIN|POLLHUP)){ssize_t n=read(fds[i].fd,bytes,sizeof(bytes));if(n>0)consume_stream(i,bytes,size_t(n));else{flush_pending(i);fds[i].fd=-1;}}
 }}
long long millis(){timespec ts{};clock_gettime(CLOCK_REALTIME,&ts);return (long long)ts.tv_sec*1000+ts.tv_nsec/1000000;}
// Same clock as Android SystemClock.elapsedRealtime(), including suspend.
long long boottime_millis(){timespec ts{};clock_gettime(CLOCK_BOOTTIME,&ts);return (long long)ts.tv_sec*1000+ts.tv_nsec/1000000;}
void identify_launch(const char* path){
 strcpy(launch_session_id,"UNATTRIBUTED");
 std::string file=path;auto slash=file.find_last_of('/');if(slash==std::string::npos)return;
 std::string parent=file.substr(0,slash);slash=parent.find_last_of('/');std::string id=parent.substr(slash==std::string::npos?0:slash+1);
 if(id.size()!=52||id[8]!='-'||id[15]!='-')return;
 for(char c:id)if(!(c=='-'||(c>='0'&&c<='9')||(c>='a'&&c<='f')))return;
 memcpy(launch_session_id,id.c_str(),id.size()+1);
}
struct ChildRecord {
 char data[512];size_t used=0;
 void text(const char* value){while(*value&&used<sizeof(data))data[used++]=*value++;}
 void number(long long value){if(value<0){text("-");value=-value;}char digits[24];unsigned n=0;do{digits[n++]=char('0'+value%10);value/=10;}while(value&&n<sizeof(digits));while(n&&used<sizeof(data))data[used++]=digits[--n];}
};
// After fork, only async-signal-safe syscalls and local integer formatting.
// In particular: no std::string, Android/JNI callback, mutex, drain, or journal.
void child_exit(int code){
 ChildRecord row;row.text("{\"type\":\"CHILD_PROCESS_EXIT\",\"pid\":");row.number(getpid());row.text(",\"runtimePid\":");row.number(runtime_owner);row.text(",\"code\":");row.number(code);row.text(",\"time\":");row.number(millis());row.text(",\"sessionId\":\"");row.text(launch_session_id);row.text("\",\"monotonicMs\":");row.number(boottime_millis());row.text(",\"clock\":\"CLOCK_BOOTTIME\",\"ignoredForRuntimeState\":true,\"source\":\"NATIVE\",\"origin\":\"inherited_exit_hook\"}\n");
 struct stat size{};if(events>=0&&fstat(events,&size)==0&&size.st_size+(off_t)row.used<=1024*1024)write_all(events,row.data,row.used);
 ChildRecord log;log.text("[SPUDZWARE-CHILD-PROCESS] pid=");log.number(getpid());log.text(" runtimePid=");log.number(runtime_owner);log.text(" exit=");log.number(code);log.text(" ignoredForRuntimeState=true\n");
 if(output>=0&&fstat(output,&size)==0&&size.st_size+(off_t)log.used<=(off_t)disk_limit)write_all(output,log.data,log.used);
 if(console>=0&&fstat(console,&size)==0&&size.st_size+(off_t)log.used<=(off_t)disk_limit)write_all(console,log.data,log.used);
}
int stop_bootstrap_before_libc_exit(const char* method){
 // _exit/_Exit and inherited fork-child exits keep their immediate semantics.
 if(strcmp(method,"exit"))return -1;
 void* panel=dlopen("libspudzware_quest.so",RTLD_NOW|RTLD_NOLOAD);
 if(!panel)return -1; // Phone runtime, or no Quest bootstrap was loaded.
 auto stop=reinterpret_cast<int(*)(int)>(dlsym(panel,"spudzware_quest_shutdown_launch_panel"));
 int result=stop?stop(1500):-1;dlclose(panel);return result;
}
}
extern "C" int spudzware_capture_start(const char* path,const char* journal,const char* const* values,int count,spudzware_log_sink callback){
 if(active.load())return EALREADY;
 int pipes[2][2]={{-1,-1},{-1,-1}},saved[2]={-1,-1};pthread_t thread;int error=0;
 output=open(path,O_WRONLY|O_APPEND|O_CLOEXEC);if(output<0)return errno;
 {std::string file=path;auto slash=file.find_last_of('/');std::string parent=slash==std::string::npos?".":file.substr(0,slash);
 separate[0]=open((parent+"/stdout.log").c_str(),O_WRONLY|O_CREAT|O_APPEND|O_CLOEXEC,0600);separate[1]=open((parent+"/stderr.log").c_str(),O_WRONLY|O_CREAT|O_APPEND|O_CLOEXEC,0600);
 first_error=open((parent+"/first-error.log").c_str(),O_WRONLY|O_CREAT|O_APPEND|O_CLOEXEC,0600);
 native_error=open((parent+"/native-fatal.log").c_str(),O_WRONLY|O_CREAT|O_APPEND|O_CLOEXEC,0600);
 console=open((parent+"/console.log").c_str(),O_WRONLY|O_CREAT|O_APPEND|O_CLOEXEC,0600);events=open((parent+"/events.ndjson").c_str(),O_WRONLY|O_CREAT|O_APPEND|O_CLOEXEC,0600);
 if(separate[0]<0||separate[1]<0||console<0||events<0||first_error<0||native_error<0){error=errno;goto failed;}}
 runtime_owner=getpid();identify_launch(path);exit_path=journal;sink=callback;secrets.clear();for(int i=0;i<count;i++)if(values[i]&&*values[i])secrets.emplace_back(values[i]);
 marker="\x1eSPUDZWARE-DRAIN-"+std::to_string(getpid())+"-"+std::to_string(millis())+"\x1f";
#ifndef SPUDZWARE_CAPTURE_HOST_TEST
 if(spudzware_trace_is_quest()&&spudzware_trace_profile()==1){unlink(exit_path.c_str());active.store(true);return 0;}
#endif
 for(int i=0;i<2;i++){saved[i]=dup(i+1);if(saved[i]<0||pipe2(pipes[i],O_CLOEXEC)!=0){error=errno;goto failed;}streams[i].fd=pipes[i][0];}
 if(dup2(pipes[0][1],STDOUT_FILENO)<0||dup2(pipes[1][1],STDERR_FILENO)<0){error=errno;goto failed;}
 if((error=pthread_create(&thread,nullptr,reader,nullptr))!=0)goto failed;
 pthread_detach(thread);setvbuf(stdout,nullptr,_IONBF,0);setvbuf(stderr,nullptr,_IONBF,0);
 for(int i=0;i<2;i++){close(pipes[i][1]);close(saved[i]);}
 unlink(exit_path.c_str());active.store(true);return 0;
failed:
 for(int i=0;i<2;i++){if(saved[i]>=0){dup2(saved[i],i+1);close(saved[i]);}for(int fd:pipes[i])if(fd>=0)close(fd);}
 for(int& fd:separate){if(fd>=0){close(fd);fd=-1;}}
 if(first_error>=0){close(first_error);first_error=-1;}if(console>=0){close(console);console=-1;}if(events>=0){close(events);events=-1;}
 if(native_error>=0){close(native_error);native_error=-1;}
 if(output>=0){close(output);}
 output=-1;return error?error:EIO;
}
extern "C" bool spudzware_exit_observer_enabled(){return active.load();}
extern "C" bool spudzware_capture_drain(int timeout_ms){
 if(!active.load()||getpid()!=runtime_owner)return false;
#ifndef SPUDZWARE_CAPTURE_HOST_TEST
 if(spudzware_trace_is_quest()&&spudzware_trace_profile()==1)return true;
#endif
 timespec deadline{};clock_gettime(CLOCK_REALTIME,&deadline);deadline.tv_sec+=timeout_ms/1000;deadline.tv_nsec+=(timeout_ms%1000)*1000000L;if(deadline.tv_nsec>=1000000000L){deadline.tv_sec++;deadline.tv_nsec-=1000000000L;}
 // Separate nonblocking open-file descriptions, avoiding F_SETFL on JVM descriptors.
 int out=open("/proc/self/fd/1",O_WRONLY|O_NONBLOCK|O_CLOEXEC),err=open("/proc/self/fd/2",O_WRONLY|O_NONBLOCK|O_CLOEXEC);
 if(out<0||err<0){if(out>=0)close(out);if(err>=0)close(err);return false;}
 pthread_mutex_lock(&barrier_lock);unsigned target=++requested;
 bool written=write(out,marker.data(),marker.size())==(ssize_t)marker.size()&&write(err,marker.data(),marker.size())==(ssize_t)marker.size();close(out);close(err);
 if(!written){pthread_mutex_unlock(&barrier_lock);return false;}
 while(completed<target){int status=pthread_cond_timedwait(&barrier_changed,&barrier_lock,&deadline);if(status){pthread_mutex_unlock(&barrier_lock);return false;}}
 pthread_mutex_unlock(&barrier_lock);return true;
}
extern "C" void spudzware_runtime_event(const char* type,int code){spudzware_runtime_event_from(type,code,"native_callback");}
extern "C" void spudzware_runtime_event_from(const char* type,int code,const char* origin){
 spudzware_runtime_detail(type,code,nullptr,origin);
}
extern "C" void spudzware_runtime_detail(const char* type,int code,const char* detail,const char* origin){
 if(!active.load()||events<0||getpid()!=runtime_owner)return;
 const char* milestones[]={"JLI_ARGUMENTS_READY","JLI_LIBRARY_LOADED","JLI_ENTRY_RESOLVED","JVM_OUTPUT_ACTIVE","JLI_LAUNCH_ENTER","JLI_LAUNCH_RETURN","OPENXR_HANDOFF","OPENXR_SESSION"};for(const char* value:milestones)if(!strcmp(type,value))last_milestone.store(value);
 // type is an internal literal, never user-supplied data.
 for(const char* p=type;*p;p++)if(!(*p=='_'||(*p>='A'&&*p<='Z')))return;
 if(strlen(origin)>100){return;}
 for(const char* p=origin;*p;p++){if(!(*p=='_'||std::isalnum((unsigned char)*p))){return;}}
 if(!strncmp(type,"OPENXR_",7)||!strncmp(type,"XR_INSTANCE_",12)||!strncmp(type,"XR_SESSION_",11))last_milestone.store(type);
 std::string safe=detail?redact(detail):"",quoted;safe.resize(std::min(safe.size(),size_t(900)));
 for(unsigned char c:safe){if(c=='"'||c=='\\'){quoted+='\\';quoted+=char(c);}else if(c=='\n')quoted+="\\n";else if(c=='\r')quoted+="\\r";else if(c=='\t')quoted+="\\t";else if(c>=32)quoted+=char(c);}
 long long monotonic=boottime_millis();long tid=syscall(SYS_gettid);
 char value[2560];int n=snprintf(value,sizeof(value),"{\"type\":\"%s\",\"code\":%d,\"time\":%lld,\"monotonicMs\":%lld,\"clock\":\"CLOCK_BOOTTIME\",\"sessionId\":\"%s\",\"pid\":%d,\"tid\":%ld,\"source\":\"NATIVE\",\"origin\":\"%s\",\"detail\":\"%s\"}\n",type,code,millis(),monotonic,launch_session_id,getpid(),tid,origin,quoted.c_str());
 struct stat s{};if(n>0&&n<(int)sizeof(value)&&fstat(events,&s)==0&&s.st_size+n<=1024*1024)write_all(events,value,size_t(n));
 char line[1600];int length=snprintf(line,sizeof(line),"[SPUDZWARE-RUNTIME] %s code=%d pid=%d tid=%ld sessionId=%s monotonicMs=%lld clock=CLOCK_BOOTTIME %s\n",type,code,getpid(),tid,launch_session_id,monotonic,safe.c_str());
 if(sink)sink(!strncmp(type,"JLI_",4)||!strcmp(type,"JVM_OUTPUT_ACTIVE")?"SPUDZWARE-JLI":"SPUDZWARE-RUNTIME",line);
 if(length>0&&length<(int)sizeof(line)){if(console>=0&&fstat(console,&s)==0&&s.st_size+length<=(off_t)disk_limit)write_all(console,line,size_t(length));if(output>=0&&fstat(output,&s)==0&&s.st_size+length<=(off_t)disk_limit)write_all(output,line,size_t(length));}

}
extern "C" void spudzware_observe_exit(int code){spudzware_observe_exit_method(code,"exit");}
extern "C" void spudzware_observe_exit_method(int code,const char* method){
 if(!active.load())return;
 if(getpid()!=runtime_owner){child_exit(code);return;}
 if(observed.exchange(true))return;
 if(strcmp(method,"exit")&&strcmp(method,"_exit")&&strcmp(method,"_Exit")){method="unknown";}
 long tid=syscall(SYS_gettid);
 if(sink){char message[128];snprintf(message,sizeof(message),"exit-hook method=%s pid=%d tid=%ld code=%d stage=%s",method,getpid(),tid,code,last_milestone.load());sink("SPUDZWARE-RUNTIME",message);}
 spudzware_runtime_event_from("JVM_EXIT",code,"spudzware_observe_exit_method");
 int released=stop_bootstrap_before_libc_exit(method);if(released>=0)spudzware_runtime_detail("XR_BOOTSTRAP_PROCESS_EXIT_RELEASE",released,released==1?"Bootstrap worker/resources stopped before libc destructors":"Bootstrap cleanup deadline expired; release NOT confirmed","spudzware_observe_exit_method");
 bool drained=spudzware_capture_drain(750);char value[768];int length=snprintf(value,sizeof(value),"{\"schema\":1,\"source\":\"JVM_EXIT_HOOK\",\"pid\":%d,\"javaExitCode\":%d,\"finishedAt\":%lld,\"monotonicMs\":%lld,\"clock\":\"CLOCK_BOOTTIME\",\"sessionId\":\"%s\",\"outputDrained\":%s,\"method\":\"%s\",\"threadId\":%ld,\"lastNativeMilestone\":\"%s\"}\n",getpid(),code,millis(),boottime_millis(),launch_session_id,drained?"true":"false",method,tid,last_milestone.load());
 std::string temporary=exit_path+".tmp";int fd=open(temporary.c_str(),O_WRONLY|O_CREAT|O_TRUNC|O_CLOEXEC,0600);
 bool persisted=false;if(fd>=0){persisted=length>0&&length<(int)sizeof(value)&&write_all(fd,value,size_t(length));close(fd);if(persisted)persisted=rename(temporary.c_str(),exit_path.c_str())==0;}
 if(sink){char message[128];snprintf(message,sizeof(message),"JVM exit observed code=%d outputDrained=%s journal=%s",code,drained?"true":"false",persisted?"written":"FAILED");sink("SPUDZWARE-JAVA-EXIT",message);}
}
#ifndef SPUDZWARE_CAPTURE_HOST_TEST
#include <jni.h>
#include <android/log.h>
extern "C" JNIEXPORT jboolean JNICALL Java_net_kdt_pojavlaunch_Logger_drainCapture(JNIEnv*,jclass,jint timeout){return spudzware_capture_drain(std::max(0,std::min(2000,(int)timeout)))?JNI_TRUE:JNI_FALSE;}
static void android_sink(const char* tag,const char* line){__android_log_write(ANDROID_LOG_INFO,tag,line);}
extern "C" JNIEXPORT void JNICALL Java_net_kdt_pojavlaunch_Logger_beginCapture(JNIEnv* env,jclass,jstring path,jstring journal,jobjectArray tokens){
 const char* p=env->GetStringUTFChars(path,nullptr);if(!p)return;const char* e=env->GetStringUTFChars(journal,nullptr);if(!e){env->ReleaseStringUTFChars(path,p);return;}
 std::vector<std::string> copies;int size=env->GetArrayLength(tokens);for(int i=0;i<size;i++){auto token=(jstring)env->GetObjectArrayElement(tokens,i);const char* s=env->GetStringUTFChars(token,nullptr);if(s){copies.emplace_back(s);env->ReleaseStringUTFChars(token,s);}env->DeleteLocalRef(token);if(env->ExceptionCheck())break;}
 std::vector<const char*> values;for(auto& text:copies)values.push_back(text.c_str());int error=env->ExceptionCheck()?EINVAL:spudzware_capture_start(p,e,values.data(),values.size(),android_sink);
 env->ReleaseStringUTFChars(path,p);env->ReleaseStringUTFChars(journal,e);
 if(error&&!env->ExceptionCheck()){char message[128];snprintf(message,sizeof(message),"Native Java output capture could not start (errno %d)",error);env->ThrowNew(env->FindClass("java/io/IOException"),message);}
}
#endif
