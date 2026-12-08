"""Record public Fabric responses for offline installation preflight checks."""
from pathlib import Path
import urllib.request,json,hashlib
root=Path(__file__).resolve().parents[2]
dest=root/'Reports/mobile-runtime4037';dest.mkdir(exist_ok=True)
inputs={}
for game in ['26.3','26.2','26.1.2','26.1.1','26.1']:
    base='https://meta.fabricmc.net/v2/versions/loader/'+game
    for suffix in ['', '/0.19.5/profile/json', '/0.20.1/profile/json']:
        url=base+suffix
        with urllib.request.urlopen(url,timeout=30) as response:data=response.read(4*1024*1024+1)
        assert len(data)<=4*1024*1024
        parsed=json.loads(data)
        if suffix:assert parsed['inheritsFrom']==game
        name='fabric-'+game+('-versions' if not suffix else '-'+suffix.split('/')[1])+'.json'
        target=dest/name;target.write_bytes(data)
        inputs[url]={'file':str(target.relative_to(root)).replace('\\','/'),'sha256':hashlib.sha256(data).hexdigest(),'size':len(data)}
(dest/'INSTALL_INPUTS.json').write_text(json.dumps(inputs,indent=2))
print('Recorded',len(inputs),'public Fabric responses; no credentials or game launch')
