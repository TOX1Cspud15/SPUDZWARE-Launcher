from pathlib import Path
import shutil,json,hashlib
root=Path(__file__).resolve().parents[2];report=root/'Reports/desktop-boot115'
p=root/'index.html';s=p.read_text(encoding='utf-8');old=s[s.index('.boot-visual{'):s.index('</style>')]
new='.boot-visual{position:relative;width:290px;max-width:65vw;aspect-ratio:1;margin:0 auto 32px;overflow:hidden;background:transparent}.boot-visual img{display:block;width:100%;height:100%;object-fit:contain}.boot-visual img[hidden]{display:none}.boot-visual video{position:absolute;inset:0;width:100%;height:100%;object-fit:cover;transform:scale(1.6875);mix-blend-mode:screen;filter:hue-rotate(-16deg) saturate(.75)}.boot-visual video[hidden]{display:none}@media(max-height:700px){.boot-visual{width:205px;margin-bottom:16px}}@media(prefers-reduced-motion:reduce){.boot-visual video{display:none}.boot-visual img[hidden]{display:block}}'
s=s.replace(old,new).replace('<img src="/spudzware-boot.svg" alt="SPUDZWARE"/>','<img hidden src="/spudzware-boot.svg" alt="SPUDZWARE"/>').replace(' poster="/spudzware-boot.svg"','');p.write_text(s,encoding='utf-8')
p=root/'public/boot-guard.js';s=p.read_text(encoding='utf-8');before=report/'before/public/boot-guard.js';before.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(p,before)
s=s.replace('video.hidden=true;','video.hidden=true;if(video.previousElementSibling)video.previousElementSibling.hidden=false;');p.write_text(s,encoding='utf-8')
# Reuse existing bounded build tooling and retain the previous report/output.
for name in ('run.py','finish.ps1'):
    s=(root/'scripts/desktop-modpacks114'/name).read_text(encoding='utf-8-sig').replace('desktop-modpacks114','desktop-boot115').replace('1.1.4','1.1.5')
    (root/'scripts/desktop-boot115'/name).write_text(s,encoding='utf-8')
protected={}
allowed={'src/components/StartupVisual.tsx','src/quality.css','index.html','public/boot-guard.js','package.json','package-lock.json','Cargo.lock','crates/launcher-core/Cargo.toml','src-tauri/Cargo.toml','src-tauri/tauri.conf.json','src/lib/release-notes.json'}
for name,value in json.loads((root/'Reports/desktop-modpacks114/SOURCE-CHECKPOINT.json').read_text()).items():
    if name not in allowed:
        p=root/name
        assert hashlib.sha256(p.read_bytes()).hexdigest()==value,name
        protected[name]=value
for name in ('SPUDZWARE-setup.exe','SPUDZWARE-setup.exe.sig','SPUDZWARE launcher.exe'):
    p=root/'Output/desktop-ready-1.1.4'/name;protected[p.relative_to(root).as_posix()]=hashlib.sha256(p.read_bytes()).hexdigest()
(report/'PRESERVED.json').write_text(json.dumps(protected,indent=2),encoding='utf-8')
