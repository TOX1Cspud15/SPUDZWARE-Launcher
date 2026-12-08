package net.spudzware.nativecore;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.security.keystore.KeyPermanentlyInvalidatedException;
import android.util.AtomicFile;
import java.io.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.json.*;

/** Shared phone/Quest vault. Only reusable credentials persist; game bearers stay in process memory. */
public final class SecureVault implements MicrosoftAuth.Vault {
    private static final String ALIAS="spudzware.microsoft.v1"; // Retain existing app-upgrade key identity.
    private static final int MAX_BYTES=128*1024;
    private static final byte[] AAD="spudzware.microsoft.session.v2".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    interface Storage { byte[] read() throws Exception; void write(byte[] value) throws Exception; void delete() throws Exception; }
    interface Keys { SecretKey existing() throws Exception; SecretKey forWrite() throws Exception; }
    static final class Memory { JSONObject session; }
    private static final Map<String,Memory> SESSIONS=new ConcurrentHashMap<>();
    public static final class StorageFailure extends Exception {
        public final String operation,type;
        StorageFailure(String operation,String type){super("SECURE SESSION "+operation+": Android Keystore storage failed ("+type+"). Sign in again if the saved session is unavailable. No plaintext fallback was used.");this.operation=operation;this.type=type;}
    }
    private static final class InvalidSession extends Exception { InvalidSession(String type){super(type);} }
    private final Storage storage;private final Keys keys;private final Memory memory;
    public SecureVault(Context context) {
        File path=new File(context.getNoBackupFilesDir(),"microsoft-session.enc");
        storage=new Files(new AtomicFile(path));keys=new AndroidKeys(ALIAS);memory=SESSIONS.computeIfAbsent(path.getAbsolutePath(),k->new Memory());
    }
    SecureVault(Storage storage,Keys keys,Memory memory){this.storage=storage;this.keys=keys;this.memory=memory;}
    static final class AndroidKeys implements Keys {
        private final String alias;AndroidKeys(String alias){this.alias=alias;}
        private KeyStore store() throws Exception {KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);return store;}
        public SecretKey existing() throws Exception {KeyStore store=store();return store.containsAlias(alias)?(SecretKey)store.getKey(alias,null):null;}
        public SecretKey forWrite() throws Exception {
            try {SecretKey key=existing();if(key!=null){Cipher probe=Cipher.getInstance("AES/GCM/NoPadding");probe.init(Cipher.ENCRYPT_MODE,key);return key;}}
            catch(KeyPermanentlyInvalidatedException|UnrecoverableKeyException invalid){store().deleteEntry(alias);}
            KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build());
            return generator.generateKey();
        }
    }
    static SecureVault diagnostic(Context context,String scope){
        if(!scope.matches("[a-z0-9-]{1,64}"))throw new IllegalArgumentException("Invalid diagnostic scope");
        return new SecureVault(new Files(new AtomicFile(new File(context.getNoBackupFilesDir(),"microsoft-probe-"+scope+".enc"))),new AndroidKeys("spudzware.microsoft.probe."+scope),new Memory());
    }
    private static final class Files implements Storage {
        private final AtomicFile file;Files(AtomicFile file){this.file=file;}
        public byte[] read() throws Exception {
            if(!file.getBaseFile().exists()&&!new File(file.getBaseFile()+".bak").exists())return null;
            try(InputStream in=file.openRead();ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>MAX_BYTES)throw new InvalidSession("OversizedPayload");out.write(b,0,n);}return out.toByteArray();
            }
        }
        public void write(byte[] value) throws Exception {
            FileOutputStream out=null;try {out=file.startWrite();out.write(value);file.finishWrite(out);out=null;}finally{if(out!=null)file.failWrite(out);}
        }
        public void delete(){file.delete();}
    }
    private static JSONObject reusable(JSONObject value) throws Exception {
        AuthProtocol.required(value,"refresh",32768);
        boolean owned=value.optBoolean("javaOwned",true);
        if(owned)AuthProtocol.profile(new JSONObject().put("id",value.getString("uuid")).put("name",value.getString("username")));
        String subject=value.optString("microsoftSubject","");
        String policy=value.optString("microsoftIdentityPolicy","");boolean quest=policy.equals(MicrosoftAuth.QUEST_IDENTITY_POLICY);
        if(!policy.isEmpty()&&!quest)throw new InvalidSession("InvalidMicrosoftIdentityPolicy");
        if(((!owned&&!quest)||value.has("microsoftSubject"))&&!subject.matches("[a-f0-9]{64}"))throw new InvalidSession("InvalidMicrosoftSubject");
        new MicrosoftConfig(value.getString("clientId"),value.getString("authority"),"Stored Account");
        JSONObject saved=new JSONObject().put("schemaVersion",2).put("refresh",value.getString("refresh"))
            .put("clientId",value.getString("clientId")).put("authority",value.getString("authority"))
            .put("javaOwned",owned).put("profileVerified",owned)
            .put("expiresAt",value.optLong("expiresAt")).put("method",value.optString("method","Device Code"));
        if(owned)saved.put("username",value.getString("username")).put("uuid",value.getString("uuid"));
        if(!subject.isEmpty())saved.put("microsoftSubject",subject);
        if(quest)saved.put("microsoftIdentityPolicy",policy);
        return saved;
    }

    private JSONObject decrypt(byte[] bytes) throws Exception {
        if(bytes.length<30||bytes.length>MAX_BYTES||(bytes[0]!=1&&bytes[0]!=2)||bytes[1]!=12)throw new InvalidSession("InvalidEnvelope");
        SecretKey key=keys.existing();if(key==null)throw new InvalidSession("MissingKeystoreKey"); // Never generate a key while reading.
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,Arrays.copyOfRange(bytes,2,14)));
        if(bytes[0]==2)cipher.updateAAD(AAD);
        byte[] plain=cipher.doFinal(bytes,14,bytes.length-14);
        try {JSONObject result=new JSONObject(new String(plain,java.nio.charset.StandardCharsets.UTF_8));try{return reusable(result);}catch(Exception malformed){throw new InvalidSession("InvalidSessionMetadata");}}
        finally {Arrays.fill(plain,(byte)0);}
    }
    @Override public void save(JSONObject value) throws Exception {
        synchronized(memory) {
            byte[] plain=null,encrypted=null,envelope=null,check=null;
            try {
                plain=reusable(value).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                if(plain.length>MAX_BYTES-30)throw new InvalidSession("OversizedPayload");
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
                SecretKey key=keys.forWrite();
                try {cipher.init(Cipher.ENCRYPT_MODE,key);}catch(KeyPermanentlyInvalidatedException invalid){throw invalid;}
                cipher.updateAAD(AAD);encrypted=cipher.doFinal(plain);byte[] iv=cipher.getIV();
                if(iv.length!=12)throw new InvalidSession("InvalidNonce");
                envelope=new byte[2+iv.length+encrypted.length];envelope[0]=2;envelope[1]=12;System.arraycopy(iv,0,envelope,2,iv.length);System.arraycopy(encrypted,0,envelope,14,encrypted.length);
                storage.write(envelope);check=storage.read();
                if(check==null||!MessageDigest.isEqual(envelope,check))throw new IOException("WriteVerificationFailed");
                JSONObject verified=decrypt(check);
                if(!verified.getString("refresh").equals(value.getString("refresh")))throw new IOException("WriteVerificationFailed");
                memory.session=new JSONObject(value.toString()); // Publish a usable bearer only after secure persistence verifies.
            } catch(Exception error){throw new StorageFailure("SAVE",error.getClass().getSimpleName());}
            finally{for(byte[] bytes:new byte[][]{plain,encrypted,envelope,check})if(bytes!=null)Arrays.fill(bytes,(byte)0);}
        }
    }
    @Override public JSONObject read() throws Exception {
        synchronized(memory) {
            if(memory.session!=null)return new JSONObject(memory.session.toString());
            byte[] bytes=null;
            try {bytes=storage.read();if(bytes==null)return null;JSONObject saved=decrypt(bytes);saved.put("expiresAt",0);saved.remove("minecraft");return saved;}
            catch(InvalidSession|BadPaddingException|JSONException|KeyPermanentlyInvalidatedException|UnrecoverableKeyException error) {
                memory.session=null;try{storage.delete();}catch(Exception cleanup){throw new StorageFailure("LOAD","Cleanup"+cleanup.getClass().getSimpleName());}throw new StorageFailure("LOAD",error instanceof InvalidSession?error.getMessage():error.getClass().getSimpleName());
            } catch(Exception error){throw new StorageFailure("LOAD",error.getClass().getSimpleName());}
            finally{if(bytes!=null)Arrays.fill(bytes,(byte)0);}
        }
    }
    @Override public void clear() throws Exception {synchronized(memory){memory.session=null;try{storage.delete();}catch(Exception error){throw new StorageFailure("DELETE",error.getClass().getSimpleName());}}}
}
