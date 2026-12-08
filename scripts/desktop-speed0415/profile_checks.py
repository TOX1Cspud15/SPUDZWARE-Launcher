"""Read-only receipt profiling. Does not open accounts, change data or launch Java."""
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor
import hashlib,json,os,sqlite3,time
root=Path(os.environ['LOCALAPPDATA'])/'net.spudzware.launcher'
report=Path(__file__).resolve().parents[2]/'Reports/desktop-speed0415'
report.mkdir(exist_ok=True)
db=sqlite3.connect((root/'launcher.sqlite').as_uri()+'?mode=ro',uri=True)
settings=json.loads(db.execute('SELECT data FROM settings LIMIT 1').fetchone()[0])
selected=settings['selected_instance']
instance=json.loads(db.execute('SELECT data FROM instances WHERE id=?',(selected,)).fetchone()[0])
db.close()
receipt=root/'instances'/selected/'runtime-integrity.json'
rows=json.loads(receipt.read_text())['files']
def check(row):
    start=time.perf_counter();relative=Path(row['path'])
    assert not relative.is_absolute() and '..' not in relative.parts
    current=root
    for part in (None,*relative.parts):
        if part is not None:current=current/part
        info=current.lstat()
        assert not info.st_file_attributes&0x400,'Reparse point'
    paths=time.perf_counter()-start
    start=time.perf_counter()
    with current.open('rb') as stream:actual=hashlib.file_digest(stream,'sha256').hexdigest()
    assert actual.lower()==row['sha256'].lower()
    return paths,time.perf_counter()-start,info.st_size
results=[]
for workers in [2,1]:
    start=time.perf_counter()
    with ThreadPoolExecutor(max_workers=workers) as pool:parts=list(pool.map(check,rows))
    result={'workers':workers,'files':len(rows),'wallSeconds':round(time.perf_counter()-start,3),
        'pathChecksWorkerSeconds':round(sum(v[0] for v in parts),3),'hashWorkerSeconds':round(sum(v[1] for v in parts),3),
        'bytes':sum(v[2] for v in parts)}
    results.append(result);print(json.dumps(result),flush=True)
value={'scope':'Read-only selected receipt; no auth, game launch or data changes','instance':selected,
       'minecraft':instance['minecraft'],'loader':instance['loader'],'results':results}
(report/'PROFILE.json').write_text(json.dumps(value,indent=2))
