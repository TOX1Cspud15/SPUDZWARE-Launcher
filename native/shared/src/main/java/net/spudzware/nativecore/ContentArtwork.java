package net.spudzware.nativecore;

import android.content.Context;
import android.graphics.*;
import android.os.*;
import android.util.LruCache;
import android.view.View;
import okhttp3.*;
import org.json.*;
import java.io.*;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;

/** Metadata-provided public Modrinth artwork only. No account headers, scraping or game textures. */
public final class ContentArtwork implements AutoCloseable {
    public interface Listener {void loaded(Bitmap bitmap);}
    private final NativeInstances instances;private final File disk,avatarDisk;private final PublicMetadataCache projectCache;private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService workers=Executors.newFixedThreadPool(3);
    private final OkHttpClient http=new OkHttpClient.Builder().connectTimeout(5,TimeUnit.SECONDS).readTimeout(8,TimeUnit.SECONDS).callTimeout(15,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build();
    private final LruCache<String,Bitmap> memory=new LruCache<String,Bitmap>(8*1024*1024){protected int sizeOf(String key,Bitmap value){return value.getAllocationByteCount();}};
    private final Map<String,List<Listener>> waiting=new HashMap<>();private final Map<String,Long> failed=new HashMap<>();private volatile boolean closed,paused;
    private final Map<String,String> projectImages=new LinkedHashMap<>();private final Set<String> projectsLoading=new HashSet<>();
    public ContentArtwork(Context context){instances=new NativeInstances(context);disk=new File(context.getFilesDir(),"content-artwork-v2");avatarDisk=new File(context.getFilesDir(),"account-artwork-v1");migrate(new File(context.getCacheDir(),"content-artwork-v1"),disk);File metadata=new File(context.getFilesDir(),"content-artwork-metadata-v2");migrate(new File(context.getCacheDir(),"content-artwork-metadata"),metadata);projectCache=new PublicMetadataCache(metadata);}
    private static void migrate(File from,File to){File[] files=from.listFiles();if(files==null)return;to.mkdirs();for(File file:files){if(file.isFile()&&file.length()<=4*1024*1024&&file.getName().matches("[a-f0-9]{64}\\.(image|json)"))try{File dest=new File(to,file.getName());if(!dest.exists())Files.copy(file.toPath(),dest.toPath());}catch(Exception ignored){}}}
    public static String skinUrl(String value){
        try{URI u=new URI(value);if(!"textures.minecraft.net".equals(u.getHost())||!u.getPath().startsWith("/texture/")||u.getUserInfo()!=null||u.getQuery()!=null||u.getFragment()!=null)return "";
            if("http".equals(u.getScheme())&&(u.getPort()==-1||u.getPort()==80))value="https://textures.minecraft.net"+u.getRawPath();return url(value);
        }catch(Exception ignored){return "";}
    }
    public static void fallbackHead(Canvas canvas,RectF box){Paint p=new Paint();float u=Math.min(box.width(),box.height())/8f;float x=box.centerX()-4*u,y=box.centerY()-4*u;int[][] cells={{0,0,8,8,0xff684da2},{1,1,6,6,0xffc4b0eb},{1,1,6,2,0xff4c336f},{2,4,1,1,0xff21162f},{5,4,1,1,0xff21162f},{3,6,2,1,0xff735486}};for(int[] a:cells){p.setColor(a[4]);canvas.drawRect(x+a[0]*u,y+a[1]*u,x+(a[0]+a[2])*u,y+(a[1]+a[3])*u,p);}}
    public static String url(String value){
        try{URI u=new URI(value);if(!"https".equals(u.getScheme())||!("cdn.modrinth.com".equals(u.getHost())||"textures.minecraft.net".equals(u.getHost())&&u.getPath().startsWith("/texture/")&&u.getQuery()==null)||u.getUserInfo()!=null||u.getFragment()!=null||(u.getPort()!=-1&&u.getPort()!=443))return "";return value;}catch(Exception e){return "";}
    }
    public static String icon(JSONObject item){return url(item.optString("icon_url",item.optString("iconUrl","")));}
    public static String image(JSONObject item,boolean pack){
        if(pack){String featured=url(item.optString("featured_gallery",item.optString("bannerUrl","")));if(!featured.isEmpty())return featured;JSONArray gallery=item.optJSONArray("gallery");if(gallery!=null)for(int i=0;i<Math.min(gallery.length(),8);i++){JSONObject entry=gallery.optJSONObject(i);if(entry!=null&&entry.optBoolean("featured")){String good=url(entry.optString("url"));if(!good.isEmpty())return good;}}if(gallery!=null)for(int i=0;i<Math.min(gallery.length(),8);i++){Object raw=gallery.opt(i);String candidate=raw instanceof JSONObject?((JSONObject)raw).optString("url"):String.valueOf(raw);String good=url(candidate);if(!good.isEmpty())return good;}}
        return icon(item);
    }
    private static String key(String url)throws Exception{byte[] hash=MessageDigest.getInstance("SHA-256").digest(url.getBytes(java.nio.charset.StandardCharsets.UTF_8));StringBuilder s=new StringBuilder();for(byte b:hash)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
    public synchronized Bitmap cached(String value){return memory.get(url(value));}
    public synchronized Bitmap cached(JSONObject item,boolean pack){String owner=item.optString("artworkInstanceId");if(!owner.isEmpty()){String local="installed:"+owner+":"+InstanceArtwork.contentKey(item);Bitmap pinned=memory.get(local);if(pinned==null)pinned=InstanceArtwork.content(instances,owner,item);if(pinned!=null){memory.put(local,pinned);return pinned;}}String address=image(item,pack);if(address.isEmpty())address=projectImages.getOrDefault(item.optString("projectId"),"");return memory.get(address);}
    public void request(JSONObject item,boolean pack,Listener listener){request(item,pack,listener,false);}
    public synchronized void request(JSONObject item,boolean pack,Listener listener,boolean retry){
        if(closed||paused)return;
        String owner=item.optString("artworkInstanceId");
        if(!owner.isEmpty()&&!InstanceArtwork.contentKey(item).isEmpty()){requestInstalled(item,pack,owner,listener,retry);return;}
        String address=image(item,pack);if(!address.isEmpty()){request(address,listener,retry);return;}
        String id=item.optString("projectId",item.optString("project_id"));try{ContentPolicy.id(id);}catch(Exception e){return;}
        String known=projectImages.get(id);if(known!=null&&!known.isEmpty()){request(known,listener,retry);return;}
        if(closed||paused||projectsLoading.contains(id)||projectsLoading.size()>=12||!retry&&failed.getOrDefault("project:"+id,0L)>System.currentTimeMillis())return;
        projectsLoading.add(id);workers.execute(()->{String found="";try{if(paused)throw new InterruptedIOException("Artwork is paused");
            String endpoint="https://api.modrinth.com/v2/project/"+id;byte[] bytes=projectCache.read(endpoint,System.currentTimeMillis(),30L*24*60*60*1000);
            if(bytes==null)try(Response response=http.newCall(new Request.Builder().url(endpoint).header("Accept","application/json").build()).execute()){
                if(!response.isSuccessful()||response.body()==null||response.body().contentLength()>1024*1024)throw new IOException("Project artwork unavailable");
                bytes=response.peekBody(1024*1024).bytes();JSONObject info=new JSONObject(new String(bytes,java.nio.charset.StandardCharsets.UTF_8));if(!id.equals(info.getString("id")))throw new IOException("Project identity mismatch");projectCache.write(endpoint,bytes,System.currentTimeMillis());
            }
            JSONObject info=new JSONObject(new String(bytes,java.nio.charset.StandardCharsets.UTF_8));if(!id.equals(info.getString("id")))throw new IOException("Project identity mismatch");found=image(info,pack);
        }catch(Exception ignored){}
            synchronized(ContentArtwork.this){projectsLoading.remove(id);if(closed||paused)return;if(projectImages.size()>=256)projectImages.remove(projectImages.keySet().iterator().next());projectImages.put(id,found);if(found.isEmpty()){if(failed.size()>=256)failed.clear();failed.put("project:"+id,System.currentTimeMillis()+30000);}}
            if(!found.isEmpty())request(found,listener,retry);
        });
    }
    /** Installed artwork is pinned inside its immutable instance, outside the evictable browse cache. */
    private synchronized void requestInstalled(JSONObject item,boolean pack,String owner,Listener listener,boolean retry){
        Bitmap pinned=InstanceArtwork.content(instances,owner,item);if(pinned!=null&&!retry){ui.post(()->{if(!closed)listener.loaded(pinned);});return;}
        String marker="installed:"+owner+":"+InstanceArtwork.contentKey(item);if(closed||paused||projectsLoading.contains(marker)||projectsLoading.size()>=12||!retry&&failed.getOrDefault(marker,0L)>System.currentTimeMillis())return;
        projectsLoading.add(marker);workers.execute(()->{
            Bitmap bitmap=null;JSONObject info=InstanceArtwork.association(instances,owner,item);
            try{
                instances.get(owner);InstanceArtwork.verifiedSource(instances,owner,item);bitmap=InstanceArtwork.embedded(instances,owner,item);
                String address=image(item,pack);if(address.isEmpty())address=url(info.optString("iconUrl"));
                if(address.isEmpty()&&InstanceArtwork.contentKey(item).length()==128){
                    // Hash comes from the verified pack manifest, not the filename or embedded mod ID.
                    String hash=InstanceArtwork.contentKey(item);String endpoint="https://api.modrinth.com/v2/version_files";
                    JSONObject body=new JSONObject().put("hashes",new JSONArray().put(hash)).put("algorithm","sha512");
                    JSONObject version;try(Response response=http.newCall(new Request.Builder().url(endpoint).post(RequestBody.create(body.toString(),MediaType.get("application/json"))).build()).execute()){
                        if(!response.isSuccessful()||response.body()==null||response.body().contentLength()>2*1024*1024)throw new IOException("Artwork metadata unavailable");
                        version=new JSONObject(response.peekBody(2*1024*1024).string()).optJSONObject(hash);
                    }
                    if(version!=null){String project=ContentPolicy.id(version.getString("project_id"));boolean matches=false;JSONArray files=version.getJSONArray("files");for(int n=0;n<files.length();n++){JSONObject hashes=files.getJSONObject(n).optJSONObject("hashes");if(hashes!=null&&hash.equals(hashes.optString("sha512")))matches=true;}if(!matches)throw new IOException("Artwork hash identity mismatch");
                        info.put("projectId",project).put("versionId",ContentPolicy.id(version.getString("id")));
                        String projectUrl="https://api.modrinth.com/v2/project/"+project;byte[] cached=projectCache.read(projectUrl,System.currentTimeMillis(),Long.MAX_VALUE);JSONObject metadata;
                        if(cached!=null)metadata=new JSONObject(new String(cached,java.nio.charset.StandardCharsets.UTF_8));else try(Response response=http.newCall(new Request.Builder().url(projectUrl).build()).execute()){
                            if(!response.isSuccessful()||response.body()==null||response.body().contentLength()>1024*1024)throw new IOException("Artwork metadata unavailable");byte[] bytes=response.peekBody(1024*1024).bytes();metadata=new JSONObject(new String(bytes,java.nio.charset.StandardCharsets.UTF_8));if(!project.equals(metadata.getString("id")))throw new IOException("Artwork project mismatch");projectCache.write(projectUrl,bytes,System.currentTimeMillis());
                        }
                        if(!project.equals(metadata.getString("id")))throw new IOException("Artwork project mismatch");address=image(metadata,pack);info.put("iconUrl",address).put("title",metadata.optString("title"));
                    }
                }
                if(!address.isEmpty()){Bitmap provider=load(address,retry);if(provider!=null)bitmap=provider;}
                if(bitmap!=null){InstanceArtwork.associate(instances,owner,item,info,bitmap);if(pack)InstanceArtwork.pack(instances,owner,bitmap);}
                else if(info.length()>0)InstanceArtwork.associate(instances,owner,item,info,null);
            }catch(Exception ignored){}
            if(bitmap==null)bitmap=pinned;
            if(bitmap!=null)try{InstanceArtwork.associate(instances,owner,item,info,bitmap);if(pack)InstanceArtwork.pack(instances,owner,bitmap);}catch(Exception ignored){}
            final Bitmap result=bitmap;synchronized(ContentArtwork.this){projectsLoading.remove(marker);if(result!=null)memory.put(marker,result);if(result==null){if(failed.size()>=256)failed.clear();failed.put(marker,System.currentTimeMillis()+30000);}}
            ui.post(()->{if(!closed)listener.loaded(result);});
        });
    }
    public void request(String value,Listener listener){request(value,listener,false);}
    public synchronized void request(String value,Listener listener,boolean retry){
        String address=url(value);if(closed||paused||address.isEmpty())return;Bitmap ready=memory.get(address);if(ready!=null){ui.post(()->{if(!closed)listener.loaded(ready);});return;}
        if(!retry&&failed.getOrDefault(address,0L)>System.currentTimeMillis())return;
        List<Listener> listeners=waiting.get(address);if(listeners!=null){if(listeners.size()<24)listeners.add(listener);return;}
        if(waiting.size()>=24)return;listeners=new ArrayList<>();listeners.add(listener);waiting.put(address,listeners);
        workers.execute(()->{Bitmap image=null;try{image=load(address,retry);}catch(Exception ignored){}final Bitmap result=image;List<Listener> callbacks;
            synchronized(ContentArtwork.this){callbacks=waiting.remove(address);if(closed||paused)return;if(result!=null){memory.put(address,result);failed.remove(address);}else{if(failed.size()>=256)failed.clear();failed.put(address,System.currentTimeMillis()+30000);}}
            if(callbacks!=null)ui.post(()->{if(!closed)for(Listener callback:callbacks)callback.loaded(result);});
        });
    }
    private Bitmap decode(byte[] bytes)throws IOException{
        BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);
        if(bounds.outWidth<1||bounds.outHeight<1||bounds.outWidth>4096||bounds.outHeight>4096||(long)bounds.outWidth*bounds.outHeight>16000000)throw new IOException("Invalid artwork dimensions");
        BitmapFactory.Options options=new BitmapFactory.Options();options.inSampleSize=1;while(Math.max(bounds.outWidth,bounds.outHeight)/options.inSampleSize>512)options.inSampleSize*=2;
        Bitmap value=BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);if(value==null)throw new IOException("Invalid artwork");return value;
    }
    private Bitmap load(String address,boolean refresh)throws Exception{
        if(closed||paused)throw new InterruptedIOException("Artwork is paused");
        File folder=address.startsWith("https://textures.minecraft.net/")?avatarDisk:disk;folder.mkdirs();File file=new File(folder,key(address)+".image");byte[] stale=null;
        if(file.isFile()&&file.length()<=2*1024*1024){try{stale=Files.readAllBytes(file.toPath());Bitmap cached=decode(stale);if(!refresh)return cached;}catch(Exception e){stale=null;}}
        try(Response response=http.newCall(new Request.Builder().url(address).header("User-Agent","SPUDZWARE-Launcher/4007").build()).execute()){
            if(!response.isSuccessful()||response.body()==null||response.body().contentLength()>2*1024*1024)throw new IOException("Artwork unavailable");
            ByteArrayOutputStream out=new ByteArrayOutputStream();try(InputStream in=response.body().byteStream()){byte[] chunk=new byte[8192];int n;while((n=in.read(chunk))!=-1){if(closed||out.size()+n>2*1024*1024)throw new IOException("Artwork limit");out.write(chunk,0,n);}}
            byte[] bytes=out.toByteArray();Bitmap image=decode(bytes);File temp=File.createTempFile("image-",".partial",folder);try{Files.write(temp.toPath(),bytes);Files.move(temp.toPath(),file.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}finally{temp.delete();}trim();return image;
        }catch(Exception failure){if(stale!=null)return decode(stale);throw failure;}
    }
    private synchronized void trim(){File[] files=disk.listFiles((dir,name)->name.endsWith(".image"));if(files==null)return;Arrays.sort(files,Comparator.comparingLong(File::lastModified));long bytes=0;for(File f:files)bytes+=f.length();int count=files.length;for(File f:files){if(bytes<=32L*1024*1024&&count<=200)break;if(f.delete()){bytes-=f.length();count--;}}}
    public static void draw(Canvas canvas,RectF area,Bitmap image,boolean pack){
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);canvas.save();Path clip=new Path();clip.addRoundRect(area,14,14,Path.Direction.CW);canvas.clipPath(clip);
        p.setColor(0xff211a33);canvas.drawRect(area,p);
        if(image!=null&&!image.isRecycled()){float scale=Math.max(area.width()/image.getWidth(),area.height()/image.getHeight());float w=image.getWidth()*scale,h=image.getHeight()*scale;canvas.drawBitmap(image,null,new RectF(area.centerX()-w/2,area.centerY()-h/2,area.centerX()+w/2,area.centerY()+h/2),p);}
        else{float size=Math.min(area.width(),area.height())*.25f,x=area.centerX(),y=area.centerY()-size*.25f;Path top=new Path();top.moveTo(x,y-size);top.lineTo(x+size,y-size*.5f);top.lineTo(x,y);top.lineTo(x-size,y-size*.5f);top.close();p.setColor(0xffbc96fa);canvas.drawPath(top,p);Path left=new Path();left.moveTo(x-size,y-size*.5f);left.lineTo(x,y);left.lineTo(x,y+size);left.lineTo(x-size,y+size*.5f);left.close();p.setColor(0xff8250d4);canvas.drawPath(left,p);Path right=new Path();right.moveTo(x,y);right.lineTo(x+size,y-size*.5f);right.lineTo(x+size,y+size*.5f);right.lineTo(x,y+size);right.close();p.setColor(0xff5a349b);canvas.drawPath(right,p);p.setColor(0xffddd3ef);p.setTextSize(Math.min(22,area.height()*.12f));p.setTextAlign(Paint.Align.CENTER);canvas.drawText(pack?"MODPACK":"MOD",x,area.bottom-area.height()*.09f,p);}
        canvas.restore();
    }
    public synchronized Bitmap cachedAvatar(String address){return memory.get("avatar:"+skinUrl(address));}
    public void requestAvatar(String input,Listener listener){final String address=skinUrl(input);if(!url(address).startsWith("https://textures.minecraft.net/"))return;Bitmap cached=cachedAvatar(address);if(cached!=null){ui.post(()->listener.loaded(cached));return;}request(address,skin->{Bitmap head=null;try{if(skin!=null&&skin.getWidth()>=64&&skin.getWidth()%64==0&&(skin.getHeight()==skin.getWidth()||skin.getHeight()*2==skin.getWidth())){int scale=skin.getWidth()/64;Bitmap face=Bitmap.createBitmap(skin,8*scale,8*scale,8*scale,8*scale);head=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(head);Paint paint=new Paint();canvas.drawBitmap(face,null,new Rect(0,0,64,64),paint);Bitmap overlay=Bitmap.createBitmap(skin,40*scale,8*scale,8*scale,8*scale);canvas.drawBitmap(overlay,null,new Rect(0,0,64,64),paint);synchronized(ContentArtwork.this){memory.put("avatar:"+address,head);}}}catch(Exception ignored){}listener.loaded(head);});}
    public static final class Avatar extends View {
        private final ContentArtwork loader;private Bitmap image;private final String initials;
        public Avatar(Context context,MicrosoftAuth.Snapshot state){super(context);loader=new ContentArtwork(context);initials=state.username==null?"MS":state.username.substring(0,Math.min(2,state.username.length())).toUpperCase(Locale.ROOT);setContentDescription("Microsoft account avatar");image=loader.cachedAvatar(state.skinUrl);loader.requestAvatar(state.skinUrl,value->{image=value;invalidate();});}
        @Override protected void onDraw(Canvas canvas){if(image!=null)canvas.drawBitmap(image,null,new Rect(0,0,getWidth(),getHeight()),new Paint());else{fallbackHead(canvas,new RectF(0,0,getWidth(),getHeight()));}}
        @Override protected void onDetachedFromWindow(){loader.close();super.onDetachedFromWindow();}
    }
    public static final class Tile extends View {
        private Bitmap image;private final boolean pack;
        public Tile(Context context,ContentArtwork loader,JSONObject item,boolean pack){super(context);this.pack=pack;setContentDescription(item.optString("title",item.optString("name"))+" artwork");image=loader.cached(item,pack);loader.request(item,pack,value->{image=value;invalidate();});setOnClickListener(v->loader.request(item,pack,value->{image=value;invalidate();},true));}
        @Override protected void onDraw(Canvas canvas){ContentArtwork.draw(canvas,new RectF(0,0,getWidth(),getHeight()),image,pack);}
    }
    public synchronized void setPaused(boolean value){paused=value;if(value){http.dispatcher().cancelAll();memory.evictAll();projectImages.clear();failed.clear();}}
    @Override public synchronized void close(){
        if(closed)return;closed=true;waiting.clear();failed.clear();projectImages.clear();projectsLoading.clear();memory.evictAll();ui.removeCallbacksAndMessages(null);
        AsyncCleanup.sequence("content artwork",()->workers.shutdownNow(),()->http.dispatcher().cancelAll(),()->http.connectionPool().evictAll(),()->http.dispatcher().executorService().shutdownNow());
    }
}
