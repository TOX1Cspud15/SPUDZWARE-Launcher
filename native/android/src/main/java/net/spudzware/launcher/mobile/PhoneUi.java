package net.spudzware.launcher.mobile;
import android.app.Activity;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import net.spudzware.nativecore.*;
import android.view.*;
import android.widget.*;

/** Native phone sizing, contrast and touch targets; no webview or desktop layout. */
public final class PhoneUi {
    public static final int BACK=DesignTokens.BACK,CARD=DesignTokens.SURFACE,MUTED=DesignTokens.MUTED,VIOLET=DesignTokens.VIOLET;
    public static int dp(Context c,float value){return Math.round(value*c.getResources().getDisplayMetrics().density);}
    public static GradientDrawable surface(int color,int radius,Context c){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,radius));d.setStroke(dp(c,1),DesignTokens.BORDER);return d;}
    public static TextView text(LinearLayout parent,String value,int size,int color){TextView view=new TextView(parent.getContext());view.setText(value);view.setTextSize(size);view.setTextColor(color);view.setLineSpacing(dp(parent.getContext(),3),1);view.setPadding(0,dp(parent.getContext(),5),0,dp(parent.getContext(),5));parent.addView(view);return view;}
    public static TextView heading(LinearLayout parent,String value){TextView view=text(parent,value,23,Color.WHITE);view.setTypeface(Typeface.create("sans-serif-medium",0));return view;}
    public static LinearLayout card(LinearLayout parent){Context c=parent.getContext();LinearLayout box=new LinearLayout(c);box.setOrientation(1);box.setPadding(dp(c,18),dp(c,16),dp(c,18),dp(c,16));box.setBackground(surface(CARD,22,c));box.setElevation(dp(c,2));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,dp(c,8),0,dp(c,8));parent.addView(box,p);return box;}
    public static Button button(LinearLayout parent,String label,boolean primary,Runnable action){Context c=parent.getContext();Button button=new Button(c);button.setText(label);button.setTextSize(15);button.setAllCaps(false);button.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{MUTED,DesignTokens.TEXT}));button.setTypeface(Typeface.create("sans-serif-medium",0));button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22d3bfff),surface(primary?DesignTokens.PRIMARY:DesignTokens.RAISED,12,c),null));button.setMinimumHeight(dp(c,52));button.setPadding(dp(c,14),dp(c,12),dp(c,14),dp(c,12));button.setMaxLines(3);button.setOnFocusChangeListener((v,focused)->{v.setElevation(dp(c,focused?6:0));v.setAlpha(v.isEnabled()?1f:.55f);});LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,dp(c,6),0,dp(c,6));parent.addView(button,p);button.setOnClickListener(v->action.run());button.setOnTouchListener((v,e)->{if(e.getActionMasked()==MotionEvent.ACTION_DOWN)v.animate().scaleX(.985f).scaleY(.985f).setDuration(100).start();else if(e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL)v.animate().scaleX(1).scaleY(1).setDuration(120).start();return false;});return button;}
    public static void actionRow(LinearLayout parent,String left,Runnable first,String right,Runnable second){LinearLayout row=new LinearLayout(parent.getContext());parent.addView(row,new LinearLayout.LayoutParams(-1,-2));for(int i=0;i<2;i++){LinearLayout cell=new LinearLayout(parent.getContext());cell.setOrientation(1);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(i==0?0:dp(parent.getContext(),4),0,i==0?dp(parent.getContext(),4):0,0);row.addView(cell,p);button(cell,i==0?left:right,false,i==0?first:second);}}
    public static EditText input(LinearLayout parent,String hint,String value,boolean number){Context c=parent.getContext();EditText input=new EditText(c);input.setTextColor(Color.WHITE);input.setHintTextColor(MUTED);input.setTextSize(16);input.setHint(hint);input.setText(value);input.setSingleLine(true);input.setInputType(number?android.text.InputType.TYPE_CLASS_NUMBER:android.text.InputType.TYPE_CLASS_TEXT);input.setBackground(surface(Color.rgb(15,12,23),12,c));input.setPadding(dp(c,14),dp(c,12),dp(c,14),dp(c,12));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(c,54));p.setMargins(0,dp(c,6),0,dp(c,6));parent.addView(input,p);return input;}
    public static LinearLayout form(Context context){LinearLayout form=new LinearLayout(context);form.setOrientation(1);form.setPadding(dp(context,18),dp(context,8),dp(context,18),dp(context,8));return form;}
    public static ScrollView scrolled(Context c,LinearLayout child){ScrollView scroll=new ScrollView(c);scroll.setFillViewport(false);scroll.addView(child);return scroll;}
    public static TextView badge(LinearLayout parent,String value){TextView label=text(parent,value,12,VIOLET);label.setTypeface(Typeface.create("sans-serif-medium",0));return label;}

    public static void fact(LinearLayout parent,String label,String value,boolean positive){
        Context c=parent.getContext();LinearLayout row=new LinearLayout(c);row.setGravity(Gravity.CENTER_VERTICAL);
        TextView name=new TextView(c);name.setText(label);name.setTextSize(13);name.setTextColor(MUTED);name.setPadding(0,dp(c,8),dp(c,12),dp(c,8));
        row.addView(name,new LinearLayout.LayoutParams(0,-2,1));TextView state=new TextView(c);state.setText(value);state.setTextSize(13);state.setTextColor(positive?DesignTokens.SUCCESS:DesignTokens.TEXT);state.setGravity(Gravity.END);row.addView(state);parent.addView(row);
    }
    public static void account(LinearLayout parent,MicrosoftAuth.Snapshot state,Runnable connect,Runnable disconnect){account(parent,state,connect,disconnect,connect);}
    public static void account(LinearLayout parent,MicrosoftAuth.Snapshot state,Runnable connect,Runnable disconnect,Runnable recheck){
        LinearLayout card=card(parent);badge(card,"MICROSOFT / MINECRAFT");heading(card,AccountPresentation.title(state));
        if(state.microsoftConnected)card.addView(new ContentArtwork.Avatar(parent.getContext(),state),new LinearLayout.LayoutParams(dp(parent.getContext(),64),dp(parent.getContext(),64)));
        text(card,AccountPresentation.detail(state),14,MUTED);
        if(state.status.equals("error")||state.status.equals("reauthentication")){
            text(card,AccountPresentation.technicalDetail(state),13,MUTED);
            button(card,"Retry saved Microsoft session",false,recheck);
        }
        if(state.username!=null){text(card,state.username,26,DesignTokens.TEXT);TextView uuid=text(card,"UUID  "+AccountPresentation.uuid(state.uuid),12,MUTED);uuid.setTextIsSelectable(true);}
        fact(card,"Microsoft",AccountPresentation.expired(state)?"Sign-in required":state.microsoftConnected?"Connected ✓":"Not connected",state.microsoftConnected&&!AccountPresentation.expired(state));
        fact(card,"Minecraft Services",state.microsoftConnected&&state.status.equals("connected")?"Connected ✓":"Checking / unavailable",state.microsoftConnected&&state.status.equals("connected"));
        fact(card,"Java ownership",state.javaOwned?"Owned ✓":state.problem.equals("not_owned")?"Not owned":"Not verified",state.javaOwned);
        if(state.ready()){badge(card,"ACCOUNT READY TO PLAY ✓");button(card,"Sign out of Microsoft",false,disconnect);}
        else if(state.microsoftConnected&&state.status.equals("connected")){button(card,"Check ownership again",true,recheck);button(card,"Get / learn about Minecraft",false,()->{try{parent.getContext().startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse("https://www.minecraft.net/")));}catch(Exception ignored){}});button(card,"Sign out of Microsoft",false,disconnect);}
        else if(!state.status.equals("waiting")&&!state.status.equals("requesting")&&!state.status.equals("authorizing")&&!state.status.equals("restoring"))button(card,"Connect Microsoft",true,connect);
        if(state.status.equals("authorizing")||state.status.equals("restoring")||state.status.equals("requesting")){ProgressBar progress=new ProgressBar(parent.getContext(),null,android.R.attr.progressBarStyleHorizontal);progress.setIndeterminate(true);progress.setIndeterminateTintList(ColorStateList.valueOf(VIOLET));card.addView(progress,new LinearLayout.LayoutParams(-1,dp(parent.getContext(),12)));}
    }
    public static final class NavIcon extends View {
        private final String name;private final boolean selected;private final Paint paint=new Paint(3);private Integer tint;
        public NavIcon(Context c,String name,boolean selected){super(c);this.name=name;this.selected=selected;setContentDescription(name);}
        public void tint(int color){tint=color;invalidate();}
        @Override protected void onDraw(Canvas c){super.onDraw(c);float scale=Math.min(getWidth(),getHeight())/24f;c.save();c.translate((getWidth()-24*scale)/2,(getHeight()-24*scale)/2);c.scale(scale,scale);paint.setColor(tint==null?(selected?VIOLET:MUTED):tint);paint.setStrokeWidth(1.7f);paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);Path p=new Path();
            if(name.equals("Home")){p.moveTo(3,11);p.lineTo(12,3);p.lineTo(21,11);p.moveTo(5,10);p.lineTo(5,21);p.lineTo(19,21);p.lineTo(19,10);p.moveTo(10,21);p.lineTo(10,15);p.lineTo(14,15);p.lineTo(14,21);c.drawPath(p,paint);}
            else if(name.equals("Account")){c.drawCircle(12,7,3.8f,paint);c.drawArc(4,13,20,25,180,180,false,paint);}
            else if(name.equals("Host")){c.drawRoundRect(3,3,21,11,2,2,paint);c.drawRoundRect(3,14,21,22,2,2,paint);c.drawCircle(7,7,1,paint);c.drawCircle(7,18,1,paint);c.drawLine(12,7,18,7,paint);c.drawLine(12,18,18,18,paint);}
            else if(name.equals("Servers")){c.drawCircle(12,12,9,paint);c.drawOval(8,3,16,21,paint);c.drawLine(3,12,21,12,paint);}
            else {c.drawRoundRect(3,3,10,10,1,1,paint);c.drawRoundRect(14,3,21,10,1,1,paint);c.drawRoundRect(3,14,10,21,1,1,paint);c.drawRoundRect(14,14,21,21,1,1,paint);}
            c.restore();}
    }
}
