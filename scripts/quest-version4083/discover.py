"""Public metadata audit only. No APK/device, world, account or runtime mutations.
Save exact source responses, including failures, and derive a non-certifying matrix.
"""
from pathlib import Path
import urllib.request,urllib.error,hashlib,json,datetime,concurrent.futures,csv,re
R=Path(__file__).resolve().parents[2]; D=R/'Reports/version-support4083'; S=D/'upstream';S.mkdir(parents=True,exist_ok=True)
AS=R/'native/shared/src/main/assets'
def fetch(key,url):
 p=S/(key+'.json');receipt=S/(key+'.receipt.json')
 if p.exists() and receipt.exists() and key.startswith('mc-') and json.loads(receipt.read_text()).get('url')==url:
  return json.loads(p.read_text(encoding='utf-8'))
 try:
  req=urllib.request.Request(url,headers={'User-Agent':'SPUDZWARE/4083 (local compatibility audit)','Accept':'application/json'})
  with urllib.request.urlopen(req,timeout=35) as resp:data=resp.read(16*1024*1024+1)
  if len(data)>16*1024*1024:raise ValueError('metadata budget exceeded')
  value=json.loads(data);p.write_bytes(data)
  receipt.write_text(json.dumps({'url':url,'sha256':hashlib.sha256(data).hexdigest(),'retrievedAtUtc':datetime.datetime.now(datetime.timezone.utc).isoformat()},indent=2))
  return value
 except Exception as e:
  receipt.write_text(json.dumps({'url':url,'unavailable':str(e)},indent=2));return None
manifest=fetch('mojang','https://piston-meta.mojang.com/mc/game/version_manifest_v2.json')
if not manifest:raise SystemExit('Cannot establish official version universe')
urls={
 'vivecraft':'https://api.modrinth.com/v2/project/wGoQDPN5/version?include_changelog=false',
 'fabric-games':'https://meta.fabricmc.net/v2/versions/game',
 'quilt-games':'https://meta.quiltmc.org/v3/versions/game',
 'forge':'https://files.minecraftforge.net/net/minecraftforge/forge/maven-metadata.json',
 'neoforge-project':'https://api.modrinth.com/v2/tag/loader',
}
with concurrent.futures.ThreadPoolExecutor(max_workers=3) as pool:
 futures={k:pool.submit(fetch,k,url) for k,url in urls.items()}
 feeds={k:f.result() for k,f in futures.items()}
# NeoForge authoritative Maven XML is retained verbatim, with no external entity processing.
neo_url='https://maven.neoforged.net/releases/net/neoforged/neoforge/maven-metadata.xml'
try:
 with urllib.request.urlopen(urllib.request.Request(neo_url,headers={'User-Agent':'SPUDZWARE/4083'}),timeout=35) as f:xml=f.read(4*1024*1024)
 assert b'<!DOCTYPE' not in xml and b'<!ENTITY' not in xml
 (S/'neoforge.xml').write_bytes(xml)
 (S/'neoforge.receipt.json').write_text(json.dumps({'url':neo_url,'sha256':hashlib.sha256(xml).hexdigest()},indent=2))
 neo=re.findall(r'<version>\s*([^<\s]+)\s*</version>',xml.decode())
except Exception as e:neo=None;(S/'neoforge.receipt.json').write_text(json.dumps({'url':neo_url,'unavailable':str(e)}))
entries=sorted(manifest['versions'],key=lambda x:datetime.datetime.fromisoformat(x['releaseTime'].replace('Z','+00:00')),reverse=True)
stable=[x for x in entries if x['type']=='release']
def version_meta(entry):
 value=fetch('mc-'+entry['id'],entry['url'])
 if value:
  raw=(S/('mc-'+entry['id']+'.json')).read_bytes()
  if hashlib.sha1(raw).hexdigest()!=entry['sha1'] or value.get('id')!=entry['id']:raise ValueError('Official metadata hash/identity mismatch: '+entry['id'])
 return entry['id'],value
with concurrent.futures.ThreadPoolExecutor(max_workers=3) as pool:metadata=dict(pool.map(version_meta,stable))
runtime=json.loads((AS/'spudzware-runtime.json').read_text());components=json.loads((AS/'quest-vivecraft-components.json').read_text())['components']
java={x['majorVersion']:x for x in runtime['javaRuntimes'] if x['abi']=='arm64-v8a'}
games=lambda name:None if feeds[name] is None else {x['version'] for x in feeds[name]}
fabric,quilt=games('fabric-games'),games('quilt-games')
vc=feeds['vivecraft']; rows=[]
for entry in entries:
 mc=entry['id'];m=metadata.get(mc); libs=[] if m is None else [x['name'] for x in m.get('libraries',[])]
 major=None if m is None else m.get('javaVersion',{}).get('majorVersion',8);selected=17 if major==16 else major
 lwjgl=next((x.split(':')[2] for x in libs if x.startswith('org.lwjgl:lwjgl:')),'2' if any(x.startswith('org.lwjgl.lwjgl:lwjgl:') for x in libs) else 'unknown')
 sdl=any(x.startswith('org.lwjgl:lwjgl-sdl:') for x in libs)
 generation='SDL3_LWJGL34' if sdl else 'GLFW_LWJGL34_VULKAN' if lwjgl.startswith('3.4.') else 'GLFW_LWJGL33' if lwjgl.startswith('3.3.') else 'GLFW_LWJGL32' if lwjgl.startswith('3.2.') else 'LEGACY_OR_UNKNOWN'
 reviewed=[x for x in components if mc in (x.get('minecraftVersions') if isinstance(x.get('minecraftVersions'),list) else [])]
 matches=None if vc is None else [x for x in vc if mc in x.get('game_versions',[]) and x.get('version_type')=='release' and x.get('project_id')=='wGoQDPN5']
 loaders={}
 for loader in ['vanilla','fabric','forge','neoforge','quilt']:
  upstream=True if loader=='vanilla' else None
  if loader=='fabric' and fabric is not None:upstream=mc in fabric
  if loader=='quilt' and quilt is not None:upstream=mc in quilt
  if loader=='forge' and feeds['forge'] is not None:upstream=bool(feeds['forge'].get(mc))
  if loader=='neoforge' and neo is not None:
   if mc=='1.20.1':upstream=None # Separate legacy net.neoforged:forge index not audited here.
   elif re.fullmatch(r'\d+(?:\.\d+)+',mc):
    p=mc.split('.');prefix=(p[1]+'.'+(p[2] if len(p)>2 else '0')+'.') if p[0]=='1' else mc+'.';upstream=any(x.startswith(prefix) for x in neo)
   else:upstream=False
  official=None if matches is None else sorted([x for x in matches if loader in x.get('loaders',[])],key=lambda x:x['date_published'],reverse=True)
  compatible=[x for x in reviewed if x.get('nativeLoader',loader)==loader and (loader in ['vanilla','fabric','quilt'] or x.get('nativeLoader')==loader)]
  blockers=[]
  if m is None:blockers.append('Per-version runtime metadata not audited' if entry['type']!='release' else 'Official runtime metadata unavailable')
  if selected is not None and selected not in java:blockers.append('No pinned Android ARM64 Java '+str(selected))
  if m is not None and generation=='LEGACY_OR_UNKNOWN':blockers.append('No implemented mobile legacy LWJGL/window generation')
  if upstream is False:blockers.append('No matching upstream loader metadata')
  if upstream is None:blockers.append('Loader availability unchecked/unavailable')
  if not compatible:blockers.append('No loader-specific reviewed Quest component/composition established in the current catalogue; upstream discovery and ABI validation still required')
  if compatible:blockers.append('Exact loader/dependency composition and installation require validation')
  blockers.append('Physical Quest verification pending')
  loaders[loader]={'upstreamAvailable':upstream,'officialVivecraft':None if official is None else [{'version':x['version_number'],'id':x['id'],'published':x['date_published'],'dependencies':x.get('dependencies',[])} for x in official], 'reviewedQuestComponents':[x['artifact'].get('version') for x in compatible], 'status':'UNSUPPORTED' if m is not None and (selected not in java or generation=='LEGACY_OR_UNKNOWN' or upstream is False) else 'UNTESTED','blockers':blockers}
 row={'minecraftVersion':mc,'type':entry['type'],'releaseTime':entry['releaseTime'],'officialUrl':entry['url'],'metadataSha1':entry.get('sha1'),'javaRequired':major,'javaSelected':selected,'javaRequirementSource':'Mojang javaVersion' if m and 'javaVersion' in m else 'Legacy default8 (metadata has no javaVersion)' if m else 'not audited','javaArm64Pinned':selected in java,'lwjgl':lwjgl,'windowSystem':'SDL3' if sdl else 'GLFW' if generation!='LEGACY_OR_UNKNOWN' else 'legacy/unknown','nativeGeneration':generation,'loaders':loaders,'physicalBaselineEvidence':'User confirmed4082 with1.21.11/Fabric0.19.5/Vivecraft1.21.11-1.3.7/Java21; this evidence does not certify other loaders or newer artifacts.' if mc=='1.21.11' else None}
 rows.append(row)
data={'retrievedAtUtc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'latest':manifest['latest'],'totalOfficial':len(entries),'stableCount':len(stable),'note':'Discovery is complete; metadata/installation/hardware validation are distinct. All stable version metadata is audited. Optional historical alpha/beta/snapshots are discoverable but runtime metadata is intentionally checked on demand. No device changes. Status is an audit result, not an installed-instance state.','versions':rows}
(D/'COMPATIBILITY_MATRIX.json').write_text(json.dumps(data,indent=2))
with (D/'COMPATIBILITY_MATRIX.csv').open('w',newline='',encoding='utf-8-sig') as f:
 w=csv.writer(f);w.writerow(['Minecraft','Type','Released','Java required','Java selected','LWJGL','Window','Loader','Upstream loader','Official Vivecraft','Reviewed Quest Vivecraft','Status','Blockers'])
 for row in rows:
  for loader,v in row['loaders'].items():w.writerow([row['minecraftVersion'],row['type'],row['releaseTime'],row['javaRequired'],row['javaSelected'],row['lwjgl'],row['windowSystem'],loader,v['upstreamAvailable'],'unknown' if v['officialVivecraft'] is None else '; '.join(x['version'] for x in v['officialVivecraft']),'; '.join(v['reviewedQuestComponents']),v['status'],'; '.join(v['blockers'])])
(D/'JAVA_RUNTIMES.json').write_text(json.dumps({'note':'Pinned Android builds in current runtime catalogue; existence is not fresh physical verification. No runtime downloaded/installed or globally changed. Java16 uses existing17 policy.','arm64':list(java.values())},indent=2))
print(json.dumps({'official':len(entries),'stable':len(stable),'latest':manifest['latest'],'26.3':next(x for x in rows if x['minecraftVersion']=='26.3')},indent=2))
