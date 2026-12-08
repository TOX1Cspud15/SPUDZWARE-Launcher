package net.spudzware.launcher.quest;
import net.spudzware.nativecore.NativeInstances;
import org.json.*;
import org.junit.Test;
import java.io.IOException;
import static org.junit.Assert.*;

public class QuestLaunchAttempt4104Test {
    JSONObject selected()throws Exception {
        JSONObject i=NativeInstances.create("Attempt","26.1.1",2048);i.put("loader","fabric").put("loaderVersion","0.19.5");i.getJSONObject("vr").put("enabled",true);
        return i.put("questStack",new JSONObject().put("minecraftVersion","26.1.1").put("loaderType","fabric").put("loaderVersion","0.19.5").put("status","EXPERIMENTAL").put("complete",true).put("componentPin","reviewed"));
    }
    @Test public void consumingMenuConsentCannotCancelItsAlreadyAuthorizedExactAttempt()throws Exception {
        JSONObject i=selected();String id=i.getString("id"),identity=QuestExperimentalReview.identity(i.getJSONObject("questStack"));QuestPlayConsent menu=new QuestPlayConsent();
        menu.reviewed(id,identity);assertTrue(menu.confirm(id,identity,true,false));
        QuestLaunchAttempt attempt=new QuestLaunchAttempt(i);attempt.bindSession("attempt-one");menu.clear();
        assertFalse(menu.permits(id,identity,true,false)); // New attempts still require another review.
        attempt.requireCurrent("attempt-one",new JSONObject(i.toString()),null,true);
    }
    @Test public void recipeChangedBeforeTheAsyncSessionIsCreatedIsStillRejected()throws Exception {
        JSONObject i=selected();QuestLaunchAttempt attempt=new QuestLaunchAttempt(i);i.getJSONObject("questStack").put("componentPin","changed");attempt.bindSession("one");
        assertThrows(IOException.class,()->attempt.requireCurrent("one",i,null,true));
    }
    @Test public void selectedInstanceOrSelectionChangesRequireNewReview()throws Exception {
        JSONObject i=selected();QuestLaunchAttempt a=new QuestLaunchAttempt(i);a.bindSession("one");JSONObject other=new JSONObject(i.toString()).put("id",java.util.UUID.randomUUID().toString());
        assertThrows(IOException.class,()->a.requireCurrent("one",other,null,true));
        JSONObject ram=new JSONObject(i.toString()).put("ramMb",3072);assertThrows(IOException.class,()->a.requireCurrent("one",ram,null,true));
        JSONObject loader=new JSONObject(i.toString()).put("loaderVersion","different");assertThrows(IOException.class,()->a.requireCurrent("one",loader,null,true));
    }
    @Test public void revocationIncompleteRecipeAndMissingSelectionRemainBlocked()throws Exception {
        JSONObject i=selected();QuestLaunchAttempt a=new QuestLaunchAttempt(i);a.bindSession("one");
        assertThrows(IOException.class,()->a.requireCurrent("one",i,new JSONObject().put("status","BROKEN"),true));
        assertThrows(IOException.class,()->a.requireCurrent("one",i,null,false));assertThrows(IOException.class,()->a.requireCurrent("one",null,null,true));
    }
    @Test public void sessionBindingIsRequiredAndCannotBeReused()throws Exception {
        JSONObject i=selected();QuestLaunchAttempt a=new QuestLaunchAttempt(i);
        assertThrows(IOException.class,()->a.requireCurrent("one",i,null,true));a.bindSession("one");
        assertThrows(IOException.class,()->a.bindSession("two"));assertThrows(IOException.class,()->a.requireCurrent("two",i,null,true));
    }
    @Test public void gripPreferenceDoesNotChangeExecutableReviewOrSelection()throws Exception {
        JSONObject i=selected();QuestLaunchAttempt a=new QuestLaunchAttempt(i);a.bindSession("one");i.getJSONObject("vr").put("itemGrip","UPRIGHT").put("itemGripApplied","UPRIGHT");a.requireCurrent("one",i,null,true);
    }
}
