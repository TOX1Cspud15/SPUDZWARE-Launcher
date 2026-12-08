"""Verify the opt-in Windows candidate; never install, upload or publish it."""
from pathlib import Path
import hashlib, json, re, shutil, struct, subprocess, sys

root = Path(__file__).resolve().parents[2]
report = root / 'Reports/desktop-performance112'
version = '1.1.2'

def sha(path):
    with Path(path).open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()

before = json.loads((report/'SOURCE-BEFORE.json').read_text(encoding='utf-8'))
new_source = {'crates/launcher-core/src/game_performance.rs',
              'src/components/GameOptimization.tsx', 'src/lib/background-work.ts'}
names = set(before['files']) | new_source
if len(sys.argv) > 1 and sys.argv[1] == 'checkpoint':
    result = {'head': subprocess.check_output(['git','rev-parse','HEAD'], cwd=root, text=True).strip(),
              'version': version, 'source': {name:sha(root/name) for name in sorted(names)}}
    (report/'SOURCE-CHECKPOINT.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
    print(f'Frozen {len(names)} production inputs for {version}')
    sys.exit(0)

for mode in ('core-tests','app-tests','hosting-memory-test','ui-build','build'):
    assert json.loads((report/(mode+'.json')).read_text())['exitCode'] == 0, mode
for name, count in (('core-tests',226),('app-tests',14),('hosting-memory-test',1)):
    assert re.search(rf'test result: ok\. {count} passed; 0 failed;',
                     (report/(name+'.log')).read_text()), name
for name in ('UI-TESTS','VISUAL-CHECK','PUBLIC-UI-CHECKS'):
    assert json.loads((report/(name+'.json')).read_text())['status'] == 'passed', name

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
for name in ('Cargo.toml','src-tauri/src/main.rs','src-tauri/src/startup_profile.rs'):
    assert sha(root/name) == before['files'][name], name
for path in ('package.json','package-lock.json','src/lib/release-notes.json'):
    assert json.loads((root/path).read_text())['version'] == version, path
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
assert all(term in javascript for term in ('Experimental game optimization','Automatic memory target','Minecraft started'))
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
(out/'README.txt').write_text('''SPUDZWARE for Windows 1.1.2 - Experimental game optimization candidate

Settings > Minecraft > Enable experimental game optimization > Save settings.
Off by default, including existing installations. Disable and save to return
to the normal launch memory policy. Memory changes apply next Minecraft launch.

The main switch reduces launcher panel polling and pauses UI animation in the
background, removes unused log notifications while preserving redacted logs,
and starts Java with a smaller heap that can grow to the existing saved limit.
Automatic memory target is a separate, optional switch; it may lower the maximum
heap within that saved limit. Preview shows the launcher's heap defaults and
notes when custom memory arguments take priority over them.
Custom heap flags and desktop VR retain their existing launch memory settings.
No graphics, shader, mod, world, OS priority, affinity or collector changes.

This is experimental. A heap limit is not total process memory. Lower memory
can increase garbage collection; large packs may need their manual ceiling.
No Minecraft FPS or latency improvement has been measured for this candidate.
Turn it off if a particular instance performs worse.

Local automated/UI checks are recorded in Reports/desktop-performance112.
The previous Windows close/reopen failure remains a release gate: this task
does not claim to fix it. Actual Windows reopening and an in-game comparison
are still required before publication. No installer is applied by packaging,
signing or opening the Publisher. Upload and publish are separate actions.
Accounts, instances, worlds, settings, protected releases and phone/Quest
source/native libraries are preserved. The .sig is a Tauri updater signature.
''',encoding='utf-8')
result = {'version':version,'status':'local-candidate','files':files,'embeddedVersions':metadata,
          'protectedFilesVerified':len(protected),'defaultOff':True,'graphicsPreserved':True,
          'testsPassed':True,'physicalGameplayTested':False,'fpsImprovementMeasured':False,
          'previousReopenGatePassed':False,'installed':False,'uploaded':False,'published':False}
(report/'ARTIFACT.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
print(json.dumps(result,indent=2))
