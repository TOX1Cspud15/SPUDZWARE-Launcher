"""Fresh public source/recipe inventory for the ten requested Quest releases."""
from pathlib import Path
import urllib.request,urllib.parse,json,hashlib,datetime
root=Path(__file__).resolve().parents[2];dest=root/'Reports/quest-legacy4108';dest.mkdir(parents=True,exist_ok=True)
targets=['1.21.10','1.21.9','1.21.8','1.21.7','1.21.6','1.21.5','1.21.4','1.21.3','1.21.2','1.21.1']
sources={}
def get(name,url):
    try:
        request=urllib.request.Request(url,headers={'User-Agent':'SPUDZWARE-Quest-compatibility/4108','Accept':'application/vnd.github+json' if 'api.github.com' in url else 'application/json'})
        with urllib.request.urlopen(request,timeout=35) as response:raw=response.read(12*1024*1024+1)
        assert len(raw)<=12*1024*1024;data=json.loads(raw);(dest/(name+'.json')).write_bytes(raw)
        sources[name]={'url':url,'sha256':hashlib.sha256(raw).hexdigest(),'bytes':len(raw)};return data
    except Exception as error:sources[name]={'url':url,'error':str(error)};print(name,type(error).__name__,flush=True);return None
branches=get('QUESTCRAFT_BRANCHES','https://api.github.com/repos/QuestCraftPlusPlus/VivecraftMod/branches?per_page=100') or []
releases=get('QUESTCRAFT_RELEASES','https://api.github.com/repos/QuestCraftPlusPlus/VivecraftMod/releases?per_page=100') or []
for game in ['1.21.3','1.21.2']:
    query=urllib.parse.urlencode({'game_versions':json.dumps([game]),'loaders':json.dumps(['fabric'])})
    get('VIVECRAFT_'+game,'https://api.modrinth.com/v2/project/wGoQDPN5/version?'+query)
index=get('MOJANG_INDEX','https://piston-meta.mojang.com/mc/game/version_manifest_v2.json')
if index:
    entries={row['id']:row for row in index['versions']}
    for game in targets:
        row=entries[game];data=get('MC_'+game,row['url']);raw=(dest/('MC_'+game+'.json')).read_bytes();assert hashlib.sha1(raw).hexdigest()==row['sha1']
        sources['MC_'+game]['sha1']=row['sha1']
profiles=json.loads((root/'native/quest/src/main/assets/quest-vr-profiles.json').read_text())['profiles']
components=json.loads((root/'native/quest/src/main/assets/quest-vivecraft-components.json').read_text())['components']
inventory=[]
for game in targets:
    inventory.append({'minecraft':game,'profiles':[{'loader':r['loaderType'],'loaderVersion':r['loaderVersion'],'vivecraft':r['questVivecraft'].get('version'),'artifact':r['questVivecraft'].get('asset',r['questVivecraft'].get('url'))} for r in profiles if r['minecraftVersion']==game],
        'components':[{'versions':r['minecraftVersions'],'nativeLoader':r.get('nativeLoader'),'bootstrap':r.get('bootstrap'),'version':r['artifact'].get('version'),'assetOrUrl':r['artifact'].get('asset',r['artifact'].get('url'))} for r in components if game in r['minecraftVersions']]})
record={'fetchedUtc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'targets':targets,'loaders':['fabric','forge','neoforge','quilt'],'sources':sources,'inventory':inventory,'relevantBranches':[r for r in branches if any(v in r['name'] for v in targets)],'relevantReleases':[{'tag':r['tag_name'],'assets':[{'name':a['name'],'url':a['browser_download_url'],'size':a['size'],'digest':a.get('digest')} for a in r['assets']]} for r in releases if any(v in r['tag_name'] for v in targets)]}
(dest/'UPSTREAM_INVENTORY.json').write_text(json.dumps(record,indent=2))
print('Recorded',len(targets),'game versions;',len(sources),'public responses; relevant OpenXR branches:',[r['name'] for r in record['relevantBranches']],flush=True)
print('Relevant fork release tags:',[r['tag'] for r in record['relevantReleases']],flush=True)
