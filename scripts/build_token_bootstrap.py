"""Rebuild the bundled Java 8-compatible stdin credential entry point."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import zipfile

root = Path(__file__).resolve().parents[1]
source = root / "crates/launcher-core/resources/java/net/spudzware/bootstrap/TokenBootstrap.java"
destination = root / "crates/launcher-core/resources/minecraft-token-bootstrap.jar"
compiler = [shutil.which("javac"), "--release", "8"] if shutil.which("javac") else ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "--release", "8"]
with tempfile.TemporaryDirectory(prefix="spudzware-bootstrap-") as folder:
    output = Path(folder)
    subprocess.run(compiler + ["-d", str(output), str(source)], check=True, timeout=30)
    with zipfile.ZipFile(destination, "w", zipfile.ZIP_DEFLATED) as archive:
        for file in sorted(output.rglob("*.class")):
            info = zipfile.ZipInfo(file.relative_to(output).as_posix(), (2026, 10, 8, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            archive.writestr(info, file.read_bytes())
print(f"Rebuilt {destination.name} ({destination.stat().st_size} bytes)")
