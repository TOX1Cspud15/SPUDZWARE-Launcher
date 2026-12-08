from pathlib import Path
import hashlib,importlib.util,json,shutil,zipfile
ROOT=Path(__file__).resolve().parents[2]
OUT=ROOT/'Output/SPUDZWARE-Mobile-Meta-Updater-Server-20261106'
OUT.mkdir(parents=True,exist_ok=True)
spec=importlib.util.spec_from_file_location('deploy',ROOT/'serverpc/updater/prepare_apk_updates.py');module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
content={name:(json.dumps({'schema':1,'enabled':True})+'\n').encode() if name=='apk-updates.json' else (ROOT/name).read_bytes() for name in module.TARGETS}
manifest={'schema':1,'previous':module.EXPECTED,'files':{name:hashlib.sha256(data).hexdigest() for name,data in content.items()}}
destination=OUT/'mobile-meta-updater-service.zip'
with zipfile.ZipFile(destination,'w',compression=zipfile.ZIP_DEFLATED) as z:
    for name,data in sorted(content.items()):z.writestr(name,data)
    z.writestr('MANIFEST.json',json.dumps(manifest,indent=2))
assert module.package(destination)==content
shutil.copyfile(ROOT/'serverpc/updater/prepare_apk_updates.py',OUT/'prepare_apk_updates.py')
(OUT/'README.txt').write_text('''SPUDZWARE Mobile + Meta updater server upgrade\n\nPrepared for the exact read-only inspected spudzware-windows-updater service.\nRequires separate approval before application. This package does not deploy itself.\n\nWhat changes:\n- Back up and replace only three updater source files plus its explicit APK flag.\n- Restart only spudzware-windows-updater on its existing image, mounts and port3310.\n- Preserve the Windows release registry and existing files/token.\n- Keep website, bridge, Cloudflare and Minecraft services untouched.\n- Add authenticated resumable uploads and Android/Quest public update checks.\n- No release is uploaded or published by deployment.\n\nThe script validates exact previous hashes, image and mounts; if checks fail it\nstops. A post-start failure rolls back only updater source from its backup,\nnever account/server/world or release data.\n\nAfter approval, in Windows PowerShell:\nscp "D:\\SPUDZWARE\\New\\Output\\SPUDZWARE-Mobile-Meta-Updater-Server-20261106\\prepare_apk_updates.py" "D:\\SPUDZWARE\\New\\Output\\SPUDZWARE-Mobile-Meta-Updater-Server-20261106\\mobile-meta-updater-service.zip" spud@10.0.0.170:\nif ($LASTEXITCODE -eq 0) { ssh -t spud@10.0.0.170 "sudo python3 ./prepare_apk_updates.py ./mobile-meta-updater-service.zip --apply" }\n\nRead-only preflight: omit --apply. Paste the result after running.\n''',encoding='utf-8')
(OUT/'SHA256SUMS.json').write_text(json.dumps({p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in OUT.iterdir() if p.is_file() and p.name!='SHA256SUMS.json'},indent=2),encoding='utf-8')
print(OUT)
