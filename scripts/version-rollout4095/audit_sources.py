"""Fetch small, pinned upstream source inputs; never alter a runtime binary."""
from pathlib import Path
import concurrent.futures, datetime, hashlib, json, urllib.request

ROOT = Path(__file__).resolve().parents[2]
REPORT = ROOT / 'Reports/version-rollout4095'
OUT = REPORT / 'upstream-source'
OUT.mkdir(parents=True, exist_ok=True)
branches = json.loads((REPORT / 'quest_branches.json').read_text())
paths = ['gradle.properties', 'fabric/src/main/resources/fabric.mod.json',
         'common/src/main/java/org/vivecraft/client_vr/provider/openxr/DeviceCompat.java',
         'LICENSE', 'README.md']

def fetch(item):
    branch, path = item
    sha = branch['commit']['sha']
    url = f'https://raw.githubusercontent.com/QuestCraftPlusPlus/VivecraftMod/{sha}/{path}'
    target = OUT / (branch['name'].replace('/', '_') + '--' + path.replace('/', '_'))
    row = {'branch': branch['name'], 'commit': sha, 'path': path, 'url': url,
           'checkedAt': datetime.datetime.now(datetime.timezone.utc).isoformat()}
    try:
        if target.is_file():
            data = target.read_bytes()
        else:
            with urllib.request.urlopen(urllib.request.Request(url, headers={'User-Agent': 'SPUDZWARE-source-audit'}), timeout=25) as response:
                data = response.read(1024 * 1024 + 1)
            if len(data) > 1024 * 1024:
                raise ValueError('Oversized source input')
            target.write_bytes(data)
        row.update(status='SOURCE_READ', bytes=len(data), sha256=hashlib.sha256(data).hexdigest(), local=str(target))
    except Exception as error:
        row.update(status='UNAVAILABLE', reason=str(error))
    return row

selected = [branch for branch in branches if branch['name'].lower().startswith('openxr')]
with concurrent.futures.ThreadPoolExecutor(max_workers=3) as pool:
    rows = list(pool.map(fetch, [(branch, path) for branch in selected for path in paths]))
(REPORT / 'SOURCE_AUDIT.json').write_text(json.dumps(rows, indent=2))
for branch in selected:
    prefix = branch['name'].replace('/', '_') + '--'
    properties = OUT / (prefix + 'gradle.properties')
    if properties.is_file():
        lines = [s for s in properties.read_text().splitlines() if any(key in s.lower() for key in ['minecraft_version', 'mc_version', 'minecraft_range', 'forge_version', 'neoforge_version']) and not s.startswith('#')]
        print(branch['name'] + ': ' + '; '.join(lines))
print(f'{sum(row["status"] == "SOURCE_READ" for row in rows)}/{len(rows)} source files read')
