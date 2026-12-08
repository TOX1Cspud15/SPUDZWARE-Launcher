import com.android.aapt.Resources;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.jar.JarFile;

/** Verify every payload's original signer and read the AAB protobuf manifest. */
public class VerifyBundle {
  public static void main(String[] args) throws Exception {
    String expected = args[1];
    String expectedPackage = args.length > 2 ? args[2] : "net.spudzware.launcher.mobile";
    String expectedCode = args.length > 3 ? args[3] : "4041";
    String expectedVersion = args.length > 4 ? args[4] : "0.6.0-mobile-loading41";
    String expectedLabel = args.length > 5 ? args[5] : "SPUDZWARE";
    int signed = 0;
    try (JarFile jar = new JarFile(args[0], true)) {
      var entries = jar.entries();
      byte[] buffer = new byte[65536];
      while (entries.hasMoreElements()) {
        var entry = entries.nextElement();
        if (entry.isDirectory()) continue;
        try (var input = jar.getInputStream(entry)) {
          while (input.read(buffer) != -1) { }
        }
        if (entry.getName().startsWith("META-INF/")) continue;
        var signers = entry.getCodeSigners();
        if (signers == null || signers.length != 1) throw new SecurityException("Unsigned payload: " + entry.getName());
        byte[] cert = signers[0].getSignerCertPath().getCertificates().get(0).getEncoded();
        String actual = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(cert));
        if (!actual.equals(expected)) throw new SecurityException("Original signer mismatch");
        signed++;
      }
      var manifest = Resources.XmlNode.parseFrom(jar.getInputStream(jar.getJarEntry("base/manifest/AndroidManifest.xml"))).getElement();
      String pkg = "", code = "", version = "";
      for (var attr : manifest.getAttributeList()) {
        switch (attr.getName()) {
          case "package": pkg = attr.getValue(); break;
          case "versionCode": code = attr.getValue().isEmpty() ? Integer.toString(attr.getCompiledItem().getPrim().getIntDecimalValue()) : attr.getValue(); break;
          case "versionName": version = attr.getValue(); break;
        }
      }
      if (!pkg.equals(expectedPackage) || !code.equals(expectedCode) || !version.equals(expectedVersion))
        throw new IllegalStateException("Wrong manifest identity: " + pkg + " " + code + " " + version);
      for (var node : manifest.getChildList()) {
        if (!node.hasElement() || !node.getElement().getName().equals("application")) continue;
        String label = "";
        for (var attr : node.getElement().getAttributeList()) {
          if (attr.getName().equals("label")) label = attr.getValue();
          if ((attr.getName().equals("debuggable") || attr.getName().equals("testOnly"))
              && (attr.getValue().equals("true") || attr.getCompiledItem().getPrim().getBooleanValue()))
            throw new IllegalStateException("Debug or test manifest");
        }
        if (!label.equals(expectedLabel)) throw new IllegalStateException("Unexpected application label: " + label);
      }
      System.out.println("{\"signedPayloadEntries\":" + signed + ",\"certificateSha256\":\"" + expected
        + "\",\"package\":\"" + pkg + "\",\"versionCode\":" + code + ",\"versionName\":\"" + version + "\",\"appLabel\":\"" + expectedLabel + "\",\"debuggable\":false,\"jarSignatureVerified\":true}");
    }
  }
}
