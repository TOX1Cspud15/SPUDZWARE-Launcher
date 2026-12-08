"""Single-worker build/check runner with owned console and parallel-check fixtures."""
from pathlib import Path
source=Path(__file__).resolve().parents[1]/'desktop-speed0417/run.py'
code=source.read_text().replace('Reports/desktop-speed0417','Reports/desktop-speed0418')
# The wrapper reads its base report literal from desktop-speed0413/run.py.
code=code.replace(".replace('Reports/desktop-speed0413','Reports/desktop-speed0417')",".replace('Reports/desktop-speed0413','Reports/desktop-speed0418')")
code=code.replace("'assets-test', 'window-test', 'saved-bench', ","'assets-test', 'window-test', 'saved-bench', 'console-test', 'parallel-bench', ")
code=code.replace(" 'assets-test':", " 'console-test': [cargo,'test','--offline','-p','launcher-core','--lib','console_capture_tests::','--jobs','1','--','--nocapture'],\n 'parallel-bench': [cargo,'test','--offline','-p','launcher-core','--lib','runtime_verify::tests::benchmark_saved_parallel_read_only','--jobs','1','--','--ignored','--nocapture'],\n 'assets-test':")
exec(compile(code,str(source),'exec'))
