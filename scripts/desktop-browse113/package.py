"""Verify the Windows browse/install candidate; never install, upload or publish it."""
from pathlib import Path
import hashlib, json, re, shutil, struct, subprocess, sys

root = Path(__file__).resolve().parents[2]
report = root / 'Reports/desktop-browse113'
version = '1.1.3'

def sha(path):
    with Path(path).open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()

before = json.loads((report/'SOURCE-BEFORE.json').read_text(encoding='utf-8'))
new_source = {'crates/launcher-core/src/game_performance.rs',
              'src/components/GameOptimization.tsx', 'src/lib/background-work.ts', 'src/lib/project-install.ts'}
names = set(before['files']) | new_source
if len(sys.argv) > 1 and sys.argv[1] == 'checkpoint':
    result = {'head': subprocess.check_output(['git','rev-parse','HEAD'], cwd=root, text=True).strip(),
              'version': version, 'source': {name:sha(root/name) for name in sorted(names)}}
    (report/'SOURCE-CHECKPOINT.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
    print(f'Frozen {len(names)} production inputs for {version}')
    sys.exit(0)

for mode in ('ui-build','build'):
    assert json.loads((report/(mode+'.json')).read_text())['exitCode'] == 0, mode
for name in ('UI-TESTS','VISUAL-CHECK','PUBLIC-UI-CHECKS'):
    assert json.loads((report/(name+'.json')).read_text())['status'] == 'passed', name
assert json.loads((report/'UI-TESTS.json').read_text())['scenarioCount'] == 13

frozen = json.loads((report/'SOURCE-CHECKPOINT.json').read_text())
for name, digest in frozen['source'].items():
    assert sha(root/name) == digest, 'Source changed after checks: '+name
protected = json.loads((report/'PRESERVED.json').read_text(encoding='utf-8-sig'))
for name, digest in protected.items():
    assert sha(root/name) == digest, 'Preserved file changed: '+name

# Compare to the actual dirty source at task entry, not an older Git baseline.
config = json.loads((root/'src-tauri/tauri.conf.json').read_text())
previous = json.loads((report/'before/src-tauri/tauri.conf.json').read_text())
assert config['version'] == version
previous['version'] = version
assert config == previous, 'Application/updater/graphics configuration changed'
for name in ('Cargo.toml','src-tauri/src/main.rs','src-tauri/src/startup_profile.rs','crates/launcher-core/src/lib.rs','crates/launcher-core/src/minecraft.rs','crates/launcher-core/src/model.rs','crates/launcher-core/src/game_performance.rs'):
    assert sha(root/name) == before['files'][name], name
for path in ('package.json','package-lock.json','src/lib/release-notes.json'):
    assert json.loads((root/path).read_text())['version'] == version, path
lock = json.loads((root/'package-lock.json').read_text())
previous_lock = json.loads((report/'before/package-lock.json').read_text())
previous_lock['version'] = version
previous_lock['packages']['']['version'] = version
assert lock == previous_lock, 'NPM dependency metadata changed'
for path in ('crates/launcher-core/Cargo.toml','src-tauri/Cargo.toml'):
    assert (root/path).read_bytes() == (report/'before'/path).read_bytes().replace(b'version = "1.1.2"',b'version = "1.1.3"'), path
previous_cargo = (report/'before/Cargo.lock').read_text()
for package in ('launcher-core','spudzware-launcher'):
    previous_cargo = previous_cargo.replace(f'name = "{package}"\nversion = "1.1.2"',f'name = "{package}"\nversion = "1.1.3"')
assert (root/'Cargo.lock').read_text() == previous_cargo, 'Rust dependency lock changed'
assert 'Finished `release` profile' in (report/'build.log').read_text()

release = root/'Build/desktop-launch-fix/cargo/release'
app = release/'spudzware-launcher.exe'
setup = release/f'bundle/nsis/SPUDZWARE launcher_{version}_x64-setup.exe'
data = app.read_bytes()
pe = struct.unpack_from('<I',data,0x3c)[0]
assert data[:2] == b'MZ' and data[pe:pe+4] == b'PE\0\0'
assert struct.unpack_from('<H',data,pe+4)[0] == 0x8664
assert struct.unpack_from('<H',data,pe+24+68)[0] == 2
assert b'__test_available_ram_mb' not in data
metadata = json.loads(subprocess.check_output(['powershell.exe','-NoProfile','-Command',
    f"@('{app}','{setup}') | ForEach-Object {{ (Get-Item -LiteralPath $_).VersionInfo | Select-Object FileVersion,ProductVersion }} | ConvertTo-Json -Compress"], text=True))
assert all(row['ProductVersion'] == version for row in metadata)
javascript = '\n'.join(p.read_text(encoding='utf-8') for p in (root/'dist/assets').glob('*.js'))
assert all(term in javascript for term in ('All versions · No filter','Choose an instance','Installed','Installing…','Minecraft started'))
assert 'Enable development override' not in javascript

out = root/f'Output/desktop-ready-{version}'
out.mkdir(exist_ok=True)
files = []
for source, name in ((app,'SPUDZWARE launcher.exe'),(setup,'SPUDZWARE-setup.exe')):
    destination = out/name
    if destination.exists():
        assert sha(destination) == sha(source), 'Never replace delivered bytes'
    else:
        shutil.copy2(source,destination)
    files.append({'path':str(destination),'bytes':destination.stat().st_size,'sha256':sha(destination)})
notes = json.loads((root/'src/lib/release-notes.json').read_text(encoding='utf-8'))
(out/'RELEASE-NOTES.txt').write_text(notes['notes']+'\n',encoding='utf-8')
(out/'SHA256SUMS.txt').write_text(''.join(f"{f['sha256']}  {Path(f['path']).name}\n" for f in files),encoding='utf-8')
(out/'README.txt').write_text('''SPUDZWARE for Windows 1.1.3 - Easier mod browsing and installation

Discover starts with All versions / No filter, independently of the instance
selected on Home. Choose an instance in Filter for instance to narrow results
by Minecraft version and loader. Clear it to browse the full catalogue again.
Browsing does not select a different instance on Home.

With no browse filter, Install asks where to install the project. Compatible
releases are fetched for that target before its dependency plan is prepared.
No incompatible version is silently installed. The existing reviewed-download,
hash, backup, stopped-instance and compatibility checks remain in the backend.

Installation keeps the review visible with Installing and blocks duplicate
clicks. Success returns to Installed with its target instance shown; the card
also displays Installed. Failures stay in review with retry. Installed state is
scoped to the target instance, recognises disabled mods, and updates on refresh.
You can choose another target to install the same project elsewhere.
Modpacks retain their separate new-instance preview/import workflow.
Shaders and resource packs share the improved target chooser.

Only the desktop frontend, Windows version/release notes and build helpers
changed. Rust mod installation, game launch/authentication/rendering and native
phone/Quest source/releases were preserved. Previous deliveries remain intact.
This is a signed local candidate, not an installed/published release.

The earlier actual Windows close/reopen issue remains an unresolved release
gate. This update does not fix or verify that issue or the reported Avast
detection. Do not advertise it as antivirus-cleared or publish before the
remaining release checks. Automated browser tests use an isolated bridge;
no real account, instance, mod download, game or server was accessed.

See Reports/desktop-browse113 for source snapshots, checks and build evidence.
The .sig is a Tauri updater signature, not an Authenticode certificate.
''',encoding='utf-8')

result = {'version':version,'status':'local-candidate','files':files,'embeddedVersions':metadata,
          'protectedFilesVerified':len(protected),'browseFilterDefaultOff':True,'installationSuccessStateVerified':True,'graphicsPreserved':True,
          'testsPassed':True,'physicalGameplayTested':False,'fpsImprovementMeasured':False,
          'previousReopenGatePassed':False,'installed':False,'uploaded':False,'published':False}
(report/'ARTIFACT.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
print(json.dumps(result,indent=2))
