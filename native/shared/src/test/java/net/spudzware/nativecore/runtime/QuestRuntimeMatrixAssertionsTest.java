package net.spudzware.nativecore.runtime;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class QuestRuntimeMatrixAssertionsTest {
    private JSONObject row(String version,String loader,boolean generated)throws Exception {
        JSONObject row=new JSONObject().put("minecraftVersion",version).put("loader",loader).put("metadataResolved",true).put("runtimeGenerated",generated).put("installPassed",false).put("validationPassed",false).put("physicalQuestVerified",false).put("status",generated?"GENERATED":"PENDING");
        if(generated)row.put("java",25).put("variant",loader.toUpperCase(Locale.ROOT)+"_OPENXR").put("renderer",new JSONObject().put("name","MobileGlues"));else row.put("reason","Exact native FML composition has no reviewed publisher artifact");return row;
    }
    @Test public void onePassingLoaderCannotHideMissingOrBrokenExpectedCombinations()throws Exception {
        JSONArray rows=new JSONArray();for(String loader:Arrays.asList("vanilla","fabric","quilt","forge","neoforge"))rows.put(row("26.3",loader,loader.equals("vanilla")));
        Set<String> expected=new HashSet<>(Arrays.asList("26.3/vanilla","26.3/fabric","26.3/quilt"));
        assertThrows(AssertionError.class,()->QuestRuntimeMatrixTest.assertCombinationResults(rows,Arrays.asList("26.3"),expected));
        rows.getJSONObject(1).put("runtimeGenerated",true).put("status","GENERATED").put("java",25).put("variant","FABRIC_OPENXR").put("renderer",new JSONObject());
        rows.getJSONObject(2).put("runtimeGenerated",true).put("status","GENERATED").put("java",25).put("variant","QUILT_OPENXR").put("renderer",new JSONObject());
        QuestRuntimeMatrixTest.assertCombinationResults(rows,Arrays.asList("26.3"),expected);
        JSONArray omitted=new JSONArray();for(int i=0;i<4;i++)omitted.put(rows.getJSONObject(i));assertThrows(AssertionError.class,()->QuestRuntimeMatrixTest.assertCombinationResults(omitted,Arrays.asList("26.3"),expected));
    }
    @Test public void exactUnavailableVersionRetainsFiveReasonsAndNoInstallOrHardwareClaim()throws Exception {
        JSONArray rows=new JSONArray();for(String loader:Arrays.asList("vanilla","fabric","quilt","forge","neoforge"))rows.put(row("not-published",loader,false).put("metadataResolved",false).put("reason","No exact official Minecraft metadata"));
        QuestRuntimeMatrixTest.assertCombinationResults(rows,Arrays.asList("not-published"),new HashSet<>(Arrays.asList("not-published/fabric")));
        rows.getJSONObject(1).remove("reason");assertThrows(AssertionError.class,()->QuestRuntimeMatrixTest.assertCombinationResults(rows,Arrays.asList("not-published"),Collections.emptySet()));
    }
}
