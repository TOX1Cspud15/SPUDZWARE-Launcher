from pathlib import Path
import io,json,zipfile,hashlib
R=Path(__file__).resolve().parents[2];D=R/'Reports/loader-catalog4094';assets=R/'native/quest/src/main/assets'
for row in json.loads((D/'FAMILY_PACKAGES.json').read_text()):
 source=Path(row['source']);assert hashlib.sha256(source.read_bytes()).hexdigest()==row['sourceSha256']
 assert len(row['changedEntries'])==1 and row['changedEntries'][0] in ['fabric.mod.json','META-INF/mods.toml','META-INF/neoforge.mods.toml']
 result=io.BytesIO()
 with zipfile.ZipFile(source) as archive,zipfile.ZipFile(result,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=6) as output:
  for entry in archive.infolist():output.writestr(entry,row['replacementMetadata'].encode() if entry.filename==row['changedEntries'][0] else archive.read(entry.filename))
 data=result.getvalue();assert hashlib.sha256(data).hexdigest()==row['sha256'];target=assets/row['newAsset'];assert target.resolve().is_relative_to(assets.resolve())
 if target.exists():assert target.read_bytes()==data,'Never overwrite a different artifact'
 else:target.parent.mkdir(parents=True,exist_ok=True);target.write_bytes(data)
 print(row['loader']+': identical candidate reproduced; original unchanged')
