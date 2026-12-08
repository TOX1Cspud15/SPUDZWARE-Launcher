"""Report exact changes against original 0.4.0 and latest Accounts continuation."""
from pathlib import Path
import hashlib
import json
import os

root = Path(__file__).resolve().parents[1]
baseline_path = root / "tests/source-auth-updater-baseline-sha256.json"
baseline = json.loads(baseline_path.read_text())
continuation = json.loads((root / "tests/source-auth-updater-continuation-baseline-sha256.json").read_text())
report = root / "FILES_CHANGED.md"
report.touch(exist_ok=True)
excluded = {"node_modules", "target", "dist", ".git", "release", "live-data", "native-data", "probe-data", "artifacts", "__pycache__"}
files = {}
for directory, folders, names in os.walk(root):
    folders[:] = [name for name in folders if name not in excluded and not name.startswith(".serverpc-harness-")]
    for name in names:
        path = Path(directory) / name
        if name == ".env" or name.startswith(".env.") or path.suffix in {".key", ".pem", ".p12", ".pfx", ".log", ".tsbuildinfo", ".sqlite", ".db"}:
            continue
        files[path.relative_to(root).as_posix()] = hashlib.sha256(path.read_bytes()).hexdigest()
missing = sorted((set(baseline) | set(continuation)) - set(files))
if missing:
    raise SystemExit("Original/continuation source paths missing: " + ", ".join(missing))
modified = sorted(path for path in baseline if files[path] != baseline[path])
added = sorted(set(files) - set(baseline))
roles = {
    "crates/launcher-core/src/auth.rs": "Bounded auth responses, credential commits and registration-aware refresh",
    "crates/launcher-core/src/microsoft_pkce.rs": "Shared public-client configuration and cancellable network/credential boundary",
    "crates/launcher-core/src/storage.rs": "Preserved publisher-ID defaulting and matching authority",
    "crates/launcher-core/src/model.rs": "Backward-compatible Microsoft audience setting",
    "crates/launcher-core/src/lib.rs": "Public configuration/bootstrap metadata, bounded logout and shared cancellation API",
    "crates/launcher-core/src/launcher_update.rs": "Existing manifest validation, public verification and release-state fixtures",
    "crates/launcher-core/src/spudzware_account.rs": "Updater-specific 404/204 response handling; service APIs retained",
    "crates/launcher-core/Cargo.toml": "Existing locked public verification/date dependencies",
    "Cargo.lock": "Two launcher-core dependency entries; locked package versions preserved",
    "src-tauri/src/updater.rs": "Official SDK download, verification, cancellation, prepared update and guarded installation",
    "src-tauri/src/main.rs": "Updater download/cancel/install command arguments",
    "src-tauri/tauri.conf.json": "Supplied public key, signed-version requirement and signed-release artifact generation",
    "src/components/LauncherUpdates.tsx": "Release states, cancellable download and explicit hosting installation choices",
    "src/components/SignIn.tsx": "Preserved Accounts setup action, public defaults and protected credential commit",
    "src/pages/Settings.tsx": "Microsoft public registration/audience controls",
    "src/App.tsx": "Previously saved Accounts navigation/selected-instance fixes; unchanged from latest continuation",
    "src/lib/types.ts": "Public publisher configuration and audience types",
    "src/lib/hosting.ts": "Updater prepared/status metadata types",
    "package.json": "Focused updater interface test command; application/dependency versions retained",
    ".github/workflows/windows-build.yml": "Manual development installer override; publisher private key stays off CI",
    ".gitignore": "Exclude signing-key/certificate files",
}
def reason(path):
    if path in roles:
        return roles[path]
    if path.endswith(".md"):
        return "Current guide/evidence or historical-report notice"
    if path.startswith("tests/"):
        return "Focused fixture or current verification output; original paths retained"
    if path.startswith("scripts/"):
        return "Publisher preparation, source preservation or current release packaging"
    return "Review the current source against the included hash checkpoint"

preserved = (
    "crates/launcher-core/src/loaders.rs", "crates/launcher-core/src/server_loaders.rs",
    "crates/launcher-core/src/pack_workflow.rs", "crates/launcher-core/src/packs.rs",
    "crates/launcher-core/src/mods.rs", "crates/launcher-core/src/local_host.rs",
    "crates/launcher-core/src/local_server.rs", "crates/launcher-core/src/local_host_agent.rs",
    "crates/launcher-core/src/spudzware_link.rs", "crates/launcher-core/src/password_recovery.rs",
    "crates/launcher-core/src/minecraft.rs", "crates/launcher-core/src/java.rs",
    "crates/launcher-core/src/worlds.rs", "crates/launcher-core/src/vr.rs",
    "src/pages/Servers.tsx", "src-tauri/capabilities/main.json",
)
for path in preserved:
    if files[path] != baseline[path]:
        raise SystemExit("Unrelated feature source changed: " + path)
if files["src/App.tsx"] != continuation["src/App.tsx"]:
    raise SystemExit("The latest Accounts navigation/selected-instance continuation changed")
lines = [
    "# Exact files changed — 0.4.0 authentication/updater follow-up", "",
    "Compared with the original 0.4.0 release hash checkpoint in `tests/source-auth-updater-baseline-sha256.json`. The newest saved Accounts continuation is independently recorded in `tests/source-auth-updater-continuation-baseline-sha256.json`. Build/dependency/cache directories and secrets are excluded using source-package rules.", "",
    f"Original release files: **{len(baseline)}**. Modified: **{len(modified)}**. Unchanged: **{len(baseline)-len(modified)}**. Added: **{len(added)}**. Removed: **0**.", "",
    f"All **{len(continuation)}** latest-continuation paths are also retained. `src/App.tsx` matches that newest continuation exactly. No older release replaces the current project.", "",
    "Existing fixture scripts replace their standard result paths when rerun. Current follow-up evidence has the `auth-updater-` prefix; original release reports are explicitly historical. The list includes source, guides and verification records, never game downloads or credentials.", "",
    "## Modified files", "", "| File | Change |", "|---|---|",
]
lines.extend(f"| `{path}` | {reason(path)} |" for path in modified)
lines.extend(["", "## Added files", "", "| File | Change |", "|---|---|"])
lines.extend(f"| `{path}` | {reason(path)} |" for path in added)
lines.extend(["", "## Preservation checks", "", "| Preserved file | SHA-256 matches original 0.4.0 |", "|---|---|"])
lines.extend(f"| `{path}` | Yes |" for path in preserved)
lines.extend([
    "", "The application remains 0.4.0 with product identifier `net.spudzware.launcher`, its existing data location, settings/account migration compatibility and original launch/hosting lifecycle. The supplied private signing key was never opened, materialized, used or packaged. Only the public verification key is compiled in.", "",
    "ServerPC source, registry, deployment and network configuration were not modified. The existing central Minecraft port **25566 is unchanged**. The exact Stable Windows updater endpoint and current manifest format are retained.", "",
    "Reproduce with `python3 scripts/report_changed_files.py` from this source tree.", "",
])
report.write_text("\n".join(lines), encoding="utf-8")
print(json.dumps({"original": len(baseline), "modified": len(modified), "unchanged": len(baseline)-len(modified), "added": len(added), "removed": 0, "latest_continuation_paths": len(continuation), "preserved_feature_files": len(preserved), "latest_app_navigation_matches": True}))
