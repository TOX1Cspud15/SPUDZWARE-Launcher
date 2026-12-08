package net.spudzware.nativecore;
import android.app.Instrumentation;
import android.os.Bundle;
import android.content.Context;
import android.util.AtomicFile;
import org.json.*;
import java.io.*;
import java.security.KeyStore;
import java.nio.charset.StandardCharsets;
/** Dedicated fake-account probe; it never reads or changes the real Microsoft/service session. */
public final class SecureVaultInstrumentation extends Instrumentation {
    private String phase;private static final String SCOPE="lifecycle-test",ALIAS="spudzware.microsoft.probe."+SCOPE;
    @Override public void onCreate(Bundle arguments){super.onCreate(arguments);phase=arguments==null?"write":arguments.getString("phase","write");start();}
    private static void require(boolean value,String check){if(!value)throw new AssertionError(check);}
    private static JSONObject session()throws Exception{return new JSONObject().put("refresh","PRIVATE-INSTRUMENT-REFRESH").put("minecraft","PRIVATE-INSTRUMENT-BEARER").put("expiresAt",System.currentTimeMillis()+3600000).put("clientId","bc47c2df-bfa1-4ae4-8968-51e5a424ac21").put("authority","consumers").put("username","Probe_Player").put("uuid","12345678123412341234123456789abc");}
    @Override public void onStart(){Bundle result=new Bundle();try{
        Context context=getTargetContext();SecureVault vault=SecureVault.diagnostic(context,SCOPE);File path=new File(context.getNoBackupFilesDir(),"microsoft-probe-"+SCOPE+".enc");
        if(phase.equals("write")){vault.clear();vault.save(session());byte[] data=new AtomicFile(path).readFully();require(data[0]==2,"envelope version");require(!new String(data,StandardCharsets.UTF_8).contains("PRIVATE-INSTRUMENT"),"no plaintext payload");require(vault.read().has("minecraft"),"bearer available only in memory");result.putString("secure_save","PASS");result.putString("ciphertext_only","PASS");}
        else {JSONObject restored=vault.read();require(restored!=null&&restored.getString("refresh").equals("PRIVATE-INSTRUMENT-REFRESH"),"restart reusable credential");require(!restored.has("minecraft")&&restored.getLong("expiresAt")==0,"restart requires real game-service refresh");result.putString("process_restart_load","PASS");vault.save(session().put("refresh","ROTATED-INSTRUMENT-REFRESH"));require(SecureVault.diagnostic(context,SCOPE).read().getString("refresh").equals("ROTATED-INSTRUMENT-REFRESH"),"rotated credential");result.putString("secure_rotation","PASS");
            KeyStore keys=KeyStore.getInstance("AndroidKeyStore");keys.load(null);keys.deleteEntry(ALIAS);boolean missing=false;try{SecureVault.diagnostic(context,SCOPE).read();}catch(SecureVault.StorageFailure expected){missing=expected.type.equals("MissingKeystoreKey");}require(missing&&!path.exists(),"missing key deletes only invalid probe payload");result.putString("missing_key_recovery","PASS");
            vault=SecureVault.diagnostic(context,SCOPE);vault.save(session());AtomicFile file=new AtomicFile(path);byte[] bytes=file.readFully();bytes[bytes.length-1]^=1;FileOutputStream stream=file.startWrite();stream.write(bytes);file.finishWrite(stream);boolean corrupted=false;try{SecureVault.diagnostic(context,SCOPE).read();}catch(SecureVault.StorageFailure expected){corrupted=true;}require(corrupted&&!path.exists(),"corrupt payload removal");result.putString("corruption_recovery","PASS");vault.save(session());vault.clear();require(!path.exists()&&vault.read()==null,"sign out removes session");keys.deleteEntry(ALIAS);result.putString("secure_delete","PASS");}
        result.putString("status","PASS");finish(android.app.Activity.RESULT_OK,result);
    }catch(Throwable error){result.putString("status","FAIL");result.putString("error_type",error.getClass().getSimpleName());finish(android.app.Activity.RESULT_CANCELED,result);}}
}
