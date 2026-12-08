"""Read-only4109 snapshots using the existing bounded sanitized collector."""
from pathlib import Path
original=Path(__file__).resolve().parents[1]/'quest-legacy4108/snapshot_device.py'
source=original.read_text();before="'Reports/quest-legacy4108/device-snapshots'";assert source.count(before)==1
source=source.replace(before,"'Reports/quest-classpath4109/device-snapshots'")
exec(compile(source,str(original),'exec'),{'__file__':str(original),'__name__':'__main__'})
