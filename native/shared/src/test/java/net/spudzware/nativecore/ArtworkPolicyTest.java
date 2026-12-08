package net.spudzware.nativecore;
import org.junit.Test;
import org.json.*;
import static org.junit.Assert.*;
public final class ArtworkPolicyTest {
    @Test public void modUsesOnlyLegitimateMetadataIcon()throws Exception{JSONObject mod=new JSONObject().put("icon_url","https://cdn.modrinth.com/data/project/icon.png").put("gallery",new JSONArray().put("https://cdn.modrinth.com/data/project/gallery.png"));assertEquals(mod.getString("icon_url"),ContentArtwork.image(mod,false));}
    @Test public void packPrefersFeaturedThenGalleryThenIcon()throws Exception{JSONObject pack=new JSONObject().put("icon_url","https://cdn.modrinth.com/data/project/icon.png").put("featured_gallery","https://cdn.modrinth.com/data/project/hero.png").put("gallery",new JSONArray().put(new JSONObject().put("url","https://cdn.modrinth.com/data/project/gallery.png")));assertTrue(ContentArtwork.image(pack,true).endsWith("hero.png"));pack.remove("featured_gallery");assertTrue(ContentArtwork.image(pack,true).endsWith("gallery.png"));pack.remove("gallery");assertTrue(ContentArtwork.image(pack,true).endsWith("icon.png"));}
    @Test public void absentOrUnsafeArtworkUsesOriginalFallback()throws Exception{assertEquals("",ContentArtwork.image(new JSONObject(),true));for(String url:new String[]{"http://cdn.modrinth.com/a.png","https://cdn.modrinth.com.evil.test/a.png","https://user@cdn.modrinth.com/a.png","https://cdn.modrinth.com:444/a.png","https://example.test/mock.png","https://cdn.modrinth.com/a.png#fragment"})assertEquals("",ContentArtwork.url(url));}
}
