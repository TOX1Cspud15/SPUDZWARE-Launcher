from pathlib import Path
import urllib.request,hashlib,subprocess,json,os
R=Path(__file__).resolve().parents[2];B=R/'Build/mobile-versions4036';D=R/'Reports/mobile-versions4036';tools=B/'tools';tools.mkdir(exist_ok=True)
libs=[]
for name in ['asm','asm-tree']:
 p=tools/(name+'-9.9.jar');url=f'https://repo.maven.apache.org/maven2/org/ow2/asm/{name}/9.9/{name}-9.9.jar'
 if not p.exists():
  raw=urllib.request.urlopen(url,timeout=30).read();pin=urllib.request.urlopen(url+'.sha1',timeout=30).read().decode().strip();assert hashlib.sha1(raw).hexdigest()==pin;p.write_bytes(raw)
 libs.append(str(p))
cp=os.pathsep.join(libs);java=Path('D:/SPUDZWARE/TOOLS/jdk17/bin');classes=tools/'classes';classes.mkdir(exist_ok=True)
subprocess.run([str(java/'javac.exe'),'-cp',cp,'-d',str(classes),str(R/'scripts/mobile-versions4036/PhoneClientAudit.java')],check=True)
bridge=R/'Build/mobile-hosting4020/android/generated/phone-sdl-context/assets/runtime/lwjgl34/android-lwjgl34.jar'
rows=[]
for row in json.loads((D/'CLIENTS.json').read_text()):
 prefix=D/row['minecraft'];p=subprocess.run([str(java/'java.exe'),'-Xmx192m','-cp',str(classes)+os.pathsep+cp,'PhoneClientAudit',str(bridge),row['file'],str(prefix)],capture_output=True,text=True);assert p.returncode==0,p.stderr
 missing=prefix.with_name(prefix.name+'-missing.tsv').read_text().splitlines();rows.append({'minecraft':row['minecraft'],'audit':p.stdout.strip(),'unresolvedSites':len(missing)})
 print(row['minecraft'],p.stdout.strip(),flush=True)
(D/'LINKAGE_AUDIT.json').write_text(json.dumps(rows,indent=2))
