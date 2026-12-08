/* SPUDZWARE bounded startup allocation provenance. No memory contents/arguments.
 * Hook callbacks run in ordinary execution BEFORE forwarding the unmodified
 * allocator argument. No signal handler, signal interception or fault recovery.
 * A record is marked COMPLETE only after the original operation returned.
 */
#include "startup_trace.h"
#include <atomic>
#include <cerrno>
#include <cstdarg>
#include <cstdio>
#include <cstring>
#include <dlfcn.h>
#include <elf.h>
#include <fcntl.h>
#include <initializer_list>
#include <link.h>
#include <new>
#include <pthread.h>
#include <signal.h>
#include <sys/mman.h>
#include <sys/prctl.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <time.h>
#include <unistd.h>
#include <unwind.h>

namespace {
constexpr size_t CAPACITY=65536,MAX_PROBES=256,SLOTS=64,SLOT_BYTES=16384,HEADER_BYTES=4096;
struct Allocation{uintptr_t raw=0,caller=0;size_t size=0;uint64_t time=0;long tid=0;};
Allocation* allocations=nullptr;pthread_mutex_t lock=PTHREAD_MUTEX_INITIALIZER;pthread_mutex_t api_lock=PTHREAD_MUTEX_INITIALIZER;
std::atomic<bool> enabled{false};std::atomic<unsigned long long> sequence{0},dropped{0};
std::atomic<unsigned> slots[SLOTS]{};int descriptor=-1,profile=0;uint64_t started=0;
char root[4096]{};
uint64_t now(){timespec value{};clock_gettime(CLOCK_MONOTONIC,&value);return uint64_t(value.tv_sec)*1000000000ULL+uint64_t(value.tv_nsec);}
long tid(){return syscall(SYS_gettid);}
/* An integer observation key ONLY. It is never converted back into a pointer,
 * passed to an allocator or used for memory access. All actual pointers keep
 * every original bit. The key permits correlating raw vs top-byte-lost values. */
uintptr_t observation_key(uintptr_t raw){static_assert(sizeof(uintptr_t)==8,"64-bit diagnostic recorder");return raw&UINT64_C(0x00ffffffffffffff);}
size_t bucket(uintptr_t value){return ((observation_key(value)>>4)*UINT64_C(11400714819323198485))&(CAPACITY-1);}
bool lookup(uintptr_t raw,Allocation& found){size_t first=bucket(raw);for(size_t n=0;n<MAX_PROBES;n++){Allocation& value=allocations[(first+n)&(CAPACITY-1)];if(!value.raw)return false;if(value.raw!=1&&observation_key(value.raw)==observation_key(raw)){found=value;return true;}}return false;}
void forget(uintptr_t raw){if(!raw)return;size_t first=bucket(raw);for(size_t n=0;n<MAX_PROBES;n++){Allocation& value=allocations[(first+n)&(CAPACITY-1)];if(!value.raw)return;if(value.raw!=1&&observation_key(value.raw)==observation_key(raw)){value.raw=1;return;}}}
bool write_at(const void* data,size_t length,off_t offset){const char* value=(const char*)data;while(length){ssize_t n=pwrite(descriptor,value,length,offset);if(n<0&&errno==EINTR)continue;if(n<=0){enabled.store(false);return false;}value+=n;length-=size_t(n);offset+=n;}return true;}
bool write_fd(int fd,const void* data,size_t length){const char* value=(const char*)data;while(length){ssize_t n=write(fd,value,length);if(n<0&&errno==EINTR)continue;if(n<=0)return false;value+=n;length-=size_t(n);}return true;}
void append(char* buffer,size_t capacity,size_t& length,const char* format,...){if(length>=capacity-1)return;va_list args;va_start(args,format);int n=vsnprintf(buffer+length,capacity-length,format,args);va_end(args);if(n>0)length+=size_t(n)<capacity-length?size_t(n):capacity-length-1;}
void address(char* buffer,size_t capacity,size_t& length,const char* label,uintptr_t pc){Dl_info info{};bool resolved=pc&&dladdr((void*)pc,&info);const char* module=resolved&&info.dli_fname?strrchr(info.dli_fname,'/'):nullptr;module=module?module+1:resolved&&info.dli_fname?info.dli_fname:"unknown";const char* symbol=resolved&&info.dli_sname?info.dli_sname:"unavailable";append(buffer,capacity,length,"%s pc=0x%llx module=%.100s relativePc=0x%llx symbol=%.180s symbolOffset=0x%llx\n",label,(unsigned long long)pc,module,(unsigned long long)(resolved?pc-(uintptr_t)info.dli_fbase:0),symbol,(unsigned long long)(resolved&&info.dli_saddr?pc-(uintptr_t)info.dli_saddr:0));}
struct Stack{uintptr_t frames[32]{};size_t count=0;};
_Unwind_Reason_Code frame(_Unwind_Context* context,void* opaque){auto* result=(Stack*)opaque;if(result->count>=32)return _URC_END_OF_STACK;uintptr_t pc=(uintptr_t)_Unwind_GetIP(context);if(pc)result->frames[result->count++]=pc;return _URC_NO_REASON;}
void signals(char* buffer,size_t capacity,size_t& length){for(int signal:{SIGABRT,SIGSEGV,SIGBUS}){struct sigaction action{};if(!sigaction(signal,nullptr,&action)){append(buffer,capacity,length,"signalDisposition=%d flags=0x%x\n",signal,action.sa_flags);address(buffer,capacity,length,"handler",(uintptr_t)(action.sa_flags&SA_SIGINFO?(void*)action.sa_sigaction:(void*)action.sa_handler));}}}
void build_id(const char* path,char* result,size_t capacity){int fd=open(path,O_RDONLY|O_CLOEXEC);if(fd<0)return;Elf64_Ehdr elf{};
 if(pread(fd,&elf,sizeof(elf),0)!=(ssize_t)sizeof(elf)||memcmp(elf.e_ident,ELFMAG,SELFMAG)||elf.e_ident[EI_CLASS]!=ELFCLASS64||elf.e_phnum>256||elf.e_phentsize!=sizeof(Elf64_Phdr)){close(fd);return;}
 for(unsigned i=0;i<elf.e_phnum;i++){Elf64_Phdr p{};if(pread(fd,&p,sizeof(p),elf.e_phoff+i*sizeof(p))!=(ssize_t)sizeof(p))break;if(p.p_type!=PT_NOTE||p.p_filesz>16384)continue;char notes[16384];if(pread(fd,notes,p.p_filesz,p.p_offset)!=(ssize_t)p.p_filesz)continue;size_t at=0;
  while(at+sizeof(Elf64_Nhdr)<=p.p_filesz){Elf64_Nhdr note{};memcpy(&note,notes+at,sizeof(note));at+=sizeof(note);size_t name=(size_t(note.n_namesz)+3)&~size_t(3),desc=(size_t(note.n_descsz)+3)&~size_t(3);if(name>p.p_filesz-at||desc>p.p_filesz-at-name)break;if(note.n_type==NT_GNU_BUILD_ID&&note.n_namesz==4&&!memcmp(notes+at,"GNU",4)){size_t count=note.n_descsz<(capacity-1)/2?note.n_descsz:(capacity-1)/2;for(size_t k=0;k<count;k++)snprintf(result+2*k,capacity-2*k,"%02x",(unsigned char)notes[at+name+k]);close(fd);return;}at+=name+desc;}
 }close(fd);
}
int module(dl_phdr_info* info,size_t,void* opaque){int fd=*(int*)opaque;char id[129]{};build_id(info->dlpi_name,id,sizeof(id));char line[2048];int n=snprintf(line,sizeof(line),"module=%.1500s base=0x%llx buildId=%s\n",info->dlpi_name,(unsigned long long)info->dlpi_addr,id[0]?id:"unavailable");return n>0&&!write_fd(fd,line,size_t(n)<sizeof(line)?size_t(n):sizeof(line)-1)?1:0;}
}
extern "C" int spudzware_trace_open(const char* directory,int selected){
 if(descriptor>=0)return EALREADY;
 if(!directory||strlen(directory)>sizeof(root)-40)return EINVAL;
 strcpy(root,directory);profile=selected;
 char file[sizeof(root)+64];snprintf(file,sizeof(file),"%s/native-allocator.ring",root);descriptor=open(file,O_RDWR|O_CREAT|O_TRUNC|O_CLOEXEC|O_NOFOLLOW,0600);if(descriptor<0)return errno;
 if(ftruncate(descriptor,HEADER_BYTES+SLOTS*SLOT_BYTES)){int error=errno;close(descriptor);descriptor=-1;return error;}
 allocations=(Allocation*)mmap(nullptr,sizeof(Allocation)*CAPACITY,PROT_READ|PROT_WRITE,MAP_PRIVATE|MAP_ANONYMOUS,-1,0);if(allocations==MAP_FAILED){int error=errno;allocations=nullptr;close(descriptor);descriptor=-1;return error;}
 for(size_t i=0;i<CAPACITY;i++)new(allocations+i)Allocation{};
 for(auto& state:slots)state.store(0);
 started=now();char header[HEADER_BYTES]{};long tagging=-1;
#if defined(__aarch64__) && defined(PR_GET_TAGGED_ADDR_CTRL)
 tagging=prctl(PR_GET_TAGGED_ADDR_CTRL,0,0,0,0);
#endif
 snprintf(header,sizeof(header),"SPUDZWARE_STARTUP_ALLOCATOR_TRACE_V1\npid=%d\nslots=%zu\nslotBytes=%zu\nheaderBytes=%zu\nprofile=%d\nwindowSeconds=60\nallocationCapacity=%zu\nPR_GET_TAGGED_ADDR_CTRL=%ld\nNo heap memory contents. ENTERED means the allocator had not returned when this record was read. It alone does not prove which thread aborted.\n",getpid(),SLOTS,SLOT_BYTES,HEADER_BYTES,selected,CAPACITY,tagging);
 if(!write_at(header,sizeof(header),0)){munmap(allocations,sizeof(Allocation)*CAPACITY);allocations=nullptr;close(descriptor);descriptor=-1;return EIO;}
 Stack warm{};_Unwind_Backtrace(frame,&warm);enabled.store(selected!=4);return 0;
}
extern "C" bool spudzware_trace_active(){if(!enabled.load())return false;if(now()-started>UINT64_C(60000000000)){enabled.store(false);return false;}return true;}
extern "C" void spudzware_trace_stop(){enabled.store(false);}
extern "C" int spudzware_trace_profile(){return profile;}
extern "C" bool spudzware_trace_is_quest(){return descriptor>=0;}
extern "C" void spudzware_trace_allocation(void* pointer,size_t bytes,uintptr_t caller){if(!pointer||!spudzware_trace_active())return;Allocation record{(uintptr_t)pointer,caller,bytes,now(),tid()};pthread_mutex_lock(&lock);size_t first=bucket(record.raw);for(size_t n=0;n<MAX_PROBES;n++){Allocation& value=allocations[(first+n)&(CAPACITY-1)];if(value.raw<=1||observation_key(value.raw)==observation_key(record.raw)){value=record;pthread_mutex_unlock(&lock);return;}}dropped.fetch_add(1);pthread_mutex_unlock(&lock);}
extern "C" int spudzware_trace_before(const char* operation,const void* pointer,size_t bytes,uintptr_t caller){
 if(!pointer||!spudzware_trace_active())return -1;
 unsigned long long seq=sequence.fetch_add(1)+1;int slot=-1;for(size_t n=0;n<SLOTS;n++){unsigned index=unsigned((seq+n)%SLOTS),old=slots[index].load();if(old!=1&&slots[index].compare_exchange_strong(old,1)){slot=int(index);break;}}if(slot<0){dropped.fetch_add(1);return -1;}
 Allocation original{};pthread_mutex_lock(&lock);bool found=lookup((uintptr_t)pointer,original);pthread_mutex_unlock(&lock);bool mismatch=found&&original.raw!=(uintptr_t)pointer;
 char text[SLOT_BYTES]{};size_t length=0;append(text,sizeof(text),length,"STATE=ENTERED  \nsequence=%llu\noperation=%s\npid=%d tid=%ld monotonicNs=%llu\ninput=0x%llx requestedBytes=%zu\nallocationKnown=%s tagChanged=%s droppedRecords=%llu\n",seq,operation,getpid(),tid(),(unsigned long long)now(),(unsigned long long)(uintptr_t)pointer,bytes,found?"true":"false",mismatch?"true":"false",dropped.load());address(text,sizeof(text),length,"CALLER_LR",caller);
 if(found){append(text,sizeof(text),length,"allocation=0x%llx bytes=%zu tid=%ld monotonicNs=%llu\n",(unsigned long long)original.raw,original.size,original.tid,(unsigned long long)original.time);address(text,sizeof(text),length,"ALLOCATION_CALLER",original.caller);}
 // Full backtrace on unknown pointers or proven changed raw bits; known, exact
 // matches need only the caller. This bounds ordinary startup recording cost.
 if(!found||mismatch){append(text,sizeof(text),length,"STACK_KIND=real allocator-entry stack before forwarding, not a signal-context PC\n");Stack stack{};_Unwind_Backtrace(frame,&stack);for(size_t i=0;i<stack.count;i++){char label[32];snprintf(label,sizeof(label),"FRAME_%02zu",i);address(text,sizeof(text),length,label,stack.frames[i]);}signals(text,sizeof(text),length);}
 if(length>=sizeof(text)-1){static const char marker[]="\n[record truncated at 16KiB]\n";memcpy(text+sizeof(text)-sizeof(marker),marker,sizeof(marker));length=sizeof(text)-1;}
 // Include a terminating NUL so a shorter record cannot expose an older slot's
 // tail. Avoid rewriting 16KiB for each normal deallocation.
 if(!write_at(text,length+1,HEADER_BYTES+off_t(slot)*SLOT_BYTES)){slots[slot].store(2);return -1;}return slot;
}
extern "C" void spudzware_trace_after(int slot,const void* released){if(slot<0)return;if(released){pthread_mutex_lock(&lock);forget((uintptr_t)released);pthread_mutex_unlock(&lock);}static const char complete[]="STATE=COMPLETED\n";static_assert(sizeof(complete)-1==16,"fixed record state prefix");write_at(complete,sizeof(complete)-1,HEADER_BYTES+off_t(slot)*SLOT_BYTES);slots[slot].store(2);}
extern "C" void spudzware_trace_snapshot(){if(descriptor<0)return;char file[sizeof(root)+64];snprintf(file,sizeof(file),"%s/native-modules.txt",root);int fd=open(file,O_WRONLY|O_CREAT|O_TRUNC|O_CLOEXEC|O_NOFOLLOW,0600);if(fd>=0){char head[1024]{};size_t used=0;append(head,sizeof(head),used,"pid=%d monotonicNs=%llu\n",getpid(),(unsigned long long)now());signals(head,sizeof(head),used);if(write_fd(fd,head,used))dl_iterate_phdr(module,&fd);close(fd);}}
extern "C" void spudzware_trace_callsite(const char* phase,uintptr_t caller){
 if(descriptor<0||!phase||getpid()<=0)return;
 pthread_mutex_lock(&api_lock);struct Unlock{~Unlock(){pthread_mutex_unlock(&api_lock);}} unlock;
 char file[sizeof(root)+64];snprintf(file,sizeof(file),"%s/native-openxr-trace.txt",root);int fd=open(file,O_WRONLY|O_CREAT|O_APPEND|O_CLOEXEC|O_NOFOLLOW,0600);if(fd<0)return;
 struct stat size{};if(fstat(fd,&size)||size.st_size>256*1024){close(fd);return;}
 char text[16384]{};size_t length=0;append(text,sizeof(text),length,"PHASE=%.80s pid=%d tid=%ld monotonicNs=%llu\nReal ordinary-thread API-entry stack; not a signal-context PC/register dump.\n",phase,getpid(),tid(),(unsigned long long)now());address(text,sizeof(text),length,"CALLER_LR",caller);Stack stack{};_Unwind_Backtrace(frame,&stack);for(size_t i=0;i<stack.count;i++){char label[32];snprintf(label,sizeof(label),"FRAME_%02zu",i);address(text,sizeof(text),length,label,stack.frames[i]);}
 bool written=size.st_size+(off_t)length<=256*1024&&write_fd(fd,text,length);close(fd);if(written)spudzware_trace_snapshot();
}
