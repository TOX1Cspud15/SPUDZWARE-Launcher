package net.spudzware.launcher.mobile;

final class PhoneDiscordPolicy {
    private int owner;private boolean game;private long until;
    synchronized void resumed(int token,boolean playing){owner=token;game=playing;until=Long.MAX_VALUE;}
    synchronized void paused(int token,long now){if(owner==token)until=now+1500;}
    synchronized void destroyed(int token,long now){if(owner==token&&until==Long.MAX_VALUE)until=now;}
    synchronized boolean visible(long now){return owner!=0&&now<until;}
    synchronized boolean playing(){return game;}
}
