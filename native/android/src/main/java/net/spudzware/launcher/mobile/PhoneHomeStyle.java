package net.spudzware.launcher.mobile;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.lang.ref.SoftReference;

/** Phone presentation only. No runtime, account, download or installation state. */
final class PhoneHomeStyle {
    static final int WHITE=0xfffaf7ff, LILAC=0xffd1afff, MUTED=0xffc0b3d4;
    private static SoftReference<Bitmap> scene=new SoftReference<>(null);
    private static int dp(Context c,float n){return PhoneUi.dp(c,n);}
    private PhoneHomeStyle(){}

    private static synchronized Bitmap scene(Context c){
        Bitmap value=scene.get();
        if(value==null||value.isRecycled()){
            BitmapFactory.Options options=new BitmapFactory.Options();options.inScaled=false;
            value=BitmapFactory.decodeResource(c.getResources(),R.drawable.phone_home_grove,options);
            scene=new SoftReference<>(value);
        }
        return value;
    }
    static Drawable wallpaper(Context c,boolean home){return new Landscape(scene(c),home?0:1,dp(c,22));}
    static Drawable hero(Context c){return new Landscape(scene(c),2,dp(c,20));}
    static GradientDrawable glass(Context c,boolean prominent){
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            prominent?new int[]{0xe548316e,0xe8251b40}:new int[]{0xed241b38,0xee151120});
        d.setCornerRadius(dp(c,20));d.setStroke(dp(c,1),prominent?0xff9971cf:0xff514067);return d;
    }
    static LinearLayout card(LinearLayout parent){
        Context c=parent.getContext();LinearLayout box=new LinearLayout(c);box.setOrientation(1);
        box.setPadding(dp(c,14),dp(c,14),dp(c,14),dp(c,14));box.setBackground(glass(c,false));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,0,0,dp(c,12));parent.addView(box,p);return box;
    }
    static TextView label(LinearLayout parent,String text,int size,int color,boolean bold){
        TextView view=new TextView(parent.getContext());view.setText(text);view.setTextSize(size);view.setTextColor(color);
        view.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
        view.setIncludeFontPadding(false);view.setLineSpacing(dp(parent.getContext(),2),1);parent.addView(view);return view;
    }
    static void space(LinearLayout parent,int height){View gap=new View(parent.getContext());gap.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);parent.addView(gap,new LinearLayout.LayoutParams(1,dp(parent.getContext(),height)));}
    static void section(LinearLayout parent,String title){
        Context c=parent.getContext();LinearLayout row=new LinearLayout(c);row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams r=new LinearLayout.LayoutParams(-1,-2);r.setMargins(0,dp(c,15),0,dp(c,12));parent.addView(row,r);
        View mark=new View(c);GradientDrawable bar=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xffecc8ff,0xffa371f4});bar.setCornerRadius(dp(c,2));mark.setBackground(bar);
        row.addView(mark,new LinearLayout.LayoutParams(dp(c,3),dp(c,16)));
        TextView text=label(row,title,13,LILAC,true);text.setLetterSpacing(.10f);text.setPadding(dp(c,10),0,0,0);
    }
    static LinearLayout heading(LinearLayout parent,String title,String icon){
        Context c=parent.getContext();LinearLayout row=new LinearLayout(c);row.setGravity(Gravity.CENTER_VERTICAL);parent.addView(row,new LinearLayout.LayoutParams(-1,-2));
        row.addView(new Icon(c,icon,LILAC),new LinearLayout.LayoutParams(dp(c,20),dp(c,20)));
        TextView text=label(row,title,13,LILAC,true);text.setLetterSpacing(.08f);text.setPadding(dp(c,9),0,0,0);return row;
    }
    static Drawable control(Context c,boolean primary){
        GradientDrawable normal=buttonFill(c,primary,false),pressed=buttonFill(c,primary,true);
        StateListDrawable states=new StateListDrawable();states.addState(new int[]{android.R.attr.state_pressed},pressed);states.addState(new int[]{android.R.attr.state_focused},pressed);states.addState(new int[]{},normal);
        return new RippleDrawable(ColorStateList.valueOf(0x24eee0ff),states,null);
    }
    private static GradientDrawable buttonFill(Context c,boolean primary,boolean pressed){
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,primary
            ?new int[]{pressed?0xffae6ffa:0xffa162ee,pressed?0xff8747d4:0xff733bd0,0xff532590}
            :new int[]{pressed?0xff493763:0xff352943,pressed?0xff352947:0xff241c33});
        d.setCornerRadius(dp(c,13));d.setStroke(dp(c,1),primary?0xffc08cfb:0xff5b4676);return d;
    }
    static Button button(LinearLayout parent,String text,String icon,boolean primary,Runnable action){
        Button button=PhoneUi.button(parent,text,primary,action);Context c=parent.getContext();button.setBackground(control(c,primary));button.setBackgroundTintList(null);
        button.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{0xff8e819f,WHITE}));
        button.setStateListAnimator(null);button.setTextSize(14);button.setMinimumHeight(dp(c,50));button.setPadding(dp(c,8),dp(c,9),dp(c,8),dp(c,9));
        if(icon!=null){Glyph glyph=new Glyph(icon,primary?WHITE:LILAC,dp(c,18));button.setCompoundDrawablesRelativeWithIntrinsicBounds(glyph,null,null,null);button.setCompoundDrawablePadding(dp(c,5));}
        if(primary&&"PLAY".equals(text)&&icon!=null)button.addOnLayoutChangeListener((view,l,t,r,b,oldL,oldT,oldR,oldB)->{
            int group=(int)Math.ceil(button.getPaint().measureText(button.getText().toString()))+dp(c,18)+button.getCompoundDrawablePadding();
            int side=Math.max(dp(c,8),(button.getWidth()-group)/2);
            if(button.getPaddingStart()!=side||button.getPaddingEnd()!=side)button.setPaddingRelative(side,button.getPaddingTop(),side,button.getPaddingBottom());
        });
        return button;
    }
    static Button gear(Context c,Runnable action){
        Button gear=new Button(c);gear.setText("");gear.setContentDescription("Settings");gear.setBackground(control(c,false));gear.setBackgroundTintList(null);gear.setStateListAnimator(null);
        gear.setPadding(0,0,0,0);gear.setMinWidth(0);gear.setMinimumWidth(0);gear.setMinHeight(0);gear.setMinimumHeight(0);
        gear.setCompoundDrawablesRelativeWithIntrinsicBounds(new Glyph("settings",LILAC,dp(c,25)),null,null,null);
        // Center a single drawable without relying on a font/emoji gear glyph.
        gear.setGravity(Gravity.CENTER);gear.setPadding(dp(c,11),0,0,0);gear.setOnClickListener(v->action.run());return gear;
    }
    static TextView pill(LinearLayout parent,String state,boolean installed){
        Context c=parent.getContext();TextView text=label(parent,state,11,LILAC,true);text.setLetterSpacing(.07f);text.setGravity(Gravity.CENTER_VERTICAL);
        text.setPadding(dp(c,9),dp(c,5),dp(c,9),dp(c,5));GradientDrawable badge=new GradientDrawable();badge.setColor(0xa94c306e);badge.setCornerRadius(dp(c,20));badge.setStroke(dp(c,1),0xff75519d);text.setBackground(badge);
        if(installed){Glyph check=new Glyph("check",0xffe1c3ff,dp(c,13));text.setCompoundDrawablesRelativeWithIntrinsicBounds(check,null,null,null);text.setCompoundDrawablePadding(dp(c,5));}
        text.setLayoutParams(new LinearLayout.LayoutParams(-2,-2));return text;
    }
    static void navigation(LinearLayout root,String page,java.util.function.Consumer<String> navigate){
        Context c=root.getContext();LinearLayout nav=new LinearLayout(c);nav.setOrientation(0);nav.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable shell=glass(c,false);shell.setCornerRadius(dp(c,22));nav.setBackground(shell);nav.setPadding(dp(c,6),dp(c,4),dp(c,6),dp(c,4));
        LinearLayout.LayoutParams n=new LinearLayout.LayoutParams(-1,-2);n.setMargins(dp(c,6),dp(c,4),dp(c,6),dp(c,6));root.addView(nav,n);
        for(String name:new String[]{"Home","Instances","Mods","Host","Account"}){
            boolean active=page.equals(name)||name.equals("Mods")&&page.equals("Modpacks")||name.equals("Host")&&page.equals("Servers");
            LinearLayout tab=new LinearLayout(c);tab.setOrientation(1);tab.setGravity(Gravity.CENTER);tab.setMinimumHeight(dp(c,56));tab.setPadding(dp(c,1),dp(c,5),dp(c,1),dp(c,5));
            PhoneUi.NavIcon icon=new PhoneUi.NavIcon(c,name,active);icon.tint(active?WHITE:0xffc7bbd9);icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);tab.addView(icon,new LinearLayout.LayoutParams(dp(c,23),dp(c,23)));
            TextView label=label(tab,name.equals("Mods")?"Content":name,10,active?WHITE:0xffc7bbd9,false);label.setGravity(Gravity.CENTER);label.setPadding(0,dp(c,3),0,0);label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            GradientDrawable fill=new GradientDrawable(GradientDrawable.Orientation.TL_BR,active?new int[]{0xff503375,0xff35214f}:new int[]{0x00151120,0x00151120});fill.setCornerRadius(dp(c,17));if(active)fill.setStroke(dp(c,1),0xff74509d);
            tab.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22d8bdff),fill,null));tab.setFocusable(true);tab.setSelected(active);tab.setContentDescription("Open "+(name.equals("Mods")?"Content":name)+(active?", selected":""));tab.setOnClickListener(v->navigate.accept(name));nav.addView(tab,new LinearLayout.LayoutParams(0,-2,1));
        }
    }
    static void service(TextView view,String label,boolean connected){
        view.setText("SPUDZWARE services · "+label);view.setTextColor(MUTED);
        view.setCompoundDrawablesRelativeWithIntrinsicBounds(new Glyph(connected?"connected":"status",connected?0xff67e6a4:0xffbda9d7,dp(view.getContext(),17)),null,null,null);view.setCompoundDrawablePadding(dp(view.getContext(),8));
    }
    static final class Icon extends View {
        private final Glyph glyph;
        Icon(Context c,String name,int color){super(c);glyph=new Glyph(name,color,dp(c,22));setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onDraw(Canvas canvas){glyph.setBounds(0,0,getWidth(),getHeight());glyph.draw(canvas);}
    }
    private static final class Glyph extends Drawable {
        private final String name;private final int color,size;private final Paint p=new Paint(3);
        Glyph(String name,int color,int size){this.name=name;this.color=color;this.size=size;setBounds(0,0,size,size);}
        @Override public int getIntrinsicWidth(){return size;}@Override public int getIntrinsicHeight(){return size;}
        @Override public void draw(Canvas c){Rect r=getBounds();c.save();c.translate(r.left,r.top);c.scale(r.width()/24f,r.height()/24f);p.setColor(color);p.setStrokeWidth(1.8f);p.setStyle(Paint.Style.STROKE);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeCap(Paint.Cap.ROUND);Path path=new Path();
            switch(name){
                case "play":p.setStyle(Paint.Style.FILL);path.moveTo(6,3);path.lineTo(21,12);path.lineTo(6,21);path.close();c.drawPath(path,p);break;
                case "cube":path.moveTo(12,2);path.lineTo(22,7.5f);path.lineTo(22,17);path.lineTo(12,23);path.lineTo(2,17);path.lineTo(2,7.5f);path.close();path.moveTo(2,7.5f);path.lineTo(12,13);path.lineTo(22,7.5f);path.moveTo(12,13);path.lineTo(12,23);c.drawPath(path,p);break;
                case "layers":for(int y:new int[]{6,12,18}){path.moveTo(3,y);path.lineTo(12,y-5);path.lineTo(21,y);if(y==6){path.lineTo(12,y+5);path.close();}else{path.moveTo(3,y);path.lineTo(12,y+5);path.lineTo(21,y);}}c.drawPath(path,p);break;
                case "sliders":c.drawLine(2,6,22,6,p);c.drawLine(2,18,22,18,p);p.setStyle(Paint.Style.FILL);p.setColor(0xff22192f);c.drawCircle(8,6,3,p);c.drawCircle(16,18,3,p);p.setColor(color);p.setStyle(Paint.Style.STROKE);c.drawCircle(8,6,3,p);c.drawCircle(16,18,3,p);break;
                case "settings":for(int i=0;i<8;i++){c.save();c.rotate(i*45,12,12);c.drawLine(12,2,12,5,p);c.restore();}c.drawCircle(12,12,7.5f,p);c.drawCircle(12,12,3,p);break;
                case "caret":path.moveTo(5,9);path.lineTo(12,16);path.lineTo(19,9);c.drawPath(path,p);break;
                case "connected":c.drawCircle(12,12,10,p);path.moveTo(7,12);path.lineTo(10.5f,15.5f);path.lineTo(17,8);c.drawPath(path,p);break;
                case "check":path.moveTo(4,12);path.lineTo(9,17);path.lineTo(20,6);c.drawPath(path,p);break;
                default:c.drawCircle(12,12,9,p);c.drawLine(12,7,12,12,p);c.drawPoint(12,17,p);
            }c.restore();}
        @Override public void setAlpha(int alpha){p.setAlpha(alpha);}@Override public void setColorFilter(ColorFilter filter){p.setColorFilter(filter);}@Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    private static final class Landscape extends Drawable {
        private final Bitmap image;private final int mode;private final float radius;private final Paint p=new Paint(3);private final Path clip=new Path();
        Landscape(Bitmap image,int mode,float radius){this.image=image;this.mode=mode;this.radius=radius;}
        @Override public void draw(Canvas c){Rect b=getBounds();if(b.isEmpty())return;c.save();
            if(mode==2){clip.reset();clip.addRoundRect(new RectF(b),radius,radius,Path.Direction.CW);c.clipPath(clip);}
            if(image!=null){float scale=Math.max(b.width()/(float)image.getWidth(),b.height()/(float)image.getHeight());
                if(mode==2)scale=Math.max(b.width()/(float)image.getWidth(),b.height()/(image.getHeight()*.48f));
                float w=image.getWidth()*scale,h=image.getHeight()*scale;float top=mode!=2&&b.width()>b.height()*1.4f?b.top:b.bottom-h;RectF dest=new RectF(b.right-w,top,b.right,top+h);c.drawBitmap(image,null,dest,p);}
            int[] colors=mode==2?new int[]{0xee302046,0xc02a1a40,0x44271b3a}:mode==0?new int[]{0x25201636,0x400e0a1c,0xef09070f}:new int[]{0xe50d0918,0xf20b0814,0xfa09070f};
            p.setShader(new LinearGradient(mode==2?b.left:b.centerX(),b.top,mode==2?b.right:b.centerX(),mode==2?b.top:b.bottom,colors,null,Shader.TileMode.CLAMP));c.drawRect(b,p);p.setShader(null);
            if(mode==2){p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.5f);p.setColor(0xffa37acb);c.drawRoundRect(new RectF(b.left+.75f,b.top+.75f,b.right-.75f,b.bottom-.75f),radius,radius,p);p.setStyle(Paint.Style.FILL);}c.restore();}
        @Override public void setAlpha(int alpha){}@Override public void setColorFilter(ColorFilter f){}@Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
