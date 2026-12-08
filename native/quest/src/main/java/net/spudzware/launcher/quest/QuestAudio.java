package net.spudzware.launcher.quest;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.media.*;
import android.os.*;
import net.spudzware.nativecore.AudioPolicy;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Two asynchronously prepared ambient players, with focus-aware fades and small local UI sounds. */
public final class QuestAudio implements AutoCloseable {
    private static final long CROSSFADE_MS=6000;
    private final Context context;private final SharedPreferences prefs;
    private final Handler handler=new Handler(Looper.getMainLooper());private final AudioManager manager;
    private final AudioAttributes attributes=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    private final AudioFocusRequest focusRequest;private final SoundPool sounds;
    private final List<String> tracks=new ArrayList<>();private final int[] soundIds=new int[5];private final Set<Integer> loaded=new HashSet<>();
    private boolean audioFailed;private boolean resumed,xrFocused,focusHeld,focusBlocked,launching,closed,scheduled;
    private float envelope;private long crossfadeStart,pausedAt,lastTick,lastHover;private int nextIndex;
    private Slot current,next;private String status="Waiting for launcher focus";
    private static final class Slot{final MediaPlayer player;final int index;boolean prepared,finished;Slot(MediaPlayer player,int index){this.player=player;this.index=index;}}
    private final Runnable tick=this::update;
    public QuestAudio(Context context,SharedPreferences prefs){
        this.context=context;this.prefs=prefs;manager=(AudioManager)context.getSystemService(Context.AUDIO_SERVICE);
        focusRequest=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attributes).setWillPauseWhenDucked(true).setOnAudioFocusChangeListener(this::focusChanged,handler).build();
        sounds=new SoundPool.Builder().setMaxStreams(3).setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
        sounds.setOnLoadCompleteListener((pool,id,result)->{if(result==0&&!closed)loaded.add(id);});
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(context.getAssets().open("audio/playlist.txt"),StandardCharsets.UTF_8))){String line;while((line=reader.readLine())!=null){line=line.trim();if(!line.isEmpty()&&!line.startsWith("#")&&tracks.size()<32)tracks.add(AudioPolicy.track(line));}}
        catch(Exception error){status="Ambient audio unavailable";}
        String[] names={"hover","select","back","success","error"};
        for(int i=0;i<names.length;i++)try(AssetFileDescriptor asset=context.getAssets().openFd("audio/ui_"+names[i]+".wav")){soundIds[i]=sounds.load(asset,1);}catch(Exception ignored){}
    }
    public String status(){return status;}
    public void setResumed(boolean value){resumed=value;if(value)focusBlocked=false;reconcile(!value);}
    public void setXrFocused(boolean value){xrFocused=value;if(value)focusBlocked=false;reconcile(!value);}
    public void settingsChanged(){focusBlocked=false;audioFailed=false;reconcile(false);}
    /** Call after the real runtime preflight succeeds, before handing off to Minecraft. */
    public void setGameLaunching(boolean value){launching=value;if(!value)focusBlocked=false;reconcile(false);}
    /** Call when the real game process starts. No music continues behind Minecraft. */
    public void gameStarted(){launching=true;pause();abandon();status="Paused for Minecraft";}
    private boolean foreground(){return resumed&&xrFocused&&!launching;}
    private boolean wantsMusic(){return prefs.getBoolean("music",true)&&prefs.getInt("musicVolume",25)>0&&resumed&&xrFocused&&!launching;}
    private void reconcile(boolean immediate){
        if(closed)return;
        if(immediate){pause();abandon();status="Paused outside launcher";return;}
        if(foreground()&&!focusHeld&&!focusBlocked&&(wantsMusic()||prefs.getInt("uiSoundVolume",20)>0)){
            focusHeld=manager.requestAudioFocus(focusRequest)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            if(!focusHeld){focusBlocked=true;status="Waiting for audio focus";}
        }
        if(wantsMusic()&&focusHeld){
            if(current==null&&!tracks.isEmpty())current=load(nextIndex++%tracks.size());
            if(pausedAt!=0){if(crossfadeStart!=0)crossfadeStart+=SystemClock.uptimeMillis()-pausedAt;pausedAt=0;}
            start(current);start(next);status=tracks.isEmpty()?"Ambient audio unavailable":"SPUDZWARE ambient · original audio";
        }
        schedule();
    }
    private Slot load(int index){
        MediaPlayer player=new MediaPlayer();Slot slot=new Slot(player,index);
        try(AssetFileDescriptor asset=context.getAssets().openFd(tracks.get(index))){
            player.setAudioAttributes(attributes);player.setDataSource(asset.getFileDescriptor(),asset.getStartOffset(),asset.getLength());player.setVolume(0,0);
            player.setOnPreparedListener(value->{if(closed){release(slot);return;}slot.prepared=true;if(slot==next)crossfadeStart=SystemClock.uptimeMillis();if(wantsMusic()&&focusHeld)start(slot);schedule();});
            player.setOnCompletionListener(value->{slot.finished=true;schedule();});
            player.setOnErrorListener((value,what,extra)->{slot.finished=true;status="Ambient track unavailable";audioFailed=true;schedule();return true;});
            player.prepareAsync();return slot;
        }catch(Exception error){player.release();status="Ambient track unavailable";audioFailed=true;return null;}
    }
    private void start(Slot slot){if(slot!=null&&slot.prepared&&!slot.finished)try{if(!slot.player.isPlaying())slot.player.start();}catch(IllegalStateException ignored){slot.finished=true;}}
    private void gain(Slot slot,float value){if(slot!=null&&slot.prepared&&!slot.finished)try{slot.player.setVolume(value,value);}catch(IllegalStateException ignored){slot.finished=true;}}
    private void schedule(){if(!closed&&!scheduled){scheduled=true;handler.postDelayed(tick,50);}}
    private void update(){
        scheduled=false;if(closed)return;long now=SystemClock.uptimeMillis();float seconds=lastTick==0?.05f:Math.min(.15f,(now-lastTick)/1000f);lastTick=now;
        boolean allowed=!audioFailed&&wantsMusic()&&AudioPolicy.audible(prefs.getBoolean("music",true),resumed,xrFocused,focusHeld,launching);
        float target=allowed?AudioPolicy.volume(prefs.getInt("musicVolume",25))*.65f:0;
        envelope+=(target-envelope)*(1-(float)Math.exp(-seconds/(target>envelope?1.0f:.22f)));
        if(allowed&&current!=null&&current.prepared&&!current.finished&&next==null&&tracks.size()>0)try{
            if(current.player.getDuration()-current.player.getCurrentPosition()<=CROSSFADE_MS)next=load(nextIndex++%tracks.size());
        }catch(IllegalStateException ignored){current.finished=true;}
        float mix=next!=null&&next.prepared&&crossfadeStart!=0?Math.min(1,(now-crossfadeStart)/(float)CROSSFADE_MS):0;
        // Constant sum avoids a volume jump; different arrangements overlap quietly.
        gain(current,envelope*(1-mix));gain(next,envelope*mix);
        if(current!=null&&current.finished&&next==null&&allowed&&!tracks.isEmpty())next=load(nextIndex++%tracks.size());
        if(next!=null&&next.prepared&&(mix>=1||current==null||current.finished)){release(current);current=next;next=null;crossfadeStart=0;}
        if(!allowed&&envelope<.001f){pause();if(!foreground()||prefs.getInt("uiSoundVolume",20)<=0)abandon();status=launching?"Paused for Minecraft":!prefs.getBoolean("music",true)?"Music off":prefs.getInt("musicVolume",25)<=0?"Music muted":"Music paused";return;}
        if(allowed||envelope>.001f||next!=null)schedule();
    }
    private void focusChanged(int value){
        if(closed)return;
        if(value==AudioManager.AUDIOFOCUS_GAIN){focusHeld=true;focusBlocked=false;reconcile(false);}
        else {focusHeld=false;focusBlocked=value==AudioManager.AUDIOFOCUS_LOSS;pause();status="Paused for another audio source";}
    }
    private void pause(){handler.removeCallbacks(tick);scheduled=false;envelope=0;lastTick=0;if(pausedAt==0)pausedAt=SystemClock.uptimeMillis();for(Slot slot:new Slot[]{current,next})if(slot!=null&&slot.prepared&&!slot.finished)try{slot.player.setVolume(0,0);if(slot.player.isPlaying())slot.player.pause();}catch(IllegalStateException ignored){}sounds.autoPause();}
    private void abandon(){manager.abandonAudioFocusRequest(focusRequest);focusHeld=false;}
    public void feedback(int kind){
        if(closed||!foreground()||!focusHeld||kind<0||kind>=soundIds.length)return;
        long now=SystemClock.uptimeMillis();if(kind==0){if(now-lastHover<240)return;lastHover=now;}
        int id=soundIds[kind];float volume=AudioPolicy.volume(prefs.getInt("uiSoundVolume",20));
        if(volume>0&&loaded.contains(id))sounds.play(id,volume,volume,1,0,1);
    }
    private void release(Slot slot){if(slot!=null)try{slot.player.release();}catch(Exception ignored){}}
    @Override public void close(){if(closed)return;pause();abandon();closed=true;release(current);release(next);current=null;next=null;sounds.release();handler.removeCallbacksAndMessages(null);}
}
