"""Run the real Java bootstrap with a fixture main class, never a Minecraft account."""
from pathlib import Path
import json
import os
import shutil
import struct
import subprocess
import tempfile
from datetime import datetime, timezone
import uuid

root = Path(__file__).resolve().parents[1]
with tempfile.TemporaryDirectory(prefix="spudzware-token-pipe-") as folder:
    out = Path(folder)
    source = out / "FixtureMain.java"
    source.write_text('''public class FixtureMain {
      public static void main(String[] args) throws Exception {
        if (args.length != 4 || !args[0].equals("--accessToken") || !args[1].startsWith("fixture-only-")
            || !args[2].equals("--session") || !args[3].equals("token:"+args[1]+":fixture-uuid"))
          throw new IllegalArgumentException("Credential fixture did not receive normal Minecraft arguments");
        System.out.println("HANDOFF_OK");
      }
    }''')
    compiler = [shutil.which("javac"), "--release", "8"] if shutil.which("javac") else ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "--release", "8"]
    subprocess.run(compiler + ["-d", str(out), str(source)], check=True, timeout=30)
    marker = "__SPUDZWARE_PRIVATE_STDIN_TOKEN_V1__"
    token = "fixture-only-" + uuid.uuid4().hex
    jar = root / "crates/launcher-core/resources/minecraft-token-bootstrap.jar"
    command = ["java", "-cp", str(jar) + os.pathsep + str(out), "net.spudzware.bootstrap.TokenBootstrap",
               "FixtureMain", "--accessToken", marker, "--session", "token:"+marker+":fixture-uuid"]
    assert all(token not in arg for arg in command)
    result = subprocess.run(command, input=struct.pack(">I", len(token.encode())) + token.encode(),
                            capture_output=True, timeout=10, check=True)
    assert result.stdout.strip() == b"HANDOFF_OK"
    assert token.encode() not in result.stdout + result.stderr
report = {"tested_at": datetime.now(timezone.utc).isoformat(), "status": "passed",
          "scope": "Real bundled Java bootstrap and fixture entry point; no Microsoft account or Minecraft client",
          "checks": ["Original entry point receives normal arguments", "Access-token and legacy-session placeholders replaced in Java memory",
                     "No credential in process arguments, file handoff or captured output", "Length-prefixed private stdin framing"]}
(root / "tests/token-pipe-results.json").write_text(json.dumps(report, indent=2) + "\n")
print(json.dumps(report, indent=2))
