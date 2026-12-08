package net.spudzware.launcher.quest;
import android.graphics.*;
/** Public account skin only. Original violet fallback; no bundled Minecraft artwork. */
public final class QuestPlayerSkin {
 private QuestPlayerSkin(){}
 public static Bitmap normalize(Bitmap input){
  if(input==null||input.isRecycled()||input.getWidth()<64||input.getWidth()>512||input.getWidth()%64!=0||(input.getHeight()!=input.getWidth()&&input.getHeight()*2!=input.getWidth()))return null;
  boolean legacy=input.getHeight()*2==input.getWidth();Bitmap out=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(out);Paint p=new Paint();p.setFilterBitmap(false);c.drawBitmap(input,null,new Rect(0,0,64,legacy?32:64),p);
  if(legacy){
   // Mirror the original right limb's six faces into the modern left-limb UV slots.
   mirror(c,out,4,16,4,4,20,48);mirror(c,out,8,16,4,4,24,48);
   mirror(c,out,8,20,4,12,16,52);mirror(c,out,4,20,4,12,20,52);mirror(c,out,0,20,4,12,24,52);mirror(c,out,12,20,4,12,28,52);
   mirror(c,out,44,16,4,4,36,48);mirror(c,out,48,16,4,4,40,48);
   mirror(c,out,48,20,4,12,32,52);mirror(c,out,44,20,4,12,36,52);mirror(c,out,40,20,4,12,40,52);mirror(c,out,52,20,4,12,44,52);
   // Older opaque unused hat pixels are not reliable transparency metadata.
   boolean opaqueHat=true;for(int yy=0;yy<16&&opaqueHat;yy++)for(int xx=32;xx<64;xx++)if((out.getPixel(xx,yy)>>>24)<128){opaqueHat=false;break;}if(opaqueHat){p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));c.drawRect(32,0,64,16,p);}
  }
  return out;
 }
 private static void mirror(Canvas c,Bitmap src,int x,int y,int w,int h,int dx,int dy){Bitmap face=Bitmap.createBitmap(src,x,y,w,h);c.save();c.translate(dx+w,dy);c.scale(-1,1);c.drawBitmap(face,0,0,null);c.restore();face.recycle();}
 public static boolean slim(Bitmap skin){if(skin==null||skin.getWidth()!=64||skin.getHeight()!=64)return false;for(int y=20;y<32;y++)for(int x=54;x<56;x++)if((skin.getPixel(x,y)>>>24)!=0)return false;return true;}
 public static int[] pixels(Bitmap skin){int[] out=new int[4096];skin.getPixels(out,0,64,0,0,64,64);return out;}
 public static Bitmap fallback(){Bitmap b=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);Paint p=new Paint();p.setColor(0xff71539c);c.drawRect(0,0,32,32,p);c.drawRect(32,16,64,32,p);c.drawRect(16,48,48,64,p);p.setColor(0xffbd9ee0);c.drawRect(0,0,32,16,p);c.drawRect(40,16,56,32,p);c.drawRect(32,48,48,64,p);p.setColor(0xff322547);c.drawRect(0,16,16,32,p);c.drawRect(16,48,32,64,p);ContentHead.draw(c);return b;}
 private static final class ContentHead {static void draw(Canvas c){net.spudzware.nativecore.ContentArtwork.fallbackHead(c,new RectF(8,8,16,16));}}
}
