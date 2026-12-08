"""One-worker Windows checks/build, reusing the configured production toolchain."""
from pathlib import Path
root = Path(__file__).resolve().parents[2]
source = root / 'scripts/windows-public-1.0.0/run.py'
code = source.read_text(encoding='utf-8').replace('Reports/windows-public-1.0.0', 'Reports/desktop-library110')
exec(compile(code, str(source), 'exec'))
