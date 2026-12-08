import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.json.JSONObject;
import net.spudzware.nativecore.update.UpdatePolicy;

/** Replay the actual failed response and the new publisher's release metadata. */
public class LegacyReleaseProbe {
    private static JSONObject androidJson(String source) {
        return new JSONObject(source) {
            @Override public String optString(String key, String fallback) {
                return opt(key) == JSONObject.NULL ? "null" : super.optString(key, fallback);
            }
        };
    }

    public static void main(String[] args) throws Exception {
        boolean legacy = args[1].equals("legacy");
        JSONObject responses = new JSONObject(Files.readString(Path.of(args[0])));
        try {
            var previous = new UpdatePolicy.Release(androidJson(responses.getJSONObject("failed").toString()), "android", "stable", "0.6.1");
            if (legacy || !previous.version.equals("0.6.2") || !previous.required) throw new AssertionError("Wrong result from saved live response");
        } catch (IOException error) {
            if (!legacy || !error.getMessage().equals("Invalid release version")) throw error;
        }
        for (String channel : new String[]{"stable", "beta"}) {
            var offered = new UpdatePolicy.Release(androidJson(responses.getJSONObject(channel).toString()), "android", channel, "0.6.1");
            if (!offered.version.equals("0.6.3") || offered.versionCode != 4045 || offered.required != channel.equals("stable"))
                throw new AssertionError("Wrong version or update policy from the repaired publisher: " + channel);
        }
        System.out.println(args[1] + ": stable replacement accepted; opt-in Beta stays optional; original failure behavior checked");
    }
}
