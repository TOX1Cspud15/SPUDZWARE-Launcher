"""Small, public-only deployment input. Does not access or deploy to ServerPC."""
from pathlib import Path
import hashlib,json,shutil,zipfile

root=Path(__file__).resolve().parents[1]
out=root/'Output/SPUDZWARE-Windows-Updater-Server'
out.mkdir(exist_ok=True)
names=['serverpc/updater/windows-service.mjs','serverpc/updater/update-center.mjs',
       'serverpc/updater/release-policy.mjs','scripts/prepare_launcher_release.mjs',
       'src-tauri/tauri.conf.json']
manifest={'files':{name:hashlib.sha256((root/name).read_bytes()).hexdigest() for name in names}}
bundle=out/'windows-updater-service.zip'
with zipfile.ZipFile(bundle,'w',zipfile.ZIP_DEFLATED) as archive:
    for name in names:archive.write(root/name,name)
    archive.writestr('DEPLOYMENT_MANIFEST.json',json.dumps(manifest,indent=2))
shutil.copy2(root/'serverpc/updater/prepare_windows_service.py',out/'prepare_windows_service.py')
(out/'README.txt').write_text('''SPUDZWARE WINDOWS UPDATER - SERVER INTEGRATION

PREPARED LOCALLY ONLY. Separate user approval required before live --apply/activation.

Uses the exact already-running Node image ed7aef5659401031bf96464a2c729641fa28f0716cdb85e0f97a8385f9e71f70.
No image downloads/builds, website rebuilds or existing-container changes.
Creates only spudzware-windows-updater, with read-only application filesystem and loopback3310 listener.
Dedicated storage: /home/spudz/Desktop/SPUDZWAREdata/windows-updater
Public program and protected token: /home/spudz/spudzware-windows-updater
Secret value stays out of deployment output and chat. It is separate from the Windows signing key.

Guarded script verifies exact source hashes, existing image/dependencies/container states, free3310,
Cloudflare config validation, isolated updater readiness and publisher authentication.
Refuses existing target folders/container instead of replacing them. Keep failed deployment diagnostics.
Preview (sudo python3 prepare_windows_service.py windows-updater-service.zip) only reads runtime metadata
and validates a temporary Cloudflare candidate, removed afterward. No container or config changes.
--apply starts only the new service, creates its own directories/token, saves a protected original
Cloudflare backup and inserts updater-only routing. It NEVER restarts cloudflared or existing services.
After inspecting its successful output, the approved activation is restarting only cloudflared.service.

Route: api.spudzware.net/api/launcher/update and subpaths -> http://127.0.0.1:3310.
Non-Windows public checks and old artifact requests proxy to the existing Node3300 backend.
Other website/auth/hosting/backend domain/Minecraft routes retain exact existing route selection.
Seven local backend tests are NOT a substitute for real Cloudflare/Docker/user verification.

ROLLBACK (separate approval if not already within the approved deployment recovery):
Read DEPLOYMENT.json in the new program root to identify exact backup path and owned container ID.
Verify current config matches newConfigSha256; restore only that protected config and restart only
cloudflared.service. Stop only the newly created updater container if necessary. Keep update files,
the private publisher token and deployment records for recovery; do not delete or rotate accounts/data.
Never run docker compose down or restart/replace the Minecraft/router/bridge/website containers.

No updates are uploaded or published by this deployment. Publishing remains an explicit GUI action.
0.4.10 is offered only to older clients. Newer releases need a new exact compiled version/signature.
''',encoding='utf-8')
proof={file.name:hashlib.sha256(file.read_bytes()).hexdigest() for file in out.iterdir() if file.is_file() and file.name!='SHA256SUMS.json'}
(out/'SHA256SUMS.json').write_text(json.dumps(proof,indent=2),encoding='utf-8')
print(json.dumps({'folder':str(out),'bundle':str(bundle),'files':len(names),'privateKeyIncluded':False,'liveApplied':False},indent=2))
