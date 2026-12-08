package net.spudzware.launcher.mobile;
import android.content.Context;
import android.widget.ImageView;
/** Clear, unmasked in-app mark; Android's launcher mask is kept outside this view. */
final class PhoneBranding {
    static ImageView logo(Context context){
        ImageView view=new ImageView(context);view.setImageResource(R.drawable.spudzware_brand_mark);
        view.setContentDescription("SPUDZWARE logo");view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return view;
    }
}
