"""Reuse the existing constrained build environment; keep this report separate."""
from pathlib import Path
source = Path(__file__).resolve().parents[1] / 'desktop-speed0413/run.py'
code = source.read_text(encoding='utf-8')
code = code.replace('Reports/desktop-speed0413', 'Reports/desktop-startup0413')
code = code.replace('assert mode in (', "assert mode in ('probe', ")
code = code.replace('commands = {', "commands = {\n 'probe': [cargo,'build','--offline','-p','spudzware-launcher','--jobs','1'],")
exec(compile(code, str(source), 'exec'))
