"""Prepare the publisher that can deliver 4045 to the installed 4043 app."""
import json
import shutil

from checkpoint import ROOT, REPORT, sha

prior = ROOT / 'Output/SPUDZWARE-Mobile-Meta-Update-Publisher-4044-4113'
out = ROOT / 'Output/SPUDZWARE-Mobile-Meta-Update-Publisher-4045-4113'
assert not out.exists(), 'Preserve a previously prepared publisher'
mobile = json.loads((REPORT / 'VERIFIED.json').read_text())
assert mobile['versionCode'] == 4045
prior_hashes = json.loads((prior / 'SHA256SUMS.json').read_text())
for name, expected in prior_hashes.items():
    assert (prior / name).resolve().is_relative_to(prior.resolve())
    assert sha(prior / name) == expected, name
    target = out / name
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(prior / name, target)
publisher = out / 'publisher/SPUDZWARE-APK-Publisher.ps1'
shutil.copy2(ROOT / 'serverpc/updater/publisher' / publisher.name, publisher)
catalog_file = out / 'publisher/apk-builds.json'
catalog = json.loads(catalog_file.read_text())
row = next(x for x in catalog['builds'] if x['platform'] == 'android')
for key in ('version', 'versionCode', 'packageId', 'signerSha256', 'sha256', 'size'):
    row[key] = mobile[key]
row['artifact'] = '../../Mobile-4045/SPUDZWARE Launcher Mobile.apk'
row['notes'] = (ROOT / 'Output/Mobile-4045/RELEASE-NOTES.txt').read_text(encoding='utf-8').strip()
catalog_file.write_text(json.dumps(catalog, indent=2), encoding='utf-8')
(out / 'README.txt').write_text(
    'SPUDZWARE Mobile + Meta Publisher\n\n'
    'Open OPEN SPUDZWARE APK PUBLISHER.vbs. Select Mobile, version 0.6.3 / 4045, and Stable. '
    'Leave Minimum version blank unless you explicitly want a version floor. '
    'This publisher sends 0.0.0 for a blank field so previously installed launchers can read the release.\n\n'
    'Click Upload APK, then Publish Update when ready. The existing policy retires older Mobile APKs only after '
    'the replacement is live. Windows and Meta are unaffected. Do not republish 0.6.2.\n\n'
    'Reopen the phone launcher to get its automatic update prompt, then approve Android installation. '
    'No uninstall, data clearing, new signing key or .sig file is needed. Saved encrypted credentials are reused locally.\n',
    encoding='utf-8')
hashes = {p.relative_to(out).as_posix(): sha(p) for p in out.rglob('*') if p.is_file()}
(out / 'SHA256SUMS.json').write_text(json.dumps(hashes, indent=2))
(REPORT / 'PUBLISHER-READY.json').write_text(json.dumps({
    'directory': str(out), 'entry': str(out / 'OPEN SPUDZWARE APK PUBLISHER.vbs'), 'version': mobile['version'],
    'sha256': mobile['sha256'], 'minimumVersionWhenBlank': '0.0.0', 'metaUnchanged': True,
    'opened': False, 'uploaded': False, 'published': False,
}, indent=2))
print(out)
