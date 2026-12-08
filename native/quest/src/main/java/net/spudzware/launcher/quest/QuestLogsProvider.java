package net.spudzware.launcher.quest;
import android.content.*;import android.database.*;import android.net.Uri;import android.os.ParcelFileDescriptor;import android.provider.OpenableColumns;import java.io.*;
/** Export-only, read-only URI grants. Never exposes an instance, vault, key or arbitrary app path. */
public final class QuestLogsProvider extends ContentProvider {
 @Override public boolean onCreate(){return true;}
 private File resolve(Uri uri)throws IOException{
  String name=uri.getLastPathSegment();if(name==null||!uri.getAuthority().equals(getContext().getPackageName()+".logs")||!uri.getPath().equals("/"+name)||!name.matches("SPUDZWARE-QUEST-LOGS-[0-9a-f-]+\\.zip"))throw new FileNotFoundException("Invalid log export URI");
  File root=new File(getContext().getCacheDir(),"quest-log-exports").getCanonicalFile(),file=new File(root,name).getCanonicalFile();if(!root.equals(file.getParentFile())||!file.isFile())throw new FileNotFoundException("Log export unavailable");return file;
 }
 @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{if(!"r".equals(mode))throw new FileNotFoundException("Read only");try{return ParcelFileDescriptor.open(resolve(uri),ParcelFileDescriptor.MODE_READ_ONLY);}catch(IOException error){throw new FileNotFoundException(error.getMessage());}}
 @Override public String getType(Uri uri){return "application/zip";}
 @Override public Cursor query(Uri uri,String[] projection,String selection,String[] arguments,String sort){try{File file=resolve(uri);MatrixCursor row=new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE});row.addRow(new Object[]{file.getName(),file.length()});return row;}catch(IOException error){return null;}}
 @Override public Uri insert(Uri uri,ContentValues values){throw new UnsupportedOperationException("Read only");}
 @Override public int update(Uri uri,ContentValues values,String selection,String[] arguments){throw new UnsupportedOperationException("Read only");}
 @Override public int delete(Uri uri,String selection,String[] arguments){throw new UnsupportedOperationException("Read only");}
}
