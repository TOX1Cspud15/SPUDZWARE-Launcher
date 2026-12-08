package net.spudzware.launcher.mobile;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import net.spudzware.nativecore.DesignTokens;

/** Original stepped valley, drawn from geometry; a quiet landscape behind the instance selector. */
public final class VoxelBackdrop extends Drawable {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private void blocks(Canvas c,float[] heights,int color,float base){
        paint.setColor(color);Path p=new Path();p.moveTo(0,base);float step=720f/(heights.length-1);
        for(int i=0;i<heights.length;i++){if(i>0)p.lineTo(i*step,heights[i-1]);p.lineTo(i*step,heights[i]);}p.lineTo(720,180);p.lineTo(0,180);p.close();c.drawPath(p,paint);
    }
    @Override public void draw(Canvas canvas){
        Rect bounds=getBounds();canvas.save();canvas.translate(bounds.left,bounds.top);canvas.scale(bounds.width()/720f,bounds.height()/180f);
        Path clip=new Path();clip.addRoundRect(new RectF(0,0,720,180),22,22,Path.Direction.CW);canvas.clipPath(clip);
        paint.setShader(new LinearGradient(0,0,720,180,0xff273443,0xff181821,Shader.TileMode.CLAMP));canvas.drawRect(0,0,720,180,paint);paint.setShader(null);
        blocks(canvas,new float[]{122,122,108,108,96,84,96,112,102,90,76,70,82,96,104,114,122},0xff414b60,180);
        blocks(canvas,new float[]{164,156,144,138,142,154,166,164,148,138,126,124,138,146,158,164,166},0xff354a49,180);
        paint.setColor(0xff44667a);Path water=new Path();water.moveTo(550,140);water.lineTo(566,140);water.lineTo(650,180);water.lineTo(596,180);water.close();canvas.drawPath(water,paint);
        for(int i=0;i<4;i++){int x=390+i*73,y=148-i%2*8;paint.setColor(0xff685c4f);canvas.drawRect(x+8,y-12,x+13,y+20,paint);paint.setColor(0xff455e51);canvas.drawRect(x,y-22,x+23,y-8,paint);canvas.drawRect(x+4,y-32,x+19,y-20,paint);}
        paint.setShader(new LinearGradient(0,0,720,0,new int[]{DesignTokens.SURFACE,0xef14141f,0x8814141f},new float[]{0,.45f,1},Shader.TileMode.CLAMP));canvas.drawRect(0,0,720,180,paint);paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2);paint.setColor(0xff665077);canvas.drawRoundRect(1,1,719,179,22,22,paint);paint.setStyle(Paint.Style.FILL);canvas.restore();
    }
    public void setAlpha(int alpha){}public void setColorFilter(ColorFilter filter){}public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
