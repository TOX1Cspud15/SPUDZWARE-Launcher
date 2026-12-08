package net.spudzware.nativecore.runtime;
import org.json.JSONObject;
/** Quest module supplies its own spatial panel; Android's application has no implementation/dependency. */
public interface QuestLaunchPresenter {
 void render(JSONObject snapshot);
 default void takeoverRequested(){}
 default void ownershipReleased(){}
 void action(int id);
 void scroll(int direction);
 void status(String status);
 void close();
}
