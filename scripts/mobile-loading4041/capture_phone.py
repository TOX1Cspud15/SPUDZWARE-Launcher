"""Bounded app-only log capture for the approved 4041 launch. No game/server input."""
from pathlib import Path
original=Path(__file__).resolve().parents[1]/'mobile-versions4036/capture_phone.py'
source=original.read_text(encoding='utf-8')
assert source.count("D=R/'Reports/mobile-versions4036'")==1
assert source.count("'PHONE4036-'")==1
source=source.replace("D=R/'Reports/mobile-versions4036'","D=R/'Reports/mobile-loading4041'").replace("'PHONE4036-'","'PHONE4041-'")
exec(compile(source,str(original),'exec'),{'__file__':str(original),'__name__':'__main__'})
