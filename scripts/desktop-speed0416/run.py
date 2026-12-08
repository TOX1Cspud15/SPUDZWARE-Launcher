"""Single-worker native checks/build using the existing cached Windows toolchain."""
from pathlib import Path
source=Path(__file__).resolve().parents[1]/'desktop-speed0415/run.py'
code=source.read_text().replace('Reports/desktop-speed0415','Reports/desktop-speed0416')
exec(compile(code,str(source),'exec'))
