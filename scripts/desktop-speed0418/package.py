"""Package the checked Windows update without installing or publishing it."""
from pathlib import Path
source=Path(__file__).resolve().parents[1]/'desktop-speed0417/package.py'
code=source.read_text().replace('desktop-speed0417','desktop-speed0418').replace('0.4.17','0.4.18')
code=code.replace("'saved-bench'","'parallel-bench'").replace("'assets-test','window-test'","'assets-test','console-test','window-test'")
start=code.index("(out/'README.txt').write_text(")
end=code.index("marker=b'__TAURI_BUNDLE_TYPE_VAR_UNK'",start)
code=code[:start]+'''(out/'README.txt').write_text(f"""SPUDZWARE launcher {version} - Windows

SPUDZWARE-setup.exe: installer
SPUDZWARE launcher.exe: standalone app

This update batches Minecraft console disk writes in bounded 16 KiB buffers,
flushed every 200 ms, on rotation, EOF and pipe-read failure. Redaction remains.
Large cached repeat installations on Windows CPUs with 8+ logical processors
use at most 4 file-check workers. Initial/full checks retain the previous bound.
Changed assets, Java, runtime code, mods and account ownership still get checked.
Minecraft launch arguments, graphics, RAM and instance settings are preserved.

39 selected native checks, 19 component flows and two-size visual checks passed.
Same 5224-file saved-proof benchmark: 2-worker median {benchmark['twoWorkerMedianMs']} ms,
4-worker median {benchmark['fourWorkerMedianMs']} ms. These are FILE-CHECK timings,
not a full Minecraft launch. User reported 23 s on the prior 0.4.17 build.
A 15-second full launch in this build remains unverified.

The publisher selects this exact installer and its matching .sig path. Sign the
exact build, upload it, then explicitly publish when ready. Older signatures
do not match this build. Opening the publisher does not publish or install.
Save/quit Minecraft and stop hosted servers normally before installing updates.
""",encoding='utf-8')
''' + code[end:]
exec(compile(code,str(source),'exec'))
