"""Reuse the installed Windows toolchain, one worker, no install/publish."""
from pathlib import Path
source=Path(__file__).resolve().parents[1]/'desktop-speed0413/run.py'
code=source.read_text().replace('Reports/desktop-speed0413','Reports/desktop-discord0419')
code=code.replace('assert mode in (',"assert mode in ('discord-test', ")
code=code.replace('commands = {',"commands = {\n 'discord-test': [cargo,'test','--offline','-p','spudzware-launcher','--bin','spudzware-launcher','discord_presence::tests::','--jobs','1'],")
exec(compile(code,str(source),'exec'))
