"""Single-worker checks/build using the existing cached Windows toolchain."""
from pathlib import Path
source=Path(__file__).resolve().parents[1]/'desktop-speed0413/run.py'
code=source.read_text().replace('Reports/desktop-speed0413','Reports/desktop-speed0415')
code=code.replace('assert mode in (',"assert mode in ('assets-test', 'window-test', 'assets-bench', ")
code=code.replace('commands = {',"""commands = {
 'assets-test': [cargo,'test','--offline','-p','launcher-core','--lib','launch_assets::','--jobs','1'],
 'window-test': [cargo,'test','--offline','-p','launcher-core','--lib','game_process::','--jobs','1'],
 'assets-bench': [cargo,'test','--offline','-p','launcher-core','--lib','runtime_verify::tests::benchmark_cached_assets_read_only','--jobs','1','--','--ignored','--nocapture'],""")
exec(compile(code,str(source),'exec'))
