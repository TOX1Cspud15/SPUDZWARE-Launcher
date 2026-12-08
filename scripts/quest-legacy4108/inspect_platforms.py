"""Prove real FML entrypoints/platform forwarders without loading a game or native library."""
from pathlib import Path
import json,subprocess,os,hashlib
root=Path(__file__).resolve().parents[2];dest=root/'Reports/quest-legacy4108';build=root/'Build/quest-legacy4108/inspection';build.mkdir(exist_ok=True)
cache=Path('C:/Users/dmcgu/.gradle/caches/modules-2/files-2.1/org.ow2.asm');asm=os.pathsep.join(str(next((cache/name/'9.9').rglob('*.jar'))) for name in ['asm','asm-tree']);jdk=Path('D:/SPUDZWARE/TOOLS/jdk21/bin')
subprocess.run([str(jdk/'javac.exe'),'-J-Xmx128m','-cp',asm,'-d',str(build),str(root/'scripts/quest-legacy4108/InspectPlatformCalls.java')],check=True,capture_output=True)
sources=json.loads((dest/'COMPONENT_SOURCES.json').read_text());rows=json.loads((dest/'PREPARED_COMPONENTS.json').read_text())['components'];results=[]
for row in rows:
    if row['loader']=='fabric':continue
    source=Path(next(x['source'] for x in sources if x['minecraftSource']==row['sourceVersion']));raw_classes=source/'common/build/classes/java/main';assert raw_classes.is_dir()
    output=subprocess.check_output([str(jdk/'java.exe'),'-Xmx128m','-cp',str(build)+os.pathsep+asm,'InspectPlatformCalls',str(raw_classes),row['preparedJar'],row['loader']],text=True,encoding='utf-8',stderr=subprocess.STDOUT)
    assert 'genuineModEntrypoint=true' in output and 'gameOrNativeCodeExecuted=false' in output
    results.append({'minecraftSource':row['sourceVersion'],'loader':row['loader'],'result':output.strip(),'jarSha256':hashlib.sha256(Path(row['preparedJar']).read_bytes()).hexdigest(),'gameOrNativeCodeExecuted':False});print(row['sourceVersion'],row['loader'],'genuine entrypoint/platform forwarders passed',flush=True)
(dest/'PLATFORM_FORWARDER_CHECKS.json').write_text(json.dumps(results,indent=2))
