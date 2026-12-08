"""Publisher metadata inventory; never installs, launches, or certifies gameplay.

Retain URL/hash receipts, reuse the recent immutable Minecraft metadata, and
exercise production resolvers separately with the recorded responses.
"""
from pathlib import Path
import concurrent.futures, datetime, hashlib, json, re, urllib.request

R = Path(__file__).resolve().parents[2]
D = R / 'Reports/loader-readiness'
S = D / 'upstream'
S.mkdir(parents=True, exist_ok=True)
inputs = {}

def fetch(url):
    key = hashlib.sha256(url.encode()).hexdigest()
    path = S / (key + '.json')
    receipt = path.with_suffix('.receipt.json')
    if path.is_file() and receipt.is_file():
        data = path.read_bytes()
        saved = json.loads(receipt.read_text())
        if saved.get('url') == url and saved.get('sha256') == hashlib.sha256(data).hexdigest():
            inputs[url] = str(path.relative_to(R))
            return json.loads(data)
    request = urllib.request.Request(url, headers={'User-Agent': 'SPUDZWARE loader compatibility audit', 'Accept': 'application/json'})
    with urllib.request.urlopen(request, timeout=30) as response:
        data = response.read(4 * 1024 * 1024 + 1)
    if len(data) > 4 * 1024 * 1024:
        raise ValueError('metadata exceeds production byte budget')
    value = json.loads(data)
    path.write_bytes(data)
    receipt.write_text(json.dumps({'url': url, 'sha256': hashlib.sha256(data).hexdigest(),
        'retrievedAtUtc': datetime.datetime.now(datetime.timezone.utc).isoformat()}, indent=2))
    inputs[url] = str(path.relative_to(R))
    return value

def newest(rows):
    stable = [r['loader']['version'] for r in rows if r['loader'].get('stable', not re.search(r'alpha|beta|snapshot|preview|rc', r['loader']['version'], re.I))]
    return max(stable, key=lambda v: tuple(int(n) for n in re.findall(r'\d+', v))) if stable else None

manifest = fetch('https://piston-meta.mojang.com/mc/game/version_manifest_v2.json')
forge_url = 'https://files.minecraftforge.net/net/minecraftforge/forge/maven-metadata.json'
forge = fetch(forge_url)
apis = {'fabric': 'https://meta.fabricmc.net/v2/versions/', 'quilt': 'https://meta.quiltmc.org/v3/versions/'}
games = {kind: {r['version'] for r in fetch(api + 'game')} for kind, api in apis.items()}
old = json.loads((R / 'Reports/compatibility-release4091/COMPATIBILITY_MATRIX.json').read_text())
old = {r['minecraftVersion']: r for r in old['versions']}
rows = []

def inspect(entry):
    mc = entry['id']
    result = {'minecraftVersion': mc, 'type': entry['type'], 'loaders': {},
        'gameplayVerifiedByThisAudit': False}
    previous = old.get(mc, {})
    for key in ('javaRequired', 'nativeGeneration', 'windowSystem', 'javaArm64Pinned'):
        result[key] = previous.get(key)
    for kind, api in apis.items():
        row = {'upstreamAvailable': mc in games[kind], 'gameplayVerified': False}
        if row['upstreamAvailable']:
            try:
                versions = fetch(api + 'loader/' + mc)
                version = newest(versions)
                row['latestStable'] = version
                row['versionCount'] = len(versions)
                if version:
                    profile = fetch(api + 'loader/' + mc + '/' + version + '/profile/json')
                    assert profile['inheritsFrom'] == mc
                    row.update(mainClass=profile['mainClass'], libraries=len(profile['libraries']), profileResolved=True)
                    selected = next(v for v in versions if v['loader']['version'] == version)
                    row['loaderMinimumJava'] = selected.get('launcherMeta', {}).get('min_java_version')
                else:
                    row['reason'] = 'No stable release; prerelease requires explicit selection'
            except Exception as exc:
                row.update(profileResolved=False, reason=str(exc))
        result['loaders'][kind] = row
    result['loaders']['forge'] = {'upstreamAvailable': bool(forge.get(mc)),
        'advertisedVersions': len(forge.get(mc, [])), 'installerVerified': False,
        'gameplayVerified': False}
    result['loaders']['neoforge'] = {**previous.get('loaders', {}).get('neoforge', {}),
        'availabilitySource': 'Recorded official NeoForge Maven metadata from the same day; production resolver tests validate exact mapping',
        'installerVerified': False, 'gameplayVerified': False}
    return result

# This covers every official entry. Stable profiles are fetched in full; snapshots
# and historical alpha/beta entries remain discovery-only, never silently verified.
stable = [e for e in manifest['versions'] if e['type'] == 'release']
with concurrent.futures.ThreadPoolExecutor(max_workers=3) as pool:
    for result in pool.map(inspect, stable):
        rows.append(result)
        print(result['minecraftVersion'], 'profile audit recorded', flush=True)
for entry in manifest['versions']:
    if entry['type'] == 'release':
        continue
    rows.append({'minecraftVersion': entry['id'], 'type': entry['type'],
        'loaders': {**{k: {'upstreamAvailable': entry['id'] in games[k], 'profileResolved': False} for k in apis},
            'forge': {'upstreamAvailable': bool(forge.get(entry['id']))},
            'neoforge': {'upstreamAvailable': None}}, 'gameplayVerifiedByThisAudit': False})
(D / 'INPUTS.json').write_text(json.dumps(inputs, indent=2))
summary = {'officialVersions': len(rows), 'stableVersions': len(stable),
    'resolvedStableProfiles': {k: sum(bool(r['loaders'][k].get('profileResolved')) for r in rows) for k in apis},
    'scope': 'Publisher discovery/profile checks only. No APK, device, processor or game execution. No new gameplay verification.'}
(D / 'MATRIX.json').write_text(json.dumps({'summary': summary, 'versions': rows}, indent=2))
print(json.dumps(summary, indent=2))
