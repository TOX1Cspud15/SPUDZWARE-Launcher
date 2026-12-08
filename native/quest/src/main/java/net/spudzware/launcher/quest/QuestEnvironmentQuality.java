package net.spudzware.launcher.quest;
import java.util.Locale;
/** Initial launcher scenery preference only. Existing saved choices always win. */
final class QuestEnvironmentQuality {
    static int initial(String model){
        String name=model==null?"":model.toLowerCase(Locale.ROOT).replace(" ","").replace("_","").replace("-","");
        return name.contains("quest3")||name.contains("questpro")?1:0;
    }
}
