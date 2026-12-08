#!/usr/bin/env python3
"""Put a signed AAB's JAR manifest/signature entries first without changing signed entry bytes.
APK v2/v3 signatures protect ZIP structure: this tool deliberately refuses APK input/output.
The Gradle-produced signed input stays untouched. Verify output with jarsigner and keytool.
"""
import argparse,hashlib,io,json
from pathlib import Path
from zipfile import ZipFile,ZIP_DEFLATED
parser=argparse.ArgumentParser()
parser.add_argument('--input',type=Path,required=True)
parser.add_argument('--output',type=Path,required=True)
a=parser.parse_args()
assert a.input.suffix==a.output.suffix=='.aab','Only Android App Bundles are supported; never use this on an APK'
assert a.input.resolve()!=a.output.resolve(),'Keep the original Gradle signed input as recovery evidence'
assert 0<a.input.stat().st_size<=256*1024*1024,'AAB input exceeds verification budget'
original=a.input.read_bytes();buffer=io.BytesIO();proof={}
with ZipFile(io.BytesIO(original)) as source:
 infos=source.infolist();assert len(infos)==len({i.filename for i in infos})
 assert sum(i.file_size for i in infos)<=1024*1024*1024
 assert 'META-INF/MANIFEST.MF' in source.namelist()
 assert any(i.filename.startswith('META-INF/') and i.filename.upper().endswith(('.RSA','.DSA','.EC')) for i in infos)
 def rank(info):
  n=info.filename.upper()
  return 0 if n=='META-INF/MANIFEST.MF' else 1 if n.startswith('META-INF/') and n.endswith('.SF') else 2 if n.startswith('META-INF/') and n.endswith(('.RSA','.DSA','.EC')) else 3
 with ZipFile(buffer,'w',compression=ZIP_DEFLATED,compresslevel=6,allowZip64=True) as output:
  for info in sorted(infos,key=rank):
   content=source.read(info.filename);proof[info.filename]=hashlib.sha256(content).hexdigest();output.writestr(info,content)
result=buffer.getvalue()
with ZipFile(io.BytesIO(result)) as check:
 assert check.namelist()[0]=='META-INF/MANIFEST.MF' and check.testzip() is None
 for n,pin in proof.items():assert hashlib.sha256(check.read(n)).hexdigest()==pin,n
# Output is a reproducible deliverable; original signed input remains available if writing is interrupted.
a.output.parent.mkdir(parents=True,exist_ok=True);a.output.write_bytes(result)
print(json.dumps({'input':a.input.name,'output':a.output.name,'input_sha256':hashlib.sha256(original).hexdigest(),'output_sha256':hashlib.sha256(result).hexdigest(),'entries_preserved':len(proof),'entry_payloads_unchanged':True,'signature_blocks_unchanged':True,'manifest_first':True,'ZIP_CRC':'PASS'}))
