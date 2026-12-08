"""Deliver exact LGPL component sources and deltas, without launcher clones/caches."""
from pathlib import Path
import json,hashlib,shutil
root=Path(__file__).resolve().parents[2];dest=root/'Reports/quest-legacy4108';output=root/'Output/SPUDZWARE-QUEST-4108-COMPONENT-SOURCES';output.mkdir(exist_ok=True)
def sha(path):
    with Path(path).open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()
def retain(source,name):
    source=Path(source);target=output/name;target.parent.mkdir(parents=True,exist_ok=True)
    if target.exists():assert sha(target)==sha(source),'Do not overwrite delivered source: '+name
    else:shutil.copy2(source,target)
    return target
rows=json.loads((dest/'CORRESPONDING_SOURCE.json').read_text());prepared=json.loads((dest/'PREPARED_COMPONENTS.json').read_text())['components'];used={r['sourceVersion'] for r in prepared};index=[]
for item in rows:
    game=item['minecraftSource']
    if game not in used:continue
    archive=retain(item['archive'],'upstream/'+Path(item['archive']).name);patch=retain(item['patch'],'patches/'+Path(item['patch']).name)
    assert sha(archive)==item['archiveSha256'] and sha(patch)==item['patchSha256']
    index.append({'minecraftSource':game,'archive':str(archive.relative_to(output)),'archiveSha256':sha(archive),'patch':str(patch.relative_to(output)),'patchSha256':sha(patch),'changedFiles':item['changedFiles'],'license':'LGPL-3.0','components':[{'loader':r['loader'],'minecraftVersions':r['component']['minecraftVersions'],'sha256':r['component']['artifact']['checksum'],'compiledUpstreamSha256':r['compiledSha256']} for r in prepared if r['sourceVersion']==game]})
for name in ['package_components.py','build_platforms.py','InspectPlatformCalls.java']:
    retain(root/'scripts/quest-legacy4108'/name,'workflow/'+name)
for name in ['VrArchivePort.java','QuestTemporaryStopPatch.java','QuestStoppedFramePatch.java']:
    retain(root/'native/shared/src/main/java/net/spudzware/nativecore/runtime/vr'/name,'launcher-adaptation/'+name)
(output/'SOURCE_INDEX.json').write_text(json.dumps(index,indent=2))
(output/'README.md').write_text('''# Quest4108 corresponding component source

These are the exact original Vivecraft/QuestCraft LGPL-3.0 source archives,
plus the measured patches used for this batch. Each original archive retains
its copyright notices and LICENSE.md. No Minecraft game binaries, account
files, signing keys, launcher backups or build caches are included here.

For each SOURCE_INDEX.json record, extract its upstream archive and enter its
top-level source folder. Apply the matching patch with git apply. Use JDK21,
Gradle8.11.1, one worker and a768MiB Gradle heap. Enable the required platform
in settings.gradle and enabled_platforms, then run :fabric:remapJar,
:forge:remapJar or :neoforge:remapJar. The retained workflow/build_platforms.py
shows the exact isolated settings, task, CI flag and memory arguments used.
It reads the active project's Reports/quest-legacy4108/COMPONENT_SOURCES.json;
its source paths must be adjusted when reproducing elsewhere.

workflow/package_components.py documents deterministic adaptation: desktop
native payloads/signatures are removed, every other compiled entry and all
class bytes are retained, and source/license notices are added. The existing
launcher-adaptation sources document the already-used session adaptation at
installation. Its rendering/handoff method was preserved for this release.

The1.21.3 Android/OpenXR port starts from official Vivecraft1.21.3-1.2.5 and
ports the measured Android changes from the recorded1.21.4 QuestCraft source.
The1.21.6 and1.21.9 NeoForge variants use their actual game and NeoForge SDKs,
including the API corrections captured in their patches. Supported game
ranges are read from actual compiled mod metadata, not inferred from names.

Compilation and host checks are separate from headset testing. This source
package does not claim new versions or loaders are physically verified.
''',encoding='utf-8')
files=sorted(p for p in output.rglob('*') if p.is_file() and p.name!='SHA256SUMS.txt')
(output/'SHA256SUMS.txt').write_text(''.join(sha(p)+'  '+str(p.relative_to(output)).replace('\\','/')+'\n' for p in files))
print('Retained corresponding sources for',len(index),'compiled source families:',output)
