package net.spudzware.launcher.quest;

/** A resume/focus/surface callback is never evidence that Minecraft has exited. */
final class QuestRuntimeOwnership {
    private volatile boolean blocked=true;
    private boolean requested,observed;
    private long requestedAt;
    synchronized void requested(long now){requested=true;observed=false;requestedAt=now;blocked=true;}
    synchronized void rejected(){requested=false;observed=false;blocked=false;}
    synchronized long requestedAt(){return requestedAt;}
    synchronized String reconcile(boolean processAlive,boolean matchingRunEnded){
        if(processAlive&&!matchingRunEnded){observed=true;blocked=true;return "MINECRAFT_PROCESS_ALIVE";}
        if(requested&&!observed&&!matchingRunEnded){blocked=true;return "HANDOFF_PENDING_NO_EXIT_EVIDENCE";}
        String reason=matchingRunEnded?"PROVEN_TERMINAL_OR_USER_EXIT":observed?"MINECRAFT_PROCESS_ENDED":"NO_RUNTIME_SESSION";
        requested=false;observed=false;blocked=false;return reason;
    }
    boolean blocksHome(){return blocked;}
}
