package net.spudzware.nativecore.runtime;

import android.os.Handler;
import android.view.MotionEvent;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Pointer IDs own movement/look/menu presses independently; a placement tap never also attacks. */
public final class PhoneTouchGestures {
    private GameInput input;private Handler clock;private BooleanSupplier grabbed;
    private Supplier<PhoneTouchState.Snapshot> state;private Runnable redraw;
    private final float radius,slop;
    private int move=-1,look=-1,menu=-1,hotbar=-1,menuButton=0,heldMenuButton=0;
    public void menuButton(int button){menuButton=button==1?1:0;}
    private float mx,my,lx,ly,startX,startY,knobX,knobY;private int width,height;private boolean pointMining;
    private long began,leftBegan;private boolean dragged,leftDragged,leftMining,mining,world;
    private final boolean[] pulse=new boolean[2];
    private final Set<String> manual=new HashSet<>();
    private final Runnable releaseAttack=()->{pulse[0]=false;input.mouse(0,false);};
    private final Runnable releaseUse=()->{pulse[1]=false;input.mouse(1,false);};
    private final Runnable breakBlock=()->{
        PhoneTouchState.Snapshot s=state.get();
        if(manual.isEmpty()&&look>=0&&!dragged&&grabbed.getAsBoolean()&&s.fresh()&&s.world){if(s.pointInput){mining=pointMining=true;keepMining();}else if(s.target==1){mining=true;input.mouse(0,true);}}
    };
    private final Runnable leftBreak=()->{PhoneTouchState.Snapshot s=state.get();if(manual.isEmpty()&&move>=0&&!leftDragged&&grabbed.getAsBoolean()&&s.fresh()&&s.world&&s.pointInput){leftMining=true;keepLeftMining();}};
    private final Runnable leftHeartbeat=()->keepLeftMining();
    private void keepLeftMining(){if(move<0||!leftMining||!grabbed.getAsBoolean())return;PhoneTouchState.request(true,mx/Math.max(1,width),my/Math.max(1,height));clock.postDelayed(leftHeartbeat,100);}
    private void stopLeftMining(){clock.removeCallbacks(leftBreak);clock.removeCallbacks(leftHeartbeat);if(leftMining)PhoneTouchState.stopMining();leftMining=false;}
    public PhoneTouchGestures(GameInput input,Handler clock,BooleanSupplier grabbed,Supplier<PhoneTouchState.Snapshot> state,float radius,float slop,Runnable redraw){
        this.input=input;this.clock=clock;this.grabbed=grabbed;this.state=state;this.radius=radius;this.slop=slop;this.redraw=redraw;world=grabbed.getAsBoolean();
    }
    private final Runnable mineHeartbeat=()->keepMining();
    private void keepMining(){if(look<0||!pointMining||!grabbed.getAsBoolean())return;PhoneTouchState.request(true,lx/Math.max(1,width),ly/Math.max(1,height));clock.postDelayed(mineHeartbeat,100);}
    private void stopMining(){clock.removeCallbacks(mineHeartbeat);if(pointMining)PhoneTouchState.stopMining();pointMining=false;}
    public void manualAction(String action,boolean held){
        if(!held){manual.remove(action);return;}manual.add(action);
        clock.removeCallbacks(breakBlock);stopLeftMining();stopMining();if(mining)input.mouse(0,false);mining=false;dragged=true;
        clock.removeCallbacks(releaseAttack);clock.removeCallbacks(releaseUse);for(int b=0;b<2;b++){if(pulse[b])input.mouse(b,false);pulse[b]=false;}
    }
    public boolean moving(){return move>=0;}public float moveX(){return mx;}public float moveY(){return my;}public float knobX(){return knobX;}public float knobY(){return knobY;}
    public void pulse(int button){if(button<0||button>1)return;Runnable end=button==0?releaseAttack:releaseUse;clock.removeCallbacks(end);pulse[button]=true;input.mouse(button,true);clock.postDelayed(end,80);}
    public boolean event(MotionEvent e,int width,int height){
        this.width=width;this.height=height;boolean now=grabbed.getAsBoolean();if(now!=world){cancel();world=now;}
        int action=e.getActionMasked(),index=e.getActionIndex(),id=e.getPointerId(index);
        if(action==MotionEvent.ACTION_CANCEL){cancel();return true;}
        if(action==MotionEvent.ACTION_DOWN||action==MotionEvent.ACTION_POINTER_DOWN){
            float x=e.getX(index),y=e.getY(index);
            if(!world){if(menu<0){menu=id;heldMenuButton=menuButton;input.absolute(x,y);input.mouse(heldMenuButton,true);}return true;}
            int slot=state.get().hotbar(x,y,width,height);
            if(slot>=0){if(hotbar<0){hotbar=id;input.slot(slot);}return true;}
            if(x<width*.5f){if(move<0){move=id;mx=x;my=y;knobX=knobY=0;leftBegan=e.getEventTime();leftDragged=leftMining=false;clock.postDelayed(leftBreak,350);redraw.run();}}
            else if(look<0){look=id;lx=startX=x;ly=startY=y;began=e.getEventTime();dragged=!manual.isEmpty();mining=false;if(!dragged)clock.postDelayed(breakBlock,350);}
        }else if(action==MotionEvent.ACTION_MOVE){
            for(int n=0;n<e.getPointerCount();n++){
                int p=e.getPointerId(n);float x=e.getX(n),y=e.getY(n);
                if(p==menu){input.absolute(x,y);continue;}
                if(p==move){if(!leftDragged&&Math.hypot(x-mx,y-my)>slop){leftDragged=true;stopLeftMining();}float dx=(x-mx)/radius,dy=(y-my)/radius,length=(float)Math.hypot(dx,dy);if(length>1){dx/=length;dy/=length;}knobX=dx*radius;knobY=dy*radius;input.move(dx,dy);redraw.run();}
                if(p==look){if(!dragged&&Math.hypot(x-startX,y-startY)>slop){dragged=true;clock.removeCallbacks(breakBlock);if(mining){stopMining();input.mouse(0,false);mining=false;}}
                    if(dragged)input.cursor(x-lx,y-ly);lx=x;ly=y;}
            }
        }else if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_POINTER_UP){
            if(id==menu){input.absolute(e.getX(index),e.getY(index));input.mouse(heldMenuButton,false);menu=-1;}
            if(id==hotbar)hotbar=-1;
            if(id==move){boolean held=leftMining;stopLeftMining();input.move(0,0);if(manual.isEmpty()&&!leftDragged&&!held&&e.getEventTime()-leftBegan<350){PhoneTouchState.Snapshot s=state.get();if(s.fresh()&&s.world&&s.pointInput)PhoneTouchState.request(false,e.getX(index)/Math.max(1,width),e.getY(index)/Math.max(1,height));}move=-1;redraw.run();}
            if(id==look){clock.removeCallbacks(breakBlock);if(mining){stopMining();input.mouse(0,false);}
                else if(manual.isEmpty()&&!dragged&&e.getEventTime()-began<350){PhoneTouchState.Snapshot s=state.get();if(s.fresh()&&s.world&&s.pointInput)PhoneTouchState.request(false,e.getX(index)/Math.max(1,width),e.getY(index)/Math.max(1,height));else pulse(s.tapButton());}look=-1;mining=false;}
        }
        return true;
    }
    public void cancel(){
        stopLeftMining();stopMining();clock.removeCallbacks(breakBlock);clock.removeCallbacks(releaseAttack);clock.removeCallbacks(releaseUse);
        if(move>=0)input.move(0,0);if(mining||menu>=0||pulse[0])input.mouse(0,false);if(pulse[1]||menu>=0&&heldMenuButton==1)input.mouse(1,false);
        manual.clear();pulse[0]=pulse[1]=false;move=look=menu=hotbar=-1;mining=dragged=false;knobX=knobY=0;redraw.run();
    }
}
