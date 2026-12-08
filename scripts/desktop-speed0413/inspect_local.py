"""Read-only, selected public performance fields; never reads accounts/credentials."""
from pathlib import Path
import json, os, sqlite3
root=Path(os.environ['LOCALAPPDATA'])/'net.spudzware.launcher'
db=sqlite3.connect((root/'launcher.sqlite').as_uri()+'?mode=ro',uri=True)
settings=json.loads(db.execute('SELECT data FROM settings LIMIT 1').fetchone()[0])
instances=[json.loads(row[0]) for row in db.execute('SELECT data FROM instances')]
db.close()
record={'scope':'Read-only public launch configuration and existing timing lines; no accounts or credentials',
 'settings':{k:settings.get(k) for k in ('backup_on_launch','minimize_on_launch','selected_instance')},
 'instances':[{k:i.get(k) for k in ('id','minecraft','loader','loader_version','java_major','ram_mb','status')} for i in instances],
 'priorPreparation':[]}
for line in (root/'logs/launcher.log').read_text(encoding='utf-8').splitlines():
 try: item=json.loads(line)
 except ValueError: continue
 if str(item.get('message','')).startswith('Launch preparation:'):
  record['priorPreparation'].append({k:item.get(k) for k in ('version','message','time')})
report=Path(__file__).resolve().parents[2]/'Reports/desktop-speed0413/BASELINE.json'
report.write_text(json.dumps(record,indent=2),encoding='utf-8')
print(json.dumps(record,indent=2))
