package net.spudzware.launcher.mobile;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.Gravity;
import android.widget.*;
import java.util.concurrent.*;

/** Launcher-only presentation. Account readiness still belongs to MicrosoftAuth. */
final class PhoneStartupScreen extends ScrollView implements AutoCloseable {
    private final ImageView mark;
    private final TextView status;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService decoder=Executors.newSingleThreadExecutor();
    private Drawable animation;
    private boolean closed,foreground;

    PhoneStartupScreen(Context c,Runnable account){
        super(c);setTag("phone-account-startup");setFillViewport(true);
        setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff191127,PhoneUi.BACK,0xff100d1c}));
        LinearLayout body=new LinearLayout(c);body.setOrientation(1);body.setGravity(Gravity.CENTER);
        body.setPadding(PhoneUi.dp(c,24),PhoneUi.dp(c,24),PhoneUi.dp(c,24),PhoneUi.dp(c,24));addView(body);
        mark=PhoneBranding.logo(c);mark.setTag("startup-logo");
        body.addView(mark,new LinearLayout.LayoutParams(PhoneUi.dp(c,156),PhoneUi.dp(c,156)));
        TextView name=PhoneUi.text(body,"SPUDZWARE",27,0xfff7f3ff);name.setTypeface(Typeface.create("sans-serif-medium",0));name.setGravity(Gravity.CENTER);name.setLetterSpacing(.08f);
        TextView tagline=PhoneUi.text(body,"PLAY · CONNECT · CREATE",11,PhoneUi.VIOLET);tagline.setGravity(Gravity.CENTER);tagline.setLetterSpacing(.12f);
        status=PhoneUi.text(body,"Restoring your Minecraft account…",15,PhoneUi.MUTED);status.setGravity(Gravity.CENTER);status.setMinHeight(PhoneUi.dp(c,64));status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        Button escape=PhoneUi.button(body,"Open Account",false,account);escape.setTag("startup-open-account");escape.setVisibility(GONE);
        // A slow/offline restore never traps navigation or grants permission to play.
        ui.postDelayed(()->{if(!closed)escape.setVisibility(VISIBLE);},15000);
        if(Build.VERSION.SDK_INT>=28&&android.animation.ValueAnimator.areAnimatorsEnabled()){
            Context app=c.getApplicationContext();decoder.execute(()->{
                Drawable decoded=null;try{decoded=Api28.decode(app);}catch(Exception|LinkageError ignored){}
                Drawable ready=decoded;ui.post(()->{if(closed)return;if(ready!=null){animation=ready;mark.setImageDrawable(ready);updateAnimation();}});
            });
        }
    }
    void stage(String state){status.setText("authorizing".equals(state)?"Checking your saved Minecraft account…":"Restoring your Minecraft account…");}
    void foreground(boolean value){foreground=value;updateAnimation();}
    private void updateAnimation(){if(animation!=null&&Build.VERSION.SDK_INT>=28)Api28.running(animation,!closed&&foreground&&isAttachedToWindow());}
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();updateAnimation();}
    @Override protected void onDetachedFromWindow(){if(animation!=null&&Build.VERSION.SDK_INT>=28)Api28.running(animation,false);super.onDetachedFromWindow();}
    @Override public void close(){closed=true;updateAnimation();ui.removeCallbacksAndMessages(null);decoder.shutdownNow();mark.setImageDrawable(null);animation=null;}
    @android.annotation.TargetApi(28) private static final class Api28 {
        static Drawable decode(Context c)throws java.io.IOException {
            return android.graphics.ImageDecoder.decodeDrawable(android.graphics.ImageDecoder.createSource(c.getAssets(),"launcher/startup-logo.webp"));
        }
        static void running(Drawable d,boolean active){if(d instanceof android.graphics.drawable.AnimatedImageDrawable){android.graphics.drawable.AnimatedImageDrawable a=(android.graphics.drawable.AnimatedImageDrawable)d;a.setRepeatCount(-1);if(active)a.start();else a.stop();}}
    }
}
