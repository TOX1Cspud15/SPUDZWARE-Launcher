package net.spudzware.nativecore.update;

import java.io.IOException;
import java.math.BigInteger;
import java.net.URI;
import java.util.*;
import java.util.regex.*;
import org.json.JSONObject;
import org.json.JSONArray;
import java.io.File;
import java.util.zip.ZipFile;

/** Release metadata and installed-package policy, independent of platform UI. */
public final class UpdatePolicy {
    public static final long MAX_APK = 1024L * 1024 * 1024;
    private static final Pattern VERSION = Pattern.compile("^(0|[1-9]\\d*)\\.(0|[1-9]\\d*)\\.(0|[1-9]\\d*)(?:-((?:0|[1-9]\\d*|\\d*[A-Za-z-][0-9A-Za-z-]*)(?:\\.(?:0|[1-9]\\d*|\\d*[A-Za-z-][0-9A-Za-z-]*))*))?(?:\\+([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?$");
    public static void channel(String value) {if (!Arrays.asList("stable", "beta", "dev").contains(value)) throw new IllegalArgumentException("Unknown update channel");}
    private static Matcher version(String value) throws IOException {if (value == null || value.length() > 128) throw new IOException("Invalid release version");Matcher m = VERSION.matcher(value);if (!m.matches()) throw new IOException("Invalid release version");return m;}
    public static int compare(String a, String b) throws IOException {
        Matcher x = version(a), y = version(b);
        for (int n = 1; n <= 3; n++) {int c = new BigInteger(x.group(n)).compareTo(new BigInteger(y.group(n)));if (c != 0) return c;}
        String xp = x.group(4), yp = y.group(4);if (xp == null || yp == null) return xp == null ? yp == null ? 0 : 1 : -1;
        String[] xs = xp.split("\\."), ys = yp.split("\\.");
        for (int n = 0; n < Math.max(xs.length, ys.length); n++) {if (n == xs.length || n == ys.length) return n == xs.length ? -1 : 1;if (xs[n].equals(ys[n])) continue;boolean xn = xs[n].matches("\\d+"), yn = ys[n].matches("\\d+");return xn && yn ? new BigInteger(xs[n]).compareTo(new BigInteger(ys[n])) : xn != yn ? xn ? -1 : 1 : xs[n].compareTo(ys[n]);}return 0;
    }
    public static String packageId(String platform) throws IOException {if (platform.equals("android")) return "net.spudzware.launcher.mobile";if (platform.equals("quest-arm64")) return "net.spudzware.launcher.quest";throw new IOException("Unknown update platform");}
    public static void url(String value) throws Exception {URI u = new URI(value);if (!"https".equals(u.getScheme()) || !"api.spudzware.net".equals(u.getHost()) || u.getPort() != -1 || u.getRawUserInfo() != null || u.getRawQuery() != null || u.getRawFragment() != null || u.getRawPath()==null || !u.getRawPath().matches("/api/launcher/(?:update/files/[A-Za-z0-9][A-Za-z0-9._-]{0,175}|releases/(?:android|quest)/[A-Za-z0-9][A-Za-z0-9._-]{0,95}/download)") || u.getRawPath().contains("..")) throw new IOException("Untrusted update address");}

    static Release approvedRelease(JSONObject catalog,String platform,String channel,String current)throws Exception {
        if (!catalog.getBoolean("ok") || catalog.getInt("schema_version") != 1) throw new IOException("Unsupported release catalog");
        String target=platform.equals("quest-arm64")?"quest":platform;
        JSONArray releases=catalog.getJSONArray("releases");
        Release stable=null,beta=null;
        for(int i=0;i<releases.length();i++){
            JSONObject row=releases.getJSONObject(i);
            if(!target.equals(row.optString("platform")))continue;
            String number=row.getString("version"),tier=row.getString("channel");
            // Existing early-access website releases used a display label with no version.
            if(number.equals("Pre-release"))continue;
            if(!tier.equals("stable")&&!(channel.equals("beta")&&(tier.equals("beta")||tier.equals("prerelease"))))continue;
            if(compare(number,current)<=0)continue;
            Release candidate=new Release(row,platform,tier);
            if(tier.equals("stable")){
                if(stable==null||compare(number,stable.version)>0)stable=candidate;
            }else if(beta==null||compare(number,beta.version)>0)beta=candidate;
        }
        return stable!=null?stable:beta;
    }
    public static final class Release {
        public final String version, notes, url, sha256, packageId, signerSha256, platform, channel;
        public final long size, versionCode;public final boolean required;
        public Release(JSONObject o, String expectedPlatform, String expectedChannel, String current) throws Exception {
            platform = o.getString("platform");channel = o.getString("channel");channel(channel);
            if (!platform.equals(expectedPlatform) || !channel.equals(expectedChannel)) throw new IOException("Update target does not match this installation");
            version = o.getString("version");if (compare(version, current) <= 0 || channel.equals("stable") && version(version).group(4) != null) throw new IOException("Update is not a newer compatible release");
            java.time.OffsetDateTime.parse(o.getString("pubDate"));
            packageId = o.getString("packageId");if (!packageId.equals(packageId(platform))) throw new IOException("Update package does not match this app");
            sha256 = o.getString("sha256");signerSha256 = o.getString("signerSha256");if (!sha256.matches("[0-9a-f]{64}") || !signerSha256.matches("[0-9a-f]{64}")) throw new IOException("Invalid release hashes");
            if (!(o.get("size") instanceof Integer || o.get("size") instanceof Long) || !(o.get("versionCode") instanceof Integer || o.get("versionCode") instanceof Long) || !(o.get("required") instanceof Boolean)) throw new IOException("Invalid release metadata types");
            size = o.getLong("size");versionCode = o.getLong("versionCode");if (size < 1 || size > MAX_APK || versionCode < 1) throw new IOException("Invalid update size or version code");
            url = o.getString("url");url(url);notes = o.optString("notes");if (notes.length() > 48000) throw new IOException("Release notes exceed the limit");required = o.getBoolean("required");
            // Android optString turns explicit JSON null into the literal "null".
            Object minimum = o.opt("minimumVersion");
            if (minimum != null && minimum != JSONObject.NULL) {
                if (!(minimum instanceof String)) throw new IOException("Invalid minimum version");
                String minimumVersion = (String) minimum;
                if (!minimumVersion.isEmpty() && compare(minimumVersion, version) > 0) throw new IOException("Invalid minimum version");
            }
        }
        private Release(JSONObject row,String expectedPlatform,String tier)throws Exception {
            platform=expectedPlatform;channel=tier.equals("stable")?"stable":"beta";
            version=row.getString("version");
            if(tier.equals("stable")&&version(version).group(4)!=null)throw new IOException("Stable release has a prerelease version");
            java.time.OffsetDateTime.parse(row.getString("publishedAt"));
            String target=platform.equals("quest-arm64")?"quest":platform;
            String build=row.getString("buildId");
            if(!build.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,95}")||build.contains(".."))throw new IOException("Invalid release build ID");
            String relative="/api/launcher/releases/"+target+"/"+build+"/download";
            if(!relative.equals(row.getString("downloadUrl"))||!row.getString("filename").matches("[A-Za-z0-9][A-Za-z0-9._-]{0,155}\\.apk"))throw new IOException("Invalid APK release path");
            url=LauncherUpdateClient.API+relative;
            packageId=packageId(platform);
            // The public catalog does not expose signer or Android versionCode.
            // Both are obtained and checked against the installed app before opening the installer.
            signerSha256="";versionCode=0;
            sha256=row.getString("sha256");size=row.getLong("sizeBytes");
            if(!sha256.matches("[0-9a-f]{64}")||size<1||size>MAX_APK)throw new IOException("Invalid APK checksum or size");
            notes=row.getString("releaseNotes");
            if(notes.length()>1500)throw new IOException("Release notes exceed the limit");
            required=channel.equals("stable");
        }
    }
    public static void installedPackage(Release r, String installedId, long installedCode, Set<String> installedSigners, String archiveId, String archiveVersion, long archiveCode, Set<String> archiveSigners) throws Exception {
        if (!r.packageId.equals(installedId) || !r.packageId.equals(archiveId)) throw new IOException("APK package identity mismatch");
        if ((r.versionCode!=0 && archiveCode!=r.versionCode) || archiveCode <= installedCode || !r.version.equals(archiveVersion)) throw new IOException("APK version mismatch or downgrade");
        if (installedSigners.isEmpty() || (!r.signerSha256.isEmpty()&&!installedSigners.contains(r.signerSha256)) || !installedSigners.equals(archiveSigners)) throw new IOException("APK signer does not match the installed SPUDZWARE app");
    }
    public static void nativeArchive(File apk, String platform, String[] supported) throws Exception {
        try (ZipFile z = new ZipFile(apk)) {
            if (platform.equals("quest-arm64") && z.getEntry("lib/arm64-v8a/libspudzware_quest.so") == null) throw new IOException("Quest update is missing its ARM64 runtime");
            boolean compatible = false;
            for (Enumeration<? extends java.util.zip.ZipEntry> entries = z.entries(); entries.hasMoreElements();) {
                String name = entries.nextElement().getName();if (!name.startsWith("lib/") || !name.endsWith(".so")) continue;
                if (platform.equals("quest-arm64") && !name.startsWith("lib/arm64-v8a/")) throw new IOException("Quest update contains the wrong native architecture");
                for (String abi : supported) if (name.startsWith("lib/" + abi + "/")) compatible = true;
            }
            if (!compatible) throw new IOException("Update does not support this device architecture");
        }
    }
}
