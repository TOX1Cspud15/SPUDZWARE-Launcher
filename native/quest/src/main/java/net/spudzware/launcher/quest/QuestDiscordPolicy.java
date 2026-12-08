package net.spudzware.launcher.quest;
/** Keep presence through the existing launcher-to-game activity transition. */
final class QuestDiscordPolicy {
    static final long HANDOFF_GRACE_MS=5000;
    private int owner;private boolean playing;private long visibleUntil;
    synchronized void resumed(int token,boolean game){owner=token;playing=game;visibleUntil=Long.MAX_VALUE;}
    synchronized void paused(int token,long now){if(token==owner)visibleUntil=now+HANDOFF_GRACE_MS;}
    synchronized boolean visible(long now){return owner!=0&&now<visibleUntil;}
    synchronized boolean playing(){return playing;}
}
