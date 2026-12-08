#pragma once
// SPUDZWARE diagnostic metadata only. No image data is persisted.
#include <algorithm>
#include <array>
#include <chrono>
#include <cstdio>
#include <memory>
#include <new>
#include <sstream>

namespace spudzware {
struct CompletionTiming {
 uint64_t count=0,totalNs=0,maxNs=0;
 void add(uint64_t ns){++count;totalNs+=ns;maxNs=std::max(maxNs,ns);}
 void json(std::ostream& s)const{s<<"{\"count\":"<<count<<",\"totalNs\":"<<totalNs<<",\"maxNs\":"<<maxNs<<'}';}
};
struct CompletionErrors {
 uint64_t count=0;GLenum first=0,last=0;bool overflow=false;
 std::array<uint64_t,8> standardCodeCounts{};uint64_t otherCodes=0;
 void json(std::ostream& s)const{s<<"{\"count\":"<<count<<",\"first\":"<<first<<",\"last\":"<<last<<",\"drainOverflow\":"<<(overflow?"true":"false")<<",\"countsForCodes1280Through1287\":[";for(size_t i=0;i<8;i++){if(i)s<<',';s<<standardCodeCounts[i];}s<<"],\"otherCodeCount\":"<<otherCodes<<'}';}
};
struct CompletionPixels {
 uint64_t rgbaHash=14695981039346656037ULL,rgbHash=14695981039346656037ULL;
 uint64_t blackRgb=0,differentFromFirstRgb=0,alphaZero=0,alphaFull=0;
 std::array<unsigned,4> min{{255,255,255,255}},max{};
 void scan(const unsigned char* p,size_t bytes){
  for(size_t i=0;i<bytes;i+=4){
   if(!(p[i]|p[i+1]|p[i+2]))++blackRgb;
   if(p[i]!=p[0]||p[i+1]!=p[1]||p[i+2]!=p[2])++differentFromFirstRgb;
   if(!p[i+3])++alphaZero;
   if(p[i+3]==255)++alphaFull;
   for(size_t c=0;c<4;c++){unsigned v=p[i+c];min[c]=std::min(min[c],v);max[c]=std::max(max[c],v);rgbaHash=(rgbaHash^v)*1099511628211ULL;if(c<3)rgbHash=(rgbHash^v)*1099511628211ULL;}
  }
 }
 void json(std::ostream& s)const{
  s<<"{\"fnv1a64Rgba\":\""<<rgbaHash<<"\",\"fnv1a64Rgb\":\""<<rgbHash<<"\",\"blackRgbPixels\":"<<blackRgb<<",\"differentFromFirstRgbPixels\":"<<differentFromFirstRgb
   <<",\"alphaZeroPixels\":"<<alphaZero<<",\"alphaFullPixels\":"<<alphaFull<<",\"minRgba\":[";
  for(size_t c=0;c<4;c++){if(c)s<<',';s<<min[c];}s<<"],\"maxRgba\":[";for(size_t c=0;c<4;c++){if(c)s<<',';s<<max[c];}s<<"]}";
 }
};
struct CompletionPair {
 bool attempted=false,valid=false;uint64_t frame=0,sourceChain=0,freshChain=0;
 uint32_t sourceIndex=0,freshIndex=0,width=0,height=0;GLuint sourceTexture=0,freshTexture=0;
 uint64_t rgbMismatchPixels=0,alphaMismatchPixels=0,rgbaMismatchPixels=0;
 std::array<unsigned,4> maxAbsoluteDifference{};
 bool freshReleased=false,sourceReleased=false,submissionObserved=false,selectedFresh=false;
 XrResult endFrameResult=XR_SUCCESS;
 CompletionPixels source{},copy{};
 void json(std::ostream& s)const{
  s<<"{\"attempted\":"<<(attempted?"true":"false")<<",\"valid\":"<<(valid?"true":"false")<<",\"frame\":"<<frame<<",\"sourceChain\":"<<sourceChain<<",\"freshChain\":"<<freshChain
   <<",\"sourceIndex\":"<<sourceIndex<<",\"freshIndex\":"<<freshIndex<<",\"sourceTexture\":"<<sourceTexture<<",\"freshTexture\":"<<freshTexture<<",\"width\":"<<width<<",\"height\":"<<height
   <<",\"freshReleased\":"<<(freshReleased?"true":"false")<<",\"sourceReleased\":"<<(sourceReleased?"true":"false")<<",\"submissionObserved\":"<<(submissionObserved?"true":"false")<<",\"selectedFresh\":"<<(selectedFresh?"true":"false")<<",\"xrEndFrameResult\":"<<endFrameResult
   <<",\"rgbMismatchPixels\":"<<rgbMismatchPixels<<",\"alphaMismatchPixels\":"<<alphaMismatchPixels<<",\"rgbaMismatchPixels\":"<<rgbaMismatchPixels<<",\"maxAbsoluteRgbaDifference\":[";
  for(size_t c=0;c<4;c++){if(c)s<<',';s<<maxAbsoluteDifference[c];}s<<"],\"source\":";source.json(s);s<<",\"copy\":";copy.json(s);s<<'}';
 }
};
struct CopyCompletionProbe {
 enum ErrorStage {PREEXISTING,COPY,FINISH,READBACK,RESTORE,ERROR_STAGES};
 struct Phase {
  uint64_t submitted=0;CompletionTiming frameGap{},copy{},wait{},finish{},readback{},endFrame{};
  void json(std::ostream& s)const{s<<"{\"submitted\":"<<submitted;const char* names[]={"frameGap","copy","freshWait","finish","readbackAndStats","endFrame"};const CompletionTiming* fields[]={&frameGap,&copy,&wait,&finish,&readback,&endFrame};for(size_t i=0;i<6;i++){s<<",\""<<names[i]<<"\":";fields[i]->json(s);}s<<'}';}
 };
 std::array<Phase,3> phases{};std::array<CompletionErrors,ERROR_STAGES> errors{};std::array<CompletionPair,2> pairs{};
 unsigned phase=0;uint64_t measureFrame=0,lastFrameNs=0,lastSampleNs=0,finishReturned=0,finishErrorFree=0;
 uint64_t rssBytes=0,peakObservedRssBytes=0,processHighWaterBytes=0,ramBytes=0,peakRamBytes=0,estimatedFreshImageBytes=0;
 bool rssAvailable=false,allocationFailed=false,sizeRejected=false;
 static uint64_t now(const CopyAbGl& gl){return gl.clockNs?gl.clockNs():uint64_t(std::chrono::duration_cast<std::chrono::nanoseconds>(std::chrono::steady_clock::now().time_since_epoch()).count());}
 bool ready(const CopyAbGl& g)const{return g.finish&&g.getError&&g.readPixels&&g.bindBuffer&&g.pixelStore;}
 void memory(){
  // Read process-wide CPU memory only; runtime GPU allocation is an estimate.
  FILE* f=std::fopen("/proc/self/status","r");if(!f)return;char line[256];unsigned long long kb=0;
  while(std::fgets(line,sizeof(line),f)){
   if(std::sscanf(line,"VmRSS: %llu kB",&kb)==1){rssBytes=kb*1024;peakObservedRssBytes=std::max(peakObservedRssBytes,rssBytes);rssAvailable=true;}
   if(std::sscanf(line,"VmHWM: %llu kB",&kb)==1)processHighWaterBytes=kb*1024;
  }std::fclose(f);
 }
 bool drain(const CopyAbGl& g,ErrorStage stage){
  auto& out=errors[stage];bool clean=true;
  for(unsigned i=0;i<32;i++){GLenum code=g.getError();if(code==GL_NO_ERROR)return clean;clean=false;if(!out.count)out.first=code;out.last=code;++out.count;if(code>=0x0500&&code<=0x0507)++out.standardCodeCounts[code-0x0500];else ++out.otherCodes;}
  out.overflow=true;return false;
 }
 bool finish(const CopyAbGl& g){auto begin=now(g);g.finish();++finishReturned;bool ok=drain(g,FINISH);if(ok)++finishErrorFree;phases[phase].finish.add(now(g)-begin);return ok;}
 bool readPair(const CopyAbGl& g,CompletionPair& pair,GLuint sourceFbo,GLuint freshFbo){
  pair.attempted=true;uint64_t begin=now(g);size_t bytes=size_t(pair.width)*pair.height*4;
  if(!bytes||bytes>16*1024*1024){sizeRejected=true;return false;}
  memory();std::unique_ptr<unsigned char[]> a(new(std::nothrow) unsigned char[bytes]{}),b(new(std::nothrow) unsigned char[bytes]{});
  if(!a||!b){allocationFailed=true;return false;}ramBytes=2*bytes;peakRamBytes=std::max(peakRamBytes,ramBytes);memory();
  GLint pack=0,alignment=0,row=0,skipRows=0,skipPixels=0;
  g.getInteger(GL_PIXEL_PACK_BUFFER_BINDING,&pack);g.getInteger(GL_PACK_ALIGNMENT,&alignment);g.getInteger(GL_PACK_ROW_LENGTH,&row);g.getInteger(GL_PACK_SKIP_ROWS,&skipRows);g.getInteger(GL_PACK_SKIP_PIXELS,&skipPixels);
  if(!drain(g,READBACK)){a.reset();b.reset();ramBytes=0;memory();phases[phase].readback.add(now(g)-begin);return false;}
  g.bindBuffer(GL_PIXEL_PACK_BUFFER,0);g.pixelStore(GL_PACK_ALIGNMENT,1);g.pixelStore(GL_PACK_ROW_LENGTH,0);g.pixelStore(GL_PACK_SKIP_ROWS,0);g.pixelStore(GL_PACK_SKIP_PIXELS,0);
  g.bindFbo(GL_READ_FRAMEBUFFER,sourceFbo);g.readBuffer(GL_COLOR_ATTACHMENT0);g.readPixels(0,0,pair.width,pair.height,GL_RGBA,GL_UNSIGNED_BYTE,a.get());bool ok=drain(g,READBACK);
  g.bindFbo(GL_READ_FRAMEBUFFER,freshFbo);g.readBuffer(GL_COLOR_ATTACHMENT0);g.readPixels(0,0,pair.width,pair.height,GL_RGBA,GL_UNSIGNED_BYTE,b.get());ok=drain(g,READBACK)&&ok;
  g.pixelStore(GL_PACK_ALIGNMENT,alignment);g.pixelStore(GL_PACK_ROW_LENGTH,row);g.pixelStore(GL_PACK_SKIP_ROWS,skipRows);g.pixelStore(GL_PACK_SKIP_PIXELS,skipPixels);g.bindBuffer(GL_PIXEL_PACK_BUFFER,pack);ok=drain(g,RESTORE)&&ok;
  if(ok){pair.source.scan(a.get(),bytes);pair.copy.scan(b.get(),bytes);for(size_t i=0;i<bytes;i+=4){bool rgb=a[i]!=b[i]||a[i+1]!=b[i+1]||a[i+2]!=b[i+2],alpha=a[i+3]!=b[i+3];pair.rgbMismatchPixels+=rgb;pair.alphaMismatchPixels+=alpha;pair.rgbaMismatchPixels+=rgb||alpha;for(size_t c=0;c<4;c++){unsigned av=a[i+c],bv=b[i+c];pair.maxAbsoluteDifference[c]=std::max(pair.maxAbsoluteDifference[c],av>bv?av-bv:bv-av);}}}
  a.reset();b.reset();ramBytes=0;memory();phases[phase].readback.add(now(g)-begin);pair.valid=ok;return ok;
 }
 void json(std::ostream& s)const{
  s<<"{\"gpuFinishReturned\":"<<finishReturned<<",\"gpuFinishErrorFree\":"<<finishErrorFree<<",\"pairedMeasurementFrame\":"<<measureFrame<<",\"memory\":{\"rssAvailable\":"<<(rssAvailable?"true":"false")<<",\"rssBytes\":"<<rssBytes<<",\"peakObservedRssBytes\":"<<peakObservedRssBytes<<",\"processHighWaterBytes\":"<<processHighWaterBytes<<",\"readbackRamBytes\":"<<ramBytes<<",\"peakReadbackRamBytes\":"<<peakRamBytes<<",\"readbackRamLimitBytes\":33554432,\"estimatedFreshImageBytes\":"<<estimatedFreshImageBytes<<",\"allocationFailed\":"<<(allocationFailed?"true":"false")<<",\"sizeRejected\":"<<(sizeRejected?"true":"false")<<"},\"errors\":{";
  const char* names[]={"preexisting","copy","finish","readback","restore"};for(size_t i=0;i<ERROR_STAGES;i++){if(i)s<<',';s<<'"'<<names[i]<<"\":";errors[i].json(s);}s<<"},\"phases\":[";for(size_t i=0;i<3;i++){if(i)s<<',';phases[i].json(s);}s<<"],\"pairs\":[";pairs[0].json(s);s<<',';pairs[1].json(s);s<<"]}";
 }
};
}
