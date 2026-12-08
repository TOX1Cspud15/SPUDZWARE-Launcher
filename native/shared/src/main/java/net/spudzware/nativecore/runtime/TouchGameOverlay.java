package net.spudzware.nativecore.runtime;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;
import org.lwjgl.glfw.CallbackBridge;

/** Transparent phone HUD. The empty space passes touches directly into the Minecraft input bridge. */
public final class TouchGameOverlay extends FrameLayout {
    private final GameInput input;private final Handler clock=new Handler(Looper.getMainLooper());
    private final PhoneTouchGestures gestures;private JSONArray layout;
    private final Map<String,Button> controls=new HashMap<>();
    private final boolean practice;private boolean world,sneak,sprint;private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Runnable modeWatch=new Runnable(){public void run(){if(isShown())mode();clock.postDelayed(this,100);}};
    // Keep the original constructor signature; Pause deliberately never invokes launcherStop.
    public TouchGameOverlay(Context context,GameInput input,Runnable launcherStop){
        this(context, input, false, null);
    }

    public static TouchGameOverlay practice(Context context, JSONArray layout, GameInput.Events events) {
        return new TouchGameOverlay(context, new GameInput(events), true, layout);
    }

    private TouchGameOverlay(Context context, GameInput input, boolean practice, JSONArray preview) {
        super(context);this.input=input;this.practice=practice;setClipChildren(true);setWillNotDraw(false);setMotionEventSplittingEnabled(true);
        gestures=new PhoneTouchGestures(input,clock,this::inWorld,this::inputSnapshot,dp(62),ViewConfiguration.get(context).getScaledTouchSlop(),this::invalidate);
        if (practice) layout = preview;
        else try{layout=TouchLayout.load(context.getSharedPreferences("controls",0).getString("layout",null),getResources().getDisplayMetrics().density);}
        catch(Exception error){try{layout=TouchLayout.load(null,1);}catch(Exception ignored){layout=new JSONArray();}}
        world=inWorld();
    }
    private boolean inWorld() { return practice || CallbackBridge.grabbing; }
    private static final PhoneTouchState.Snapshot PRACTICE_INPUT =
        new PhoneTouchState.Snapshot(false, -1, false, 0, 0, false, -1000);
    private PhoneTouchState.Snapshot inputSnapshot() {
        return practice ? PRACTICE_INPUT : PhoneTouchState.snapshot();
    }
    private int dp(float value){return Math.round(value*getResources().getDisplayMetrics().density);}
    @Override protected void onSizeChanged(int w,int h,int ow,int oh){super.onSizeChanged(w,h,ow,oh);post(this::build);}
    private void build(){
        if(getWidth()==0||getHeight()==0)return;reset();removeAllViews();controls.clear();
        // A real background touch target lets Android split a moving thumb and a second button press.
        View pad=new View(getContext());pad.setContentDescription("Touch to look, tap to interact, hold to mine");pad.setOnTouchListener((v,e)->{mode();return gestures.event(e,getWidth(),getHeight());});addView(pad,new FrameLayout.LayoutParams(-1,-1));
        for(int n=0;n<layout.length();n++){
            JSONObject row=layout.optJSONObject(n);if(row==null)continue;String name=row.optString("name");
            // Movement floats wherever a left-side gesture starts; Minecraft's actual nine slots are tappable.
            if(name.equals("Move")||name.equals("Hotbar"))continue;
            Button b=new Button(getContext());b.setText(name.equals("Use")?"Place":name);b.setAllCaps(false);b.setTextSize(12);b.setSingleLine(true);b.setPadding(dp(2),0,dp(2),0);b.setTextColor(Color.WHITE);b.setContentDescription(name);
            GradientDrawable bg=new GradientDrawable();bg.setColor(0x30202028);bg.setStroke(dp(1),0xaaffffff);bg.setCornerRadius(dp(12));b.setBackground(bg);b.setAlpha((float)row.optDouble("opacity",.75));b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(0);b.setMinimumHeight(0);
            int size=Math.min(dp((float)row.optDouble("size",52)),Math.min(getWidth(),getHeight()));FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(size,size);
            p.leftMargin=Math.max(0,Math.min(getWidth()-size,Math.round((float)row.optDouble("x")*getWidth())));p.topMargin=Math.max(0,Math.min(getHeight()-size,Math.round((float)row.optDouble("y")*getHeight())));
            addView(b,p);controls.put(name,b);
            switch(name){
                case "Pause":b.setOnClickListener(v->{reset();input.tap(256);});break;
                case "Inventory":b.setOnClickListener(v->{reset();input.tap(69);});break;
                case "Sneak":b.setOnClickListener(v->{sneak=!sneak;input.key(340,sneak);toggle(b,sneak);});break;
                case "Sprint":b.setOnClickListener(v->{sprint=!sprint;input.key(341,sprint);toggle(b,sprint);});break;
                case "Chat":b.setOnClickListener(v->{
                    reset();
                    if(!practice)org.libsdl.app.SDLActivity.preparePhoneChat();
                    input.tap(84);
                });break;
                default:b.setOnTouchListener(new View.OnTouchListener(){
                    int pointer=-1;float x,y,startX,startY;boolean looking;
                    public boolean onTouch(View v,MotionEvent e){
                        int a=e.getActionMasked();boolean mouse=name.equals("Attack")||name.equals("Use");
                        if(a==MotionEvent.ACTION_DOWN){pointer=e.getPointerId(0);x=startX=e.getX();y=startY=e.getY();looking=false;if(mouse)gestures.manualAction(name,true);input.action(name,true);}
                        if(a==MotionEvent.ACTION_MOVE&&pointer>=0&&inWorld()){int n=e.findPointerIndex(pointer);if(n>=0){float nx=e.getX(n),ny=e.getY(n);if(!looking&&Math.hypot(nx-startX,ny-startY)>ViewConfiguration.get(getContext()).getScaledTouchSlop())looking=true;if(looking)input.cursor(nx-x,ny-y);x=nx;y=ny;}}
                        if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL||a==MotionEvent.ACTION_POINTER_UP&&e.getPointerId(e.getActionIndex())==pointer){if(mouse)gestures.manualAction(name,false);input.action(name,false);pointer=-1;looking=false;}return true;
                    }
                });
            }
        }
        menuButton("split","Place one: OFF",dp(8),getHeight()-dp(54),-2);
        Button split=controls.get("Menu split");split.setOnTouchListener(null);split.setOnClickListener(v->{boolean enabled=!split.isSelected();split.setSelected(enabled);split.setText(enabled?"Place one: ON":"Place one: OFF");gestures.menuButton(enabled?1:0);});
        Button keyboard=new Button(getContext());keyboard.setText("Keyboard");keyboard.setAllCaps(false);keyboard.setTextSize(12);keyboard.setFocusable(false);keyboard.setOnClickListener(v->org.libsdl.app.SDLActivity.reopenPhoneKeyboard());LayoutParams kp=new LayoutParams(dp(100),dp(44));kp.gravity=Gravity.TOP|Gravity.RIGHT;kp.topMargin=dp(6);kp.rightMargin=dp(6);addView(keyboard,kp);controls.put("Menu keyboard",keyboard);
        menuButton("quick","Quick move",dp(104),getHeight()-dp(54),340);
        mode(true);
    }
    private void toggle(Button b,boolean value){b.setSelected(value);b.setTextColor(value?0xffb9ffae:Color.WHITE);b.setContentDescription(b.getText()+(value?" on":" off"));}
    private void mode(){mode(false);}
    private void mode(boolean force){boolean now=inWorld();if(!force&&now==world)return;reset();world=now;for(Map.Entry<String,Button> e:controls.entrySet()){String key=e.getKey();boolean menu=key.startsWith("Menu ");e.getValue().setVisibility(menu?!world?VISIBLE:GONE:world||key.equals("Pause")?VISIBLE:GONE);}}
    private void menuButton(String name,String label,int left,int top,int key){Button b=new Button(getContext());b.setFocusable(false);b.setText(label);b.setTextSize(12);b.setAllCaps(false);b.setContentDescription(label);b.setAlpha(.85f);LayoutParams p=new LayoutParams(dp(88),dp(44));p.leftMargin=left;p.topMargin=top;addView(b,p);controls.put("Menu "+name,b);b.setOnTouchListener((v,e)->{int a=e.getActionMasked();if(a==MotionEvent.ACTION_DOWN){if(key==-2)input.mouse(1,true);else input.key(key,true);}if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL){if(key==-2)input.mouse(1,false);else input.key(key,false);}return true;});}
    public void reset(){
        if(gestures!=null){gestures.cancel();gestures.menuButton(0);}Button split=controls.get("Menu split");if(split!=null){split.setSelected(false);split.setText("Place one: OFF");}if(input!=null){if(sneak)input.key(340,false);if(sprint)input.key(341,false);for(String action:new String[]{"Jump","Attack","Use"})input.action(action,false);}
        if(input!=null){input.key(340,false);input.mouse(1,false);}sneak=sprint=false;for(String key:new String[]{"Sneak","Sprint"}){Button b=controls.get(key);if(b!=null)toggle(b,false);}
    }
    @Override public boolean onTouchEvent(MotionEvent e){mode();return gestures.event(e,getWidth(),getHeight());}
    @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);if(gestures.moving()){paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(2));paint.setColor(0x88ffffff);canvas.drawCircle(gestures.moveX(),gestures.moveY(),dp(62),paint);paint.setStyle(Paint.Style.FILL);paint.setColor(0x55ffffff);canvas.drawCircle(gestures.moveX()+gestures.knobX(),gestures.moveY()+gestures.knobY(),dp(23),paint);}}
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();clock.removeCallbacks(modeWatch);clock.post(modeWatch);}
    @Override protected void onDetachedFromWindow(){reset();clock.removeCallbacksAndMessages(null);super.onDetachedFromWindow();}
    @Override protected void onVisibilityChanged(View changed,int visibility){super.onVisibilityChanged(changed,visibility);if(visibility!=VISIBLE&&gestures!=null)reset();}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(!focus)reset();}
}
