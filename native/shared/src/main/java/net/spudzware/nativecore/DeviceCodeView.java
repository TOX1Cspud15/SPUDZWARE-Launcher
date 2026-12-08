package net.spudzware.nativecore;
import android.content.*;import android.graphics.Color;import android.os.*;import android.widget.*;
public final class DeviceCodeView extends LinearLayout {
    private final TextView uri,code,status,countdown;private MicrosoftAuth.Snapshot current;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable tick=new Runnable(){public void run(){time();handler.postDelayed(this,1000);}};
    public DeviceCodeView(Context context,MicrosoftAuth auth){super(context);setOrientation(VERTICAL);setPadding(24,24,24,24);label("MICROSOFT SIGN-IN",22);label("On your phone or computer open:",16);uri=label("",18);code=label("",36);code.setTextIsSelectable(true);uri.setTextIsSelectable(true);status=label("",16);countdown=label("",16);
        Button copy=new Button(context);copy.setText("Copy code");addView(copy);copy.setOnClickListener(v->{if(current!=null&&current.userCode!=null)((ClipboardManager)context.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Microsoft code",current.userCode));});
        Button open=new Button(context);open.setText("Open Microsoft page");addView(open);open.setOnClickListener(v->{if(current!=null&&current.verificationUri!=null)try{context.startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(current.verificationUriComplete==null?current.verificationUri:current.verificationUriComplete)));}catch(Exception error){Toast.makeText(context,"Open the displayed address on another device.",1).show();}});
        Button cancel=new Button(context);cancel.setText("Cancel");addView(cancel);cancel.setOnClickListener(v->auth.cancel());}
    private TextView label(String text,int size){TextView view=new TextView(getContext());view.setText(text);view.setTextColor(Color.WHITE);view.setTextSize(size);view.setPadding(0,8,0,8);addView(view);return view;}
    public void show(MicrosoftAuth.Snapshot state){current=state;uri.setText(state.verificationUri==null?"":state.verificationUri);code.setText(state.userCode==null?"":state.userCode);status.setText(state.message);time();}
    private void time(){if(current!=null&&current.expiresAt>0){long seconds=Math.max(0,(current.expiresAt-System.currentTimeMillis()+999)/1000);countdown.setText(String.format(java.util.Locale.ROOT,"Expires in: %02d:%02d",seconds/60,seconds%60));}else countdown.setText("");}
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();handler.post(tick);}
    @Override protected void onDetachedFromWindow(){handler.removeCallbacks(tick);super.onDetachedFromWindow();}
}
