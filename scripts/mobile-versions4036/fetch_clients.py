"""Fetch only exact public Mojang clients; retain hashes and reuse the verified local cache."""
from pathlib import Path
import urllib.request,json,hashlib,shutil
R=Path(__file__).resolve().parents[2];D=R/'Reports/mobile-versions4036';B=R/'Build/mobile-versions4036/clients';B.mkdir(parents=True,exist_ok=True)
rows=json.loads((D/'OFFICIAL_VERSIONS.json').read_text());out=[]
for row in rows:
 version=row['minecraft']
 if not version.startswith('26.'):continue
 pin=row['client'];p=B/(version+'.jar')
 def valid(p):
  return p.is_file() and p.stat().st_size==pin['size'] and hashlib.file_digest(p.open('rb'),'sha1').hexdigest()==pin['sha1']
 if not valid(p):
  cached=R/('Build/quest-versions4103/'+version+'-client.jar')
  if valid(cached):shutil.copy2(cached,p)
  else:
   partial=p.with_suffix('.download')
   with urllib.request.urlopen(pin['url'],timeout=60) as src,partial.open('wb') as dst:shutil.copyfileobj(src,dst,1024*128)
   assert valid(partial),version;partial.replace(p)
 out.append({'minecraft':version,'file':str(p),'sha1':pin['sha1'],'bytes':p.stat().st_size,'source':pin['url']})
 print(version,'client verified',flush=True)
(D/'CLIENTS.json').write_text(json.dumps(out,indent=2))
