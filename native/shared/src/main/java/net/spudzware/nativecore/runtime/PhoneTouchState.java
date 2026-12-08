package net.spudzware.nativecore.runtime;

import android.os.SystemClock;

/** Numeric input context only, sent by the game's event-poll thread over the existing JVM/ART bridge. */
public final class PhoneTouchState {
    public static final int BRIDGE_ACTION=2010;
    public static final class Snapshot {
        public final boolean world,blockInHand,hideHud,pointInput;
        public final int target,guiWidth,guiHeight;
        final long time;
        Snapshot(boolean world,int target,boolean block,int width,int height,boolean hide,long time){this(world,target,block,width,height,hide,false,time);}
        Snapshot(boolean world,int target,boolean block,int width,int height,boolean hide,boolean point,long time){this.world=world;this.target=target;blockInHand=block;guiWidth=width;guiHeight=height;hideHud=hide;pointInput=point;this.time=time;}
        public boolean fresh(){return SystemClock.uptimeMillis()-time<250;}
        public int hotbar(float x,float y,int width,int height){
            if(!fresh()||!world||hideHud||width<=0||height<=0||guiWidth<182||guiHeight<22)return -1;
            float gx=x*guiWidth/width,gy=y*guiHeight/height,left=guiWidth/2-90;
            return gy>=guiHeight-22&&gy<guiHeight&&gx>=left&&gx<left+180?(int)((gx-left)/20):-1;
        }
        /** ENTITY wins even with a block selected. Unknown is deliberately not guessed. */
        public int tapButton(){if(!fresh()||!world||target<0)return -1;return target==1&&blockInHand?1:0;}
    }
    private static volatile Snapshot latest=empty();
    private PhoneTouchState(){}
    private static Snapshot empty(){return new Snapshot(false,-1,false,0,0,false,-1000);}
    public static Snapshot snapshot(){return latest;}
    private static String pending="",hold="";private static long heldAt;
    public static synchronized void clear(){latest=empty();pending=hold="";}
    public static synchronized void request(boolean mining,float x,float y){
        if(!Float.isFinite(x)||!Float.isFinite(y))return;
        String command=(mining?"hold,":"tap,")+Math.max(0,Math.min(1,x))+","+Math.max(0,Math.min(1,y));
        if(mining){hold=command;heldAt=SystemClock.uptimeMillis();}else pending=command;
    }
    public static synchronized void stopMining(){if(!hold.isEmpty()){hold="";pending="stop";}}
    public static synchronized String command(){
        if(!pending.isEmpty()){String value=pending;pending="";return value;}
        if(!hold.isEmpty()&&SystemClock.uptimeMillis()-heldAt<250)return hold;
        if(!hold.isEmpty()){hold="";return "stop";}return "";
    }
    public static void accept(String packet){
        if(packet==null||packet.length()>100)return;
        try{String[] p=packet.split(",",-1);if((p.length!=7&&p.length!=8)||!"1".equals(p[0]))return;
            int world=Integer.parseInt(p[1]),target=Integer.parseInt(p[2]),block=Integer.parseInt(p[3]),w=Integer.parseInt(p[4]),h=Integer.parseInt(p[5]),hide=Integer.parseInt(p[6]);
            if(world<0||world>1||target< -1||target>2||block<0||block>1||hide<0||hide>1||w<1||h<1||w>16384||h>16384)return;
            latest=new Snapshot(world==1,target,block==1,w,h,hide==1,p.length==8&&"1".equals(p[7]),SystemClock.uptimeMillis());
        }catch(NumberFormatException ignored){/* Preserve last bounded context; it expires promptly. */}
    }
}
