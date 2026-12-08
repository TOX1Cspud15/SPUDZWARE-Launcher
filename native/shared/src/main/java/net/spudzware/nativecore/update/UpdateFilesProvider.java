package net.spudzware.nativecore.update;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;

/** Grants read-only access to one verified APK without exposing other app files. */
public final class UpdateFilesProvider extends ContentProvider {
    @Override public boolean onCreate() {return true;}
    private File file(Uri uri) throws FileNotFoundException {
        String name = uri.getLastPathSegment();if (!uri.getAuthority().equals(getContext().getPackageName()+".updater.files") || !uri.getPath().equals("/"+name) || name == null || !name.matches("[0-9a-f]{64}\\.apk")) throw new FileNotFoundException("Invalid update file");
        File file = new File(getContext().getCacheDir(), "updates/"+name);if (!file.isFile()) throw new FileNotFoundException("Update is unavailable");return file;
    }
    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {if (!"r".equals(mode)) throw new FileNotFoundException("Read only");return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY);}
    @Override public String getType(Uri uri) {return "application/vnd.android.package-archive";}
    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {try {File f = file(uri);MatrixCursor out = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});out.addRow(new Object[]{"SPUDZWARE-update.apk", f.length()});return out;} catch (FileNotFoundException e) {return null;}}
    @Override public Uri insert(Uri uri, ContentValues values) {throw new UnsupportedOperationException("Read only");}
    @Override public int update(Uri uri, ContentValues values, String where, String[] args) {throw new UnsupportedOperationException("Read only");}
    @Override public int delete(Uri uri, String where, String[] args) {throw new UnsupportedOperationException("Read only");}
}
