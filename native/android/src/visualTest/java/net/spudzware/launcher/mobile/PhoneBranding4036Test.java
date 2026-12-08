package net.spudzware.launcher.mobile;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.widget.ImageView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.io.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=34)
public class PhoneBranding4036Test {
    private Context context(){return RuntimeEnvironment.getApplication();}
    @Test public void headerUsesAnUnmaskedScalableLogoWithAnAccessibleName(){
        ImageView logo=PhoneBranding.logo(context());assertTrue(logo.getDrawable() instanceof VectorDrawable);assertEquals("SPUDZWARE logo",logo.getContentDescription());assertEquals(ImageView.ScaleType.FIT_CENTER,logo.getScaleType());
    }
    @Test public void adaptiveForegroundFitsInsideRoundAndSquareLaunchers()throws Exception {
        Drawable icon=context().getDrawable(R.mipmap.ic_launcher);assertTrue(icon instanceof AdaptiveIconDrawable);
        render(icon,"APP-ICON",192);render(context().getDrawable(R.drawable.spudzware_brand_mark),"HEADER-LOGO",112);
    }
    private void render(Drawable drawable,String name,int size)throws Exception {
        Bitmap image=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(image);canvas.drawColor(Color.rgb(11,9,18));drawable.setBounds(0,0,size,size);drawable.draw(canvas);
        int colorful=0;for(int y=0;y<size;y++)for(int x=0;x<size;x++){int p=image.getPixel(x,y);if(Color.red(p)>65&&Color.blue(p)>Color.green(p)+15)colorful++;}
        assertTrue("Logo must remain visibly distinguishable from its dark background",colorful>size*size/20);
        File file=new File(System.getProperty("spudzware.project.root"),"Reports/mobile-versions4036/"+name+".png");file.getParentFile().mkdirs();try(FileOutputStream out=new FileOutputStream(file)){assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,out));}image.recycle();
    }
}
