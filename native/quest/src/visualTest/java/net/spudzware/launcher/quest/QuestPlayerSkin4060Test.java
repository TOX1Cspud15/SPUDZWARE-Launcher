package net.spudzware.launcher.quest;
import android.graphics.*;import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.RobolectricTestRunner;import org.robolectric.annotation.Config;import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=34)
public class QuestPlayerSkin4060Test {
 @Test public void rejectsMalformedDimensions(){assertNull(QuestPlayerSkin.normalize(null));for(int[] d:new int[][]{{32,32},{64,48},{65,65},{1024,1024}})assertNull(QuestPlayerSkin.normalize(Bitmap.createBitmap(d[0],d[1],Bitmap.Config.ARGB_8888)));}
 @Test public void modernSkinPixelsAndAlphaSurvive(){Bitmap b=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888);b.setPixel(8,8,0xff124578);Bitmap out=QuestPlayerSkin.normalize(b);assertEquals(64,out.getHeight());assertEquals(0xff124578,out.getPixel(8,8));assertEquals(0,out.getPixel(40,8));assertEquals(0xff124578,QuestPlayerSkin.pixels(out)[8*64+8]);}
 @Test public void legacyLimbsMirrorToModernSlots(){Bitmap b=Bitmap.createBitmap(64,32,Bitmap.Config.ARGB_8888);b.setPixel(4,20,0xffaabbcc);b.setPixel(7,20,0xff123456);Bitmap out=QuestPlayerSkin.normalize(b);assertEquals(0xffaabbcc,out.getPixel(23,52));assertEquals(0xff123456,out.getPixel(20,52));assertEquals(0,out.getPixel(40,8));}
 @Test public void legacyTransparentHatIsPreserved(){Bitmap b=Bitmap.createBitmap(64,32,Bitmap.Config.ARGB_8888);b.setPixel(40,8,0xff456789);Bitmap out=QuestPlayerSkin.normalize(b);assertEquals(0xff456789,out.getPixel(40,8));}
 @Test public void fallbackIsOriginalVisibleCharacter(){Bitmap b=QuestPlayerSkin.fallback();assertEquals(4096,QuestPlayerSkin.pixels(b).length);assertEquals(255,b.getPixel(8,8)>>>24);assertEquals(0,b.getPixel(40,8)>>>24);assertFalse(QuestPlayerSkin.slim(b));}
 @Test public void slimHintUsesUnusedArmColumns(){Bitmap b=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888);assertTrue(QuestPlayerSkin.slim(b));b.setPixel(54,24,Color.WHITE);assertFalse(QuestPlayerSkin.slim(b));}
}
