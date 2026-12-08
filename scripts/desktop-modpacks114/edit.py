from pathlib import Path
root=Path(__file__).resolve().parents[2]
def edit(name,old,new):
    p=root/name;s=p.read_text(encoding='utf-8');assert old in s,name;p.write_text(s.replace(old,new,1),encoding='utf-8')
edit('src/App.tsx','import { installLocalMod }','import { installNewModpack } from "./lib/pack-install";\nimport { installLocalMod }')
edit('src/App.tsx','const i=await run("Creating modpack instance",()=>api<Instance>("pack_begin",{path:chosen.path,name,...choices}));if(!i)return;navigate("instance",i.id);void run(`Installing ${name}`,()=>api<Instance>("pack_resume",{id:i.id}),"Modpack installed");','await installNewModpack({run,navigate},chosen.path,name,choices);')
edit('src/components/PackReview.tsx','if(!mc)return;let active=true;setLoading(true);','if(!mc||pinned)return;let active=true;setLoading(true);')
edit('src/components/PackReview.tsx','},[mc,loader,server]);','},[mc,loader,server,pinned]);')
edit('src/components/PackReview.tsx','const available=!!choice?.supported&&(loader==="vanilla"||!!version&&choice.versions.some(v=>v.version===version));','const available=pinned||!!choice?.supported&&(loader==="vanilla"||!!version&&choice.versions.some(v=>v.version===version));')
edit('src/components/PackReview.tsx',':"Review uploaded modpack"',':"Install modpack"')
edit('src/components/PackReview.tsx',':"Create new instance & import"',':"Install modpack"')
edit('src/components/PackReview.tsx','<Field label={server?"Server name"', '{!server&&!updating&&preview.minecraft&&preview.loader&&<Note>A new instance will be created automatically using this pack’s Minecraft version and loader. Your existing instances stay unchanged.</Note>}\n <Field label={server?"Server name"')
edit('src/components/PackReview.tsx','<Field label="Loader release"><select','<Field label="Loader release">{pinned?<input readOnly value={version}/>:<select')
edit('src/components/PackReview.tsx','{v.version}</option>)}</select></Field>}', '{v.version}</option>)}</select>}</Field>}')
