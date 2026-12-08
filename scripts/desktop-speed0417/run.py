"""Single-worker checks/build with fresh saved-proof benchmarking."""
from pathlib import Path
source=Path(__file__).resolve().parents[1]/'desktop-speed0413/run.py'
code=source.read_text().replace('Reports/desktop-speed0413','Reports/desktop-speed0417')
code=code.replace('assert mode in (',"assert mode in ('assets-test', 'window-test', 'saved-bench', ")
code=code.replace('commands = {',"""commands = {
 'assets-test': [cargo,'test','--offline','-p','launcher-core','--lib','launch_assets::','--jobs','1'],
 'window-test': [cargo,'test','--offline','-p','launcher-core','--lib','game_process::','--jobs','1'],
 'saved-bench': [cargo,'test','--offline','-p','launcher-core','--lib','runtime_verify::tests::benchmark_saved_assets_read_only','--jobs','1','--','--ignored','--nocapture'],""")
exec(compile(code,str(source),'exec'))
