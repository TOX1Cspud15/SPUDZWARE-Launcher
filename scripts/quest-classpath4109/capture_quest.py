"""Reuse bounded UID-only capture for the approved Quest4109 check; no auto launch."""
from pathlib import Path
source_file=Path(__file__).resolve().parents[1]/'mobile-versions4036/capture_phone.py'
source=source_file.read_text()
replacements={"D=R/'Reports/mobile-versions4036'":"D=R/'Reports/quest-classpath4109'","SERIAL='R5CX927HTPX'":"SERIAL='340YC10G9Z02D1'","PACKAGE='net.spudzware.launcher.mobile'":"PACKAGE='net.spudzware.launcher.quest'","'PHONE4036-'":"'QUEST4109-'"}
for before,after in replacements.items():
    assert source.count(before)==1,before
    source=source.replace(before,after)
# Quest reports multiple Android user UIDs unless the active user is selected.
before="'shell','cmd','package','list','packages','-U',PACKAGE]"
assert source.count(before)==1
source=source.replace(before,"'shell','cmd','package','list','packages','--user','current','-U',PACKAGE]")
exec(compile(source,str(source_file),'exec'),{'__file__':str(source_file),'__name__':'__main__'})

