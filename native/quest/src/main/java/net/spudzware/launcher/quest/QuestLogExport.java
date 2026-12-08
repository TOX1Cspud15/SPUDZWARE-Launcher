package net.spudzware.launcher.quest;
import android.app.*;import android.content.*;import android.net.Uri;import android.os.*;import android.provider.MediaStore;import java.io.*;import java.util.function.Consumer;
/** API29+ scoped Downloads export; no storage permission, vault export or ADB requirement. */
public final class QuestLogExport {
 private QuestLogExport(){}
 public static void deliver(Activity owner,File zip,Consumer<String> status){
  Uri pending=null;
  try{
   ContentResolver resolver=owner.getContentResolver();ContentValues values=new ContentValues();values.put(MediaStore.Downloads.DISPLAY_NAME,zip.getName());values.put(MediaStore.Downloads.MIME_TYPE,"application/zip");values.put(MediaStore.Downloads.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/SPUDZWARE");values.put(MediaStore.Downloads.IS_PENDING,1);
   pending=resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);if(pending==null)throw new IOException("Downloads provider did not create a document");
   try(InputStream in=new FileInputStream(zip);OutputStream out=resolver.openOutputStream(pending)){if(out==null)throw new IOException("Downloads provider did not open the document");byte[] bytes=new byte[8192];int count;while((count=in.read(bytes))>=0)if(count>0)out.write(bytes,0,count);out.flush();}
   ContentValues ready=new ContentValues();ready.put(MediaStore.Downloads.IS_PENDING,0);if(resolver.update(pending,ready,null,null)<1)throw new IOException("Downloads document could not be published");
   status.accept("Logs exported to Downloads/SPUDZWARE/"+zip.getName());final Uri document=pending;owner.runOnUiThread(()->{if(owner.isFinishing()||owner.isDestroyed())return;new AlertDialog.Builder(owner).setTitle("Logs exported").setMessage("Saved in Downloads/SPUDZWARE/"+zip.getName()).setPositiveButton("Done",null).setNeutralButton("Share",(d,w)->share(owner,document)).show();});
  }catch(Exception error){if(pending!=null)try{owner.getContentResolver().delete(pending,null,null);}catch(Exception ignored){}status.accept("Downloads export unavailable: "+error.getClass().getSimpleName()+". Choose a sharing destination.");
   Uri uri=new Uri.Builder().scheme("content").authority(owner.getPackageName()+".logs").appendPath(zip.getName()).build();owner.runOnUiThread(()->{if(!owner.isFinishing()&&!owner.isDestroyed())share(owner,uri);});
  }
 }
 private static void share(Activity owner,Uri uri){Intent send=new Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);send.setClipData(ClipData.newRawUri("SPUDZWARE launch logs",uri));try{owner.startActivity(Intent.createChooser(send,"Export SPUDZWARE logs"));}catch(ActivityNotFoundException error){new AlertDialog.Builder(owner).setTitle("No log export target").setMessage("This headset has no Downloads/share provider available. The sanitized ZIP remains saved in app-private export storage; install a compatible file/share application to export it.").setPositiveButton("Close",null).show();}}
}
