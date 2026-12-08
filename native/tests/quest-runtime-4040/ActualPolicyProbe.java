import java.io.*;
import org.json.*;
import net.spudzware.nativecore.runtime.*;
/** Inspects the actual publisher binary through production compatibility code; does not execute the game. */
public class ActualPolicyProbe {
    public static void main(String[] args)throws Exception {
        QuestModCompatibility policy=new QuestModCompatibility(RuntimeFiles.object(new File(args[0])));
        JSONObject instance=new JSONObject().put("minecraftVersion","1.21.11").put("loader","fabric").put("loaderVersion","0.19.5");
        JSONObject rule=policy.inspect(instance,new File(args[1]),new JSONObject());
        if(rule==null||!rule.getString("id").equals("sodium-upstream-0.8.14-pojav"))throw new AssertionError("Actual Sodium was not rejected");
        try{policy.requireAllowed(instance,new JSONObject(),new File(args[1]));throw new AssertionError("Activation unexpectedly allowed");}catch(IOException blocked){if(!blocked.getMessage().contains(rule.getString("id")))throw blocked;}
        System.out.println("ACTUAL_PUBLISHER_JAR_REJECTED: "+rule.getString("id")+"; no patch/spoof/GL execution");
    }
}
