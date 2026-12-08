import net.spudzware.nativecore.*;
import org.json.*;
import java.nio.file.*;

/** Read-only production transports on the build host. Not a device or authenticated acceptance test. */
public final class LiveNativeProbe {
    public static void main(String[] args)throws Exception{
        JSONArray report=new JSONArray();
        for(String platform:new String[]{"Android","Quest"}){
            ProductionConfig.validate();
            try(ServiceConnection.HttpTransport transport=new ServiceConnection.HttpTransport()){
                ServiceConnection.Result result=transport.probe(null);
                report.put(new JSONObject().put("platform",platform).put("execution","build host JVM, production shared transport").put("url",ProductionConfig.API_ORIGIN+ProductionConfig.SERVERS_PATH).put("clientId",ProductionConfig.MICROSOFT_CLIENT_ID).put("authority",ProductionConfig.MICROSOFT_AUTHORITY).put("httpStatus",result.code).put("schemaValid",result.valid).put("authResponse",result.authenticationResponse).put("state",ServiceConnection.classify(result).name()).put("authenticated",false));
            }
        }
        try(CatalogHttp http=new CatalogHttp()){
            MinecraftVersions manifest=new MinecraftVersions((JSONObject)http.json(ProductionConfig.MINECRAFT_MANIFEST));
            report.put(new JSONObject().put("latestRelease",manifest.latestRelease).put("latestSnapshot",manifest.latestSnapshot).put("releaseCount",manifest.releases.length()).put("snapshotCount",manifest.snapshots.length()));
        }
        Files.writeString(Path.of(args[0]),report.toString(2));System.out.println(report.toString(2));
    }
}
