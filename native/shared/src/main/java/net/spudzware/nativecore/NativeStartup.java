package net.spudzware.nativecore;

import android.content.Context;
import java.util.concurrent.*;
import java.util.function.Supplier;
import org.json.*;

/** Observable initialization; app remains usable when any remote service is unavailable. */
public final class NativeStartup implements AutoCloseable {
    public interface Listener {void changed();}
    public final ServiceConnection connection;private final NativeCatalog catalog;private final NativeSettings settings;private final Listener listener;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();private volatile boolean closed,busy;
    public volatile boolean configurationReady,microsoftReady,metadataReady,modsReady,metadataAttempted,modsAttempted;
    public volatile String config="Checking bundled configuration…",microsoft="Checking Microsoft configuration…",metadata="Loading official Minecraft metadata…",mods="Loading mod services…";
    public volatile String latestRelease="",latestSnapshot="";
    public NativeStartup(Context context,NativeInstances instances,NativeSettings settings,Supplier<String> token,Listener listener){
        this.catalog=new NativeCatalog(context,instances);this.settings=settings;this.listener=listener;
        connection=new ServiceConnection(token,(state,status,delay)->{if(!closed){listener.changed();if(state==ServiceConnection.State.CONNECTED&&!metadataReady)refresh(false);}});
        try{ProductionConfig.validate();configurationReady=true;config="Application configuration ✓";}catch(Exception e){config="Application configuration invalid";}
        try{settings.microsoft();microsoftReady=true;microsoft="Microsoft configuration ✓";}catch(Exception e){microsoft="Microsoft configuration invalid";}
    }
    public synchronized void refresh(boolean force){
        if(closed||busy||!configurationReady)return;busy=true;metadata="Checking official version cache…";listener.changed();
        worker.execute(()->{
            try{catalog.minecraft(force);latestRelease=catalog.latestRelease();latestSnapshot=catalog.latestSnapshot();metadataReady=true;metadata="Minecraft "+latestRelease+" · "+catalog.metadataStatus();}catch(Exception e){metadataReady=false;metadata="Minecraft metadata unavailable · retry refresh";}finally{metadataAttempted=true;}
            if(!closed)listener.changed();
            if(closed){busy=false;return;}
            try{JSONObject search=catalog.search("","mod","","fabric",0);modsReady=search.optJSONArray("hits")!=null;mods=modsReady?"Modrinth services ✓":"Mod services unavailable";}catch(Exception e){modsReady=false;mods="Mod services offline · browse retries";}finally{modsAttempted=true;busy=false;}
            if(!closed)listener.changed();
        });
    }
    public void resume(){if(configurationReady)connection.resume();refresh(false);}
    public void pause(){connection.pause();}
    public boolean finished(){return metadataAttempted&&modsAttempted&&connection.httpStatus()!=0||metadataAttempted&&modsAttempted&&connection.state()==ServiceConnection.State.OFFLINE;}
    public String[] lines(){return new String[]{config,"SPUDZWARE services · "+connection.label(),microsoft,metadata,mods};}
    @Override public void close(){synchronized(this){if(closed)return;closed=true;}connection.close();worker.shutdownNow();AsyncCleanup.execute("startup catalog",catalog::close);}
}
