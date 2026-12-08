package net.spudzware.launcher.mobile.hosting;

import android.content.Context;
import android.security.keystore.*;
import android.util.AtomicFile;
import org.json.JSONObject;
import java.io.*;
import java.security.KeyStore;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** SPUDZWARE-only Keystore alias/file; Microsoft credentials are untouched. */
public final class ServiceCredentials {
    private static final String ALIAS="spudzware.hosting.session.v1";private final AtomicFile file;
    public ServiceCredentials(Context context){file=new AtomicFile(new File(context.getNoBackupFilesDir(),"spudzware-services.enc"));}
    private SecretKey key() throws Exception {KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);if(store.containsAlias(ALIAS))return (SecretKey)store.getKey(ALIAS,null);KeyGenerator gen=KeyGenerator.getInstance("AES","AndroidKeyStore");gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes("GCM").setEncryptionPaddings("NoPadding").build());return gen.generateKey();}
    public synchronized JSONObject read() throws Exception {
        if(!file.getBaseFile().exists())return null;if(file.getBaseFile().length()>65536)throw new IOException("Secure service storage exceeds limit.");byte[] data=file.readFully();if(data.length<30||data[0]!=1)throw new IOException("Reconnect your SPUDZWARE account.");Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Arrays.copyOfRange(data,1,13)));byte[] plain=cipher.doFinal(data,13,data.length-13);try{return new JSONObject(new String(plain,java.nio.charset.StandardCharsets.UTF_8));}finally{Arrays.fill(plain,(byte)0);Arrays.fill(data,(byte)0);}
    }
    public synchronized void save(JSONObject value) throws Exception {
        HostHttp.credential(value.getString("token"));byte[] plain=value.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);FileOutputStream out=null;
        try{Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key());byte[] encrypted=cipher.doFinal(plain);out=file.startWrite();out.write(1);out.write(cipher.getIV());out.write(encrypted);file.finishWrite(out);out=null;Arrays.fill(encrypted,(byte)0);}finally{Arrays.fill(plain,(byte)0);if(out!=null)file.failWrite(out);}
    }
    public synchronized void clear(){file.delete();}
}
