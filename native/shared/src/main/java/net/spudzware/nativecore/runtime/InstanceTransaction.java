package net.spudzware.nativecore.runtime;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.json.*;

/** Durable rollback for managed mods/configs only. Worlds and screenshots are never transaction targets. */
public final class InstanceTransaction implements AutoCloseable {
    private final File root, journal, backup;
    private final JSONObject data;
    private final long deadline;
    private boolean committed, validationPending;
    public final String token;
    public InstanceTransaction(File root, String kind, long deadline) throws Exception {
        this.root=root.getCanonicalFile();this.deadline=deadline;
        journal=new File(root,"content-transaction.json");backup=new File(root,"transaction-backup");
        if(journal.exists())throw new IOException("An interrupted transaction must be recovered before installing.");
        token=UUID.randomUUID().toString();data=new JSONObject().put("kind",kind).put("token",token).put("changes",new JSONArray());
        backup.mkdirs();RuntimeFiles.write(journal,data);
    }
    private static File target(File root,String relative,String kind)throws Exception {
        File f=RuntimeFiles.safe(root,relative);
        if("content".equals(kind)&&relative.equals("runtime4010/current.json"))return f;
        if("content".equals(kind)&&relative.startsWith("game/")){
            String path=relative.substring(5);
            if(path.equals(ModpackImport.EMI_STATE)||ModpackImport.extraPackDirectory(path)){
                ModpackImport.path(path);
                if(!f.equals(new File(root.getCanonicalFile(),relative)))throw new IOException("Pack data must stay in its instance game folder.");
                return f;
            }
        }
        if(!(relative.startsWith("game/mods/")||relative.startsWith("game/config/")||relative.startsWith("game/resourcepacks/")||relative.startsWith("game/shaderpacks/")||relative.startsWith("game/resources/")||relative.startsWith("content/")||relative.equals("game/options.txt")||("runtime".equals(kind)&&relative.matches("runtime4010/generations/[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}/(?:quest-vr-runtime|managed-mods|installed|receipt-recovery|receipt-recovery-pin)\\.json"))))throw new IOException("Unmanaged transaction target; user worlds are preserved.");
        return f;
    }
    public void put(String relative,File source,boolean allowReplace,String previousPin)throws Exception {
        File to=target(root,relative,data.optString("kind"));String next=RuntimeFiles.sha256(source,deadline);
        if(to.exists()) {
            String old=RuntimeFiles.sha256(to,deadline);
            if(old.equals(next))return;
            if(!allowReplace&&(previousPin==null||!old.equals(previousPin)))throw new IOException("User file preserved: "+relative+". Choose a new instance or explicitly review replacement.");
        }
        change(relative,to,source,next);
    }
    public void remove(String relative,String previousPin)throws Exception {
        File to=target(root,relative,data.optString("kind"));if(!to.exists())return;
        if(previousPin==null||!RuntimeFiles.sha256(to,deadline).equals(previousPin))throw new IOException("Modified user file preserved: "+relative);
        change(relative,to,null,"");
    }
    private void change(String relative,File to,File source,String next)throws Exception {
        if(Thread.currentThread().isInterrupted()||System.nanoTime()>deadline)throw new InterruptedIOException("Content transaction cancelled or timed out.");
        JSONArray rows=data.getJSONArray("changes");
        for(int i=0;i<rows.length();i++)if(relative.equals(rows.getJSONObject(i).getString("path")))throw new IOException("Duplicate transaction target.");
        String old=to.isFile()?RuntimeFiles.sha256(to,deadline):"";String name=Integer.toString(rows.length());
        if(to.exists()&&!to.isFile())throw new IOException("Managed target is not a regular file.");
        if(!old.isEmpty())RuntimeFiles.copy(to,new File(backup,name));
        rows.put(new JSONObject().put("path",relative).put("backup",name).put("old",old).put("next",next));
        RuntimeFiles.write(journal,data); // Save intent before touching the live file.
        if(source==null)Files.deleteIfExists(to.toPath());else RuntimeFiles.copy(source,to);
    }
    /** Quest retains fully staged files after validation failure; activation still requires all checks. */
    public void retainForValidation()throws Exception {data.put("validationPending",true);RuntimeFiles.write(journal,data);validationPending=true;}
    public static boolean awaitingValidation(File root)throws Exception {File journal=new File(root,"content-transaction.json");return journal.isFile()&&RuntimeFiles.object(journal).optBoolean("validationPending");}
    public void commit()throws Exception {committed=true;cleanup(root);}
    @Override public void close()throws Exception {if(!committed&&!validationPending)recover(root,"");}
    public static String pendingToken(File root)throws Exception {File journal=new File(root,"content-transaction.json");return journal.isFile()?RuntimeFiles.object(journal).getString("token"):"";}
    public static String pendingKind(File root)throws Exception {File journal=new File(root,"content-transaction.json");return journal.isFile()?RuntimeFiles.object(journal).getString("kind"):"";}
    public static void recover(File root,String activatedToken)throws Exception {
        File journal=new File(root,"content-transaction.json");if(!journal.exists())return;
        JSONObject data=RuntimeFiles.object(journal);
        if(!data.getString("token").equals(activatedToken)) {
            JSONArray rows=data.getJSONArray("changes");if(rows.length()>20000)throw new IOException("Invalid recovery journal.");
            long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.MINUTES.toNanos(2);
            for(int i=rows.length()-1;i>=0;i--) {
                JSONObject row=rows.getJSONObject(i);File to=target(root,row.getString("path"),data.optString("kind"));String current=to.isFile()?RuntimeFiles.sha256(to,deadline):"";
                if(current.equals(row.getString("old")))continue;
                if(!current.equals(row.getString("next")))throw new IOException("Recovery found a modified user file. It was preserved: "+row.getString("path"));
                if(row.getString("old").isEmpty())Files.deleteIfExists(to.toPath());
                else {File from=RuntimeFiles.safe(new File(root,"transaction-backup"),row.getString("backup"));if(!from.isFile()||!RuntimeFiles.sha256(from,deadline).equals(row.getString("old")))throw new IOException("Recovery backup needs manual inspection.");RuntimeFiles.copy(from,to);}
            }
        }
        cleanup(root);
    }
    private static void cleanup(File root)throws IOException {
        // Delete the journal last; recovery is idempotent if cleanup is interrupted.
        File backup=new File(root,"transaction-backup");File[] files=backup.listFiles();if(files!=null)for(File f:files)Files.deleteIfExists(f.toPath());Files.deleteIfExists(backup.toPath());Files.deleteIfExists(new File(root,"content-transaction.json").toPath());
    }
}
