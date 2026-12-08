from pathlib import Path
import hashlib,json,subprocess
root=Path(__file__).resolve().parents[2]
expected={
 'Output/desktop-mod-import-0.4.11/SPUDZWARE-setup.exe':'104bf9534a13501da7f4a53f9436af8c28991e2bf2977666e44da34043109425',
 'Output/desktop-mod-import-0.4.11/SPUDZWARE launcher.exe':'09ea5b3b332e7f53bc811574fbaf4e2c4ba3e4695d44e552e93d38d4d3e356e5',
 'Output/desktop-ready-0.4.12/SPUDZWARE-setup.exe':'fe7081f508a83853da35334a8bbe544a9b16e79579aec3b406856cdf49155ba4',
 'Output/desktop-ready-0.4.12/SPUDZWARE launcher.exe':'ffebf832a6520c9b2f182a9545a4d1c93e526402ba8e4c6100a3791651d14de1',
 'Output/SPUDZWARE-Windows-Update-Publisher/builds/SPUDZWARE-setup.exe':'d14b7e59a26c0f16b195bd2b6ef2bad2f26dc769c1bab88b5f597c2a55d84099',
}
for name,digest in expected.items():
 with (root/name).open('rb') as stream:assert hashlib.file_digest(stream,'sha256').hexdigest()==digest,name
checks=[]
for version,name in [('0.4.12','Output/SPUDZWARE-Windows-Update-Publisher/builds/SPUDZWARE-setup-0.4.12.exe'),('0.4.11','Output/desktop-mod-import-0.4.11/SPUDZWARE-setup.exe'),('0.4.10','Output/SPUDZWARE-Windows-Update-Publisher/builds/SPUDZWARE-setup.exe')]:
 result=json.loads(subprocess.check_output(['node','scripts/verify_windows_update.mjs',str(root/name),str(root/(name+'.sig')),version],cwd=root,text=True))
 assert result['signatureVerified'];checks.append({'version':version,'setupPreserved':True,'signatureStillValid':True})
files=subprocess.check_output(['git','diff','--name-only','df60dce','--','native','android','crates/launcher-core/src/auth.rs','crates/launcher-core/src/minecraft.rs','crates/launcher-core/src/minecraft_token_pipe.rs','serverpc'],cwd=root,text=True).strip()
assert not files,files
record={'status':'passed','priorBuilds':checks,'artifactHashes':expected,'nativeAndroidQuestSourcesChanged':False,'authenticationJvmArgumentsAndGraphicsChanged':False,'liveServiceSourcesChanged':False,'scope':'Public delivery hashes/signatures and Git source boundaries only; no user account or signing-key contents read'}
(root/'Reports/desktop-speed0413/PRESERVED.json').write_text(json.dumps(record,indent=2),encoding='utf-8')
print(json.dumps(record,indent=2))
