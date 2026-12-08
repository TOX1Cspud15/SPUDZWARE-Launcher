package net.spudzware.launcher.quest;

import java.util.concurrent.Executor;

/** Display-only background lookup. Never use a result to authorize an action or launch. */
final class QuestMenuHint {
    interface Source { String read() throws Exception; }
    private Object catalog,official;
    private String selection="",snapshot;
    private long expires,generation;
    private boolean loaded,pending;
    String display(Object next,Object versions,String key,long now,Executor worker,Source source,Runnable changed) {
        Runnable request=null;String result;
        synchronized(this) {
            if(catalog!=next||official!=versions||!selection.equals(key)) {
                catalog=next;official=versions;selection=key;snapshot=null;loaded=pending=false;generation++;
            }
            if(!pending&&(!loaded||now>=expires)) {
                pending=true;long ticket=++generation,requested=System.nanoTime();
                request=()->{
                    String fresh=null;try{fresh=source.read();}catch(Exception unavailable){/* A failed hint cannot certify readiness. */}
                    synchronized(QuestMenuHint.this) {
                        if(ticket!=generation)return;
                        snapshot=fresh;loaded=true;pending=false;expires=now+Math.max(0,(System.nanoTime()-requested)/1000000)+5000;
                    }
                    changed.run();
                };
            }
            result=snapshot;
        }
        // In production this is the existing background executor, never Android's main thread.
        if(request!=null)try{worker.execute(request);}catch(java.util.concurrent.RejectedExecutionException closed) {
            synchronized(this){pending=false;snapshot=null;loaded=true;expires=now+5000;}
        }
        return result;
    }
}
