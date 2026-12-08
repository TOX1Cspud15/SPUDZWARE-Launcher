package net.spudzware.nativecore.runtime;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Read only the diagnostic fields of Android's native tombstone protobuf.
 * Schema: AOSP system/core/debuggerd/proto/tombstone.proto (fields are stable).
 * Raw memory, registers, command arguments, log buffers and FDs are never saved.
 * No native signal handler, unwinder, allocator hook or new runtime dependency.
 */
public final class NativeCrashTrace {
    public static final int MAX_BYTES=4*1024*1024;
    private NativeCrashTrace(){}
    public static JSONObject read(InputStream source,int expectedPid,String expectedProcess)throws Exception{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;
        while((n=source.read(buffer,0,Math.min(buffer.length,MAX_BYTES+1-bytes.size())))!=-1){
            if(n==0)throw new IOException("Native tombstone stream made no progress");
            bytes.write(buffer,0,n);if(bytes.size()>MAX_BYTES)throw new IOException("Native tombstone exceeds 4 MiB diagnostic limit");
        }
        Wire root=new Wire(bytes.toByteArray());int pid=0,tid=0;String abort="";boolean process=false;JSONObject signal=new JSONObject();List<ThreadTrace> threads=new ArrayList<>();List<String> causes=new ArrayList<>();
        while(root.next())switch(root.field){
            case 5:pid=root.integer();break;
            case 6:tid=root.integer();break;
            case 9:process|=expectedProcess.equals(root.text());break;
            case 10:signal=signal(root.message());break;
            case 14:abort=root.text();break;
            case 15:Wire cause=root.message();while(cause.next())if(cause.field==1&&causes.size()<8)causes.add(cause.text());break;
            case 16:if(threads.size()>=512)throw new IOException("Too many native tombstone threads");threads.add(threadMap(root.message()));break;
            default:break; // Unknown fields, including memory dumps, are skipped without copying.
        }
        if(pid!=expectedPid||!process)throw new IOException("Native tombstone PID/process does not match this launch");
        JSONObject result=new JSONObject().put("schema",1).put("source","ANDROID_NATIVE_TOMBSTONE").put("pid",pid).put("tid",tid).put("signal",signal).put("abortMessage",abort).put("causes",new JSONArray(causes));
        for(ThreadTrace thread:threads)if(thread.id==tid){result.put("threadName",thread.name).put("frames",thread.frames);break;}
        if(!result.has("frames"))result.put("frames",new JSONArray()).put("threadName","unavailable");
        return result;
    }
    private static JSONObject signal(Wire input)throws Exception{
        JSONObject result=new JSONObject();while(input.next())switch(input.field){
            case 1:result.put("number",input.integer());break;case 2:result.put("name",input.text());break;
            case 3:result.put("code",input.integer());break;case 4:result.put("codeName",input.text());break;
            case 9:result.put("faultAddress",hex(input.number()));break;default:break;
        }return result;
    }
    private static final class ThreadTrace{int id;String name="";JSONArray frames=new JSONArray();}
    private static ThreadTrace threadMap(Wire input)throws Exception{
        ThreadTrace result=new ThreadTrace();int key=0;
        while(input.next())if(input.field==1)key=input.integer();else if(input.field==2)result=thread(input.message());
        if(result.id==0)result.id=key;else if(key!=0&&key!=result.id)throw new IOException("Native tombstone thread identity mismatch");return result;
    }
    private static ThreadTrace thread(Wire input)throws Exception{
        ThreadTrace result=new ThreadTrace();while(input.next())switch(input.field){
            case 1:result.id=input.integer();break;case 2:result.name=input.text();break;
            case 4:if(result.frames.length()<128)result.frames.put(frame(input.message()));break;default:break;
        }return result;
    }
    private static JSONObject frame(Wire input)throws Exception{
        JSONObject result=new JSONObject();while(input.next())switch(input.field){
            case 1:result.put("relativePc",hex(input.number()));break;case 2:result.put("pc",hex(input.number()));break;
            case 4:result.put("function",input.text());break;case 5:result.put("functionOffset",Long.toUnsignedString(input.number()));break;
            case 6:result.put("module",input.text());break;case 8:result.put("buildId",input.text());break;default:break;
        }return result;
    }
    public static String text(JSONObject crash){
        JSONObject signal=crash.optJSONObject("signal");StringBuilder text=new StringBuilder("Android native tombstone (original crashing thread)\n");
        text.append("PID: ").append(crash.optInt("pid")).append(" TID: ").append(crash.optInt("tid")).append(" Thread: ").append(crash.optString("threadName")).append('\n');
        if(signal!=null)text.append("Signal: ").append(signal.optString("name")).append(" (").append(signal.optInt("number")).append(") code=").append(signal.optString("codeName")).append('\n');
        text.append("Abort message: ").append(crash.optString("abortMessage","unavailable")).append('\n');
        JSONArray causes=crash.optJSONArray("causes");if(causes!=null)for(int i=0;i<causes.length();i++)text.append("Cause: ").append(causes.optString(i)).append('\n');
        JSONArray frames=crash.optJSONArray("frames");if(frames!=null)for(int i=0;i<frames.length();i++){
            JSONObject frame=frames.optJSONObject(i);text.append(String.format(Locale.ROOT,"#%02d pc %s %s (%s+%s) buildId=%s absolutePc=%s\n",i,frame.optString("relativePc"),frame.optString("module"),frame.optString("function","unknown"),frame.optString("functionOffset","0"),frame.optString("buildId"),frame.optString("pc")));
        }return text.toString();
    }
    private static String hex(long value){return "0x"+Long.toUnsignedString(value,16);}
    private static final class Wire{
        final byte[] data;final int end;int at,field,type,start,length;long value;
        Wire(byte[] bytes){this(bytes,0,bytes.length);}Wire(byte[] bytes,int first,int last){data=bytes;at=first;end=last;}
        boolean next()throws IOException{
            if(at==end)return false;long tag=varint();if(tag<=0||tag>0xffffffffL)throw new IOException("Invalid native tombstone field tag");field=(int)(tag>>>3);type=(int)(tag&7);if(field==0)throw new IOException("Invalid native tombstone field zero");
            switch(type){
                case 0:value=varint();break;
                case 1:skip(8);break;
                case 2:long size=varint();if(size<0||size>end-at)throw new IOException("Truncated native tombstone field");start=at;length=(int)size;skip(length);break;
                case 5:skip(4);break;default:throw new IOException("Unsupported native tombstone wire type "+type);
            }return true;
        }
        long varint()throws IOException{long result=0;for(int shift=0;shift<64;shift+=7){if(at>=end)throw new IOException("Truncated native tombstone varint");int b=data[at++]&255;if(shift==63&&b>1)throw new IOException("Native tombstone varint overflow");result|=(long)(b&127)<<shift;if((b&128)==0)return result;}throw new IOException("Malformed native tombstone varint");}
        void skip(int count)throws IOException{if(count<0||count>end-at)throw new IOException("Truncated native tombstone data");at+=count;}
        void require(int expected)throws IOException{if(type!=expected)throw new IOException("Wrong native tombstone field wire type");}
        long number()throws IOException{require(0);return value;}int integer()throws IOException{return (int)number();}
        String text()throws IOException{require(2);if(length>65536)throw new IOException("Native tombstone diagnostic string exceeds 64 KiB");return new String(data,start,length,StandardCharsets.UTF_8);}
        Wire message()throws IOException{require(2);return new Wire(data,start,start+length);}
    }
}
