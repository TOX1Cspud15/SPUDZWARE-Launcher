package net.spudzware.launcher.quest;

import android.graphics.*;

/** Canvas artwork for the main launcher only. No lifecycle, native, input or game calls. */
final class QuestLauncherVisuals {
    private static Bitmap landscape;
    private QuestLauncherVisuals() {}

    static boolean applies(String page, boolean starting) {
        if (starting) return false;
        return "Launcher Appearance".equals(page) || "Home".equals(page) || "Instances".equals(page) || "Account".equals(page)
            || "Microsoft".equals(page) || "VR Settings".equals(page) || "Minecraft Memory".equals(page)
            || "Mod Manager".equals(page) || "Modpacks".equals(page) || "Installed Mods".equals(page);
    }

    static void card(Canvas c, Paint p, float x, float y, float w, float h, boolean home) {
        p.setStyle(Paint.Style.FILL);
        // Cosmetic glass only; the VR environment remains transparent outside the original footprint.
        p.setShader(new LinearGradient(x,y,x+w,y+h,
            new int[]{Color.argb(220,25,27,43),Color.argb(216,12,15,26)},null,Shader.TileMode.CLAMP));
        c.drawRoundRect(x,y,x+w,y+h,26,26,p);
        p.setShader(null);
        if (home && x==58 && y==308) {
            int save=c.save(); Path clip=new Path();clip.addRoundRect(new RectF(x,y,x+w,y+h),26,26,Path.Direction.CW);c.clipPath(clip);
            p.setAlpha(185);c.drawBitmap(landscape(),null,new RectF(x,y,x+w,y+h),p);p.setAlpha(255);
            p.setShader(new LinearGradient(x,y,x+w,y,new int[]{0xf20e1423,0xd9101728,0xa6121828},new float[]{0,.58f,1},Shader.TileMode.CLAMP));
            c.drawRect(x,y,x+w,y+h,p);p.setShader(null);c.restoreToCount(save);
        }
        p.setColor(Color.argb(125,112,117,158));p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);
        c.drawRoundRect(x+1,y+1,x+w-1,y+h-1,25,25,p);
        p.setColor(0x3357d7bb);p.setStrokeWidth(1);
        c.drawLine(x+28,y+2,x+w-28,y+2,p);
        p.setColor(Color.argb(125,112,117,158));p.setStyle(Paint.Style.FILL);p.setShader(null);
    }

    static void button(Canvas c, Paint p, float x, float y, float w, float h, boolean primary) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(x,y,x+w,y+h,
            primary?0xff9167ef:Color.argb(244,34,38,57),
            primary?0xff633fb3:Color.argb(244,22,26,41),Shader.TileMode.CLAMP));
        c.drawRoundRect(x,y,x+w,y+h,18,18,p);p.setShader(null);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);
        p.setColor(primary?0xffc4a7ff:0xff4e536e);
        c.drawRoundRect(x+1,y+1,x+w-1,y+h-1,17,17,p);
        p.setColor(primary?0x72ffffff:0x2057d7bb);p.setStrokeWidth(1);
        c.drawLine(x+20,y+2,x+w-20,y+2,p);
        p.setStyle(Paint.Style.FILL);p.setShader(null);
    }

    // Small, cached voxel-inspired landscape. No network, extra render loop or full-size texture.
    private static Bitmap landscape() {
        if (landscape!=null) return landscape;
        Bitmap image=Bitmap.createBitmap(724,232,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(image);Paint p=new Paint(3);
        p.setShader(new LinearGradient(0,0,0,232,new int[]{0xff303459,0xff6a638a,0xff406963},null,Shader.TileMode.CLAMP));
        c.drawRect(0,0,724,232,p);p.setShader(null);
        p.setColor(0x99e4d9cb);c.drawRect(586,25,612,51,p);
        int[] ridge={112,102,84,100,77,51,67,106,88,61,44,63,102,89,117};
        for(int i=0;i<ridge.length;i++){p.setColor(i%3==0?0xff3d5360:0xff455e68);c.drawRect(i*52,ridge[i],i*52+53,232,p);}
        int[] near={180,166,152,160,169,146,130,137,163,153,126,120,143,156,170};
        for(int i=0;i<near.length;i++){p.setColor(i%2==0?0xff284b4c:0xff305455);c.drawRect(i*52,near[i],i*52+53,232,p);p.setColor(0xff427064);c.drawRect(i*52,near[i],i*52+53,near[i]+7,p);}
        for(int i=0;i<9;i++){
            int x=288+i*49,base=166+(i%3)*15;
            p.setColor(0xff273d3d);c.drawRect(x+11,base-27,x+17,base+20,p);
            p.setColor(i%2==0?0xff1d4840:0xff255449);c.drawRect(x,base-51,x+29,base-19,p);
            p.setColor(0xff386c57);c.drawRect(x+4,base-54,x+25,base-46,p);
        }
        p.setShader(new LinearGradient(0,170,0,232,0x00101927,0xc0101927,Shader.TileMode.CLAMP));c.drawRect(0,170,724,232,p);
        landscape=image;return image;
    }
}
