package net.spudzware.nativecore;

import android.content.Context;
import android.graphics.*;
import android.net.Uri;
import android.view.View;
import net.spudzware.nativecore.runtime.RuntimeFiles;
import org.json.*;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;

/** Immutable app-private images. Artwork never changes a runtime selection or a game file. */
public final class InstanceArtwork {
    private InstanceArtwork() {}
    public static final int MAX_BYTES=8*1024*1024;
    private static File folder(NativeInstances instances,String id)throws Exception {
        File root=instances.directory(id),dir=new File(root,"artwork");
        if(Files.isSymbolicLink(dir.toPath())||!dir.getCanonicalFile().getParentFile().equals(root.getCanonicalFile()))throw new IOException("Unsafe artwork directory.");
        return dir;
    }
    static synchronized JSONObject metadata(NativeInstances instances,String id)throws Exception {
        File f=new File(folder(instances,id),"images.json");
        if(!f.exists())return new JSONObject().put("mode","pack").put("content",new JSONObject());
        if(Files.isSymbolicLink(f.toPath())||f.length()>2*1024*1024)throw new IOException("Invalid artwork metadata.");
        return new JSONObject(new String(Files.readAllBytes(f.toPath()),java.nio.charset.StandardCharsets.UTF_8));
    }
    private static void save(NativeInstances instances,String id,JSONObject data)throws Exception {RuntimeFiles.write(new File(folder(instances,id),"images.json"),data);}
    public static byte[] bounded(InputStream in)throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] block=new byte[16384];int n;
        while((n=in.read(block))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Image import cancelled.");if(out.size()+n>MAX_BYTES)throw new IOException("Choose an image smaller than 8 MB.");out.write(block,0,n);}return out.toByteArray();
    }
    public static String format(byte[] data)throws IOException {
        if(data.length>=8&&data[0]==(byte)137&&data[1]==80&&data[2]==78&&data[3]==71&&data[4]==13&&data[5]==10&&data[6]==26&&data[7]==10)return "png";
        if(data.length>=3&&data[0]==(byte)255&&data[1]==(byte)216&&data[2]==(byte)255)return "jpeg";
        if(data.length>=12&&new String(data,0,4,java.nio.charset.StandardCharsets.US_ASCII).equals("RIFF")&&new String(data,8,4,java.nio.charset.StandardCharsets.US_ASCII).equals("WEBP"))return "webp";
        throw new IOException("Choose a PNG, JPEG or WEBP image.");
    }
    public static Bitmap decode(byte[] data,int size)throws IOException {
        if(data.length>MAX_BYTES)throw new IOException("Image exceeds 8 MB.");format(data);
        BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(data,0,data.length,bounds);
        if(bounds.outWidth<1||bounds.outHeight<1||bounds.outWidth>8192||bounds.outHeight>8192||(long)bounds.outWidth*bounds.outHeight>16000000)throw new IOException("Choose an image up to 16 megapixels.");
        BitmapFactory.Options opts=new BitmapFactory.Options();while(Math.min(bounds.outWidth,bounds.outHeight)/Math.max(1,opts.inSampleSize)>size*2)opts.inSampleSize=Math.max(1,opts.inSampleSize)*2;
        Bitmap original=BitmapFactory.decodeByteArray(data,0,data.length,opts);if(original==null)throw new IOException("This image could not be decoded.");
        Bitmap result=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(result);int side=Math.min(original.getWidth(),original.getHeight()),left=(original.getWidth()-side)/2,top=(original.getHeight()-side)/2;
        canvas.drawBitmap(original,new Rect(left,top,left+side,top+side),new Rect(0,0,size,size),new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG));original.recycle();return result;
    }
    private static String image(NativeInstances instances,String id,Bitmap bitmap)throws Exception {
        ByteArrayOutputStream out=new ByteArrayOutputStream();if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("Image could not be saved.");return pinPng(instances,id,out.toByteArray());
    }
    static String pinPng(NativeInstances instances,String id,byte[] png)throws Exception {
        if(png.length>MAX_BYTES||!format(png).equals("png"))throw new IOException("Invalid managed image.");
        String hash=RuntimeFiles.hex(MessageDigest.getInstance("SHA-256").digest(png));File dir=folder(instances,id);dir.mkdirs();File dest=new File(dir,hash+".png");
        if(Files.isSymbolicLink(dest.toPath()))throw new IOException("Unsafe managed image.");
        if(!dest.isFile()){File tmp=File.createTempFile("art-",".partial",dir);try{Files.write(tmp.toPath(),png);Files.move(tmp.toPath(),dest.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{tmp.delete();}}return hash+".png";
    }
    public static void choose(Context context,NativeInstances instances,String id,Uri uri)throws Exception {
        instances.get(id);byte[] bytes;try(InputStream in=context.getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("Picture unavailable. Choose it again.");bytes=bounded(in);}
        Bitmap bitmap=decode(bytes,512);String name;try{name=image(instances,id,bitmap);}finally{bitmap.recycle();}
        synchronized(InstanceArtwork.class){JSONObject data=metadata(instances,id);data.put("custom",name).put("mode","custom");save(instances,id,data);}
    }
    public static synchronized void mode(NativeInstances instances,String id,String mode)throws Exception {
        instances.get(id);if(!Arrays.asList("pack","default").contains(mode)&&!(mode!=null&&mode.startsWith("builtin:")&&BuiltinArtwork.valid(mode.substring(8))))throw new IOException("Invalid image choice.");JSONObject data=metadata(instances,id);data.put("mode",mode);save(instances,id,data);
    }
    public static synchronized void pack(NativeInstances instances,String id,Bitmap bitmap)throws Exception {JSONObject data=metadata(instances,id);data.put("pack",image(instances,id,bitmap));save(instances,id,data);}
    private static File managed(NativeInstances instances,String id,String name)throws Exception {
        if(!name.matches("[a-f0-9]{64}\\.png"))return null;File f=new File(folder(instances,id),name);if(!f.isFile()||f.length()>MAX_BYTES||Files.isSymbolicLink(f.toPath())||!f.getCanonicalFile().getParentFile().equals(folder(instances,id).getCanonicalFile()))return null;return f;
    }
    public static boolean needsPack(NativeInstances instances,JSONObject instance){try{if(instance==null)return false;String id=instance.getString("id");JSONObject data=metadata(instances,id);return data.optString("mode","pack").equals("pack")&&managed(instances,id,data.optString("pack"))==null;}catch(Exception e){return false;}}
    private static final LinkedHashMap<String,Bitmap> profiles=new LinkedHashMap<>(16,.75f,true);
    public static synchronized Bitmap profile(NativeInstances instances,JSONObject instance) {
        if(instance==null)return null;try{String id=instance.getString("id");JSONObject data=metadata(instances,id);String mode=data.optString("mode","pack");File f=managed(instances,id,mode.equals("custom")?data.optString("custom"):mode.equals("pack")?data.optString("pack"):"");if(f==null)return null;Bitmap bitmap=profiles.get(f.getPath());if(bitmap==null){bitmap=BitmapFactory.decodeFile(f.getPath());if(bitmap!=null){profiles.put(f.getPath(),bitmap);if(profiles.size()>12)profiles.remove(profiles.keySet().iterator().next());}}return bitmap;}catch(Exception e){return null;}
    }
    public static String selectedMode(NativeInstances instances,JSONObject instance) {
        try{return instance==null?"default":metadata(instances,instance.getString("id")).optString("mode","pack");}
        catch(Exception ignored){return "default";}
    }
    /** A missing/corrupt custom or pack image falls back to bundled artwork without network access. */
    public static Bitmap profile(Context context,NativeInstances instances,JSONObject instance) {
        Bitmap image=profile(instances,instance);if(image!=null)return image;
        String mode=selectedMode(instances,instance);
        return BuiltinArtwork.image(context,mode.startsWith("builtin:")?mode.substring(8):"vanilla");
    }
    static String contentKey(JSONObject item){String hash=item.optString("sha512",item.optString("checksum"));return hash.matches("(?i)([a-f0-9]{40}|[a-f0-9]{64}|[a-f0-9]{128})")?hash.toLowerCase(Locale.ROOT):"";}
    public static synchronized JSONObject association(NativeInstances instances,String id,JSONObject item) {
        try{JSONObject entries=metadata(instances,id).optJSONObject("content");JSONObject entry=entries==null?null:entries.optJSONObject(contentKey(item));return entry==null?new JSONObject():new JSONObject(entry.toString());}catch(Exception e){return new JSONObject();}
    }
    public static synchronized void associate(NativeInstances instances,String id,JSONObject item,JSONObject info,Bitmap bitmap)throws Exception {
        String key=contentKey(item);if(key.isEmpty())return;JSONObject data=metadata(instances,id),entries=data.optJSONObject("content");if(entries==null)entries=new JSONObject();
        JSONObject entry=entries.optJSONObject(key);if(entry==null)entry=new JSONObject();for(String k:new String[]{"projectId","versionId","title","iconUrl"})if(info.has(k))entry.put(k,info.getString(k));
        if(bitmap!=null)entry.put("image",image(instances,id,bitmap));entries.put(key,entry);data.put("content",entries);save(instances,id,data);
    }
    public static Bitmap content(NativeInstances instances,String id,JSONObject item) {
        try{File f=managed(instances,id,association(instances,id,item).optString("image"));return f==null?null:BitmapFactory.decodeFile(f.getPath());}catch(Exception e){return null;}
    }
    public static File verifiedSource(NativeInstances instances,String id,JSONObject item)throws Exception {
        String hash=contentKey(item);if(hash.isEmpty())throw new IOException("Content checksum missing.");String path=item.optString("sourcePath");if(path.isEmpty())path="content/mods/"+ContentPolicy.fileName(item.getString("filename"));
        File source=RuntimeFiles.safe(instances.directory(id),path);if(!source.isFile()||!RuntimeFiles.hash(source,hash,System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5)).equalsIgnoreCase(hash))throw new IOException("Content has changed.");return source;
    }
    public static Bitmap embedded(NativeInstances instances,String id,JSONObject item) {
        try{File source=verifiedSource(instances,id,item);
            try(ZipFile zip=new ZipFile(source)){String logo="";ZipEntry meta=zip.getEntry("fabric.mod.json");if(meta!=null&&meta.getSize()<=256*1024){try(InputStream in=zip.getInputStream(meta)){JSONObject mod=new JSONObject(new String(bounded(in),java.nio.charset.StandardCharsets.UTF_8));Object icon=mod.opt("icon");if(icon instanceof String)logo=(String)icon;else if(icon instanceof JSONObject){JSONObject sizes=(JSONObject)icon;for(Iterator<String> keys=sizes.keys();keys.hasNext();){String key=keys.next();if(sizes.opt(key) instanceof String)logo=sizes.getString(key);}}}}
                if(logo.isEmpty()){meta=zip.getEntry("quilt.mod.json");if(meta!=null&&meta.getSize()<=256*1024)try(InputStream in=zip.getInputStream(meta)){JSONObject q=new JSONObject(new String(bounded(in),java.nio.charset.StandardCharsets.UTF_8)).getJSONObject("quilt_loader").optJSONObject("metadata");if(q!=null)logo=q.optString("icon");}}
                if(logo.isEmpty()){for(String toml:new String[]{"META-INF/mods.toml","META-INF/neoforge.mods.toml"}){ZipEntry e=zip.getEntry(toml);if(e!=null&&e.getSize()<=256*1024)try(InputStream in=zip.getInputStream(e)){java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?m)^\\s*logoFile\\s*=\\s*[\"']([^\"']+)[\"']").matcher(new String(bounded(in),java.nio.charset.StandardCharsets.UTF_8));if(m.find())logo=m.group(1);}}}
                if(logo.isEmpty())logo="pack.png";ContentPolicy.archivePath(logo);ZipEntry e=zip.getEntry(logo);if(e==null||e.isDirectory()||e.getSize()>MAX_BYTES)return null;try(InputStream in=zip.getInputStream(e)){return decode(bounded(in),256);}
            }
        }catch(Exception e){return null;}
    }
    public static final class Profile extends View {
        private Bitmap image;private final ContentArtwork loader;
        private final NativeInstances instances;private final JSONObject item;
        public void refresh(){image=profile(getContext(),instances,item);invalidate();}
        public Profile(Context context,NativeInstances instances,JSONObject item){super(context);this.instances=instances;this.item=item;loader=new ContentArtwork(context);image=profile(context,instances,item);setContentDescription((item==null?"Instance":item.optString("name"))+" image");
            if(item!=null&&needsPack(instances,item)){JSONArray records=item.optJSONArray("mods");if(records!=null)for(int i=0;i<records.length();i++){JSONObject record=records.optJSONObject(i);if(record!=null&&record.optBoolean("pack")){try{JSONObject tagged=new JSONObject(record.toString()).put("artworkInstanceId",item.getString("id"));loader.request(tagged,true,value->{Bitmap current=profile(instances,item);if(current!=null){image=current;invalidate();}});}catch(Exception ignored){}break;}}}}
        @Override protected void onDraw(Canvas canvas){ContentArtwork.draw(canvas,new RectF(0,0,getWidth(),getHeight()),image,true);}
        @Override protected void onDetachedFromWindow(){loader.close();super.onDetachedFromWindow();}
    }
}
