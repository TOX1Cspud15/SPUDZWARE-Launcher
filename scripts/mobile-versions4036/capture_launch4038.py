"""Bounded UID-only4038 launch capture; no game or server is started by this helper."""
from pathlib import Path
original=Path(__file__).with_name('capture_phone.py')
source=original.read_text()
assert source.count("D=R/'Reports/mobile-versions4036'")==1
assert source.count("'PHONE4036-'")==1
source=source.replace("D=R/'Reports/mobile-versions4036'","D=R/'Reports/mobile-launch4038'").replace("'PHONE4036-'","'PHONE4038-'")
exec(compile(source,str(original),'exec'),{'__file__':str(original),'__name__':'__main__'})
