# SPUDZWARE Live Updater

This module extends the existing Express backend. It does not replace hosting, account routes, the Minecraft router, or port 25566.

In the existing backend, mount `update-center.mjs` before the final 404 handler. Preserve its relative imports of `release-policy.mjs`, `../../scripts/prepare_launcher_release.mjs` and `../../src-tauri/tauri.conf.json`, or copy those public verifier/config files with equivalent paths. Express is the only external router dependency. Run one persistent update registry; publisher writes also use a filesystem lock across processes.

```js
import updateCenter from './path/to/serverpc/updater/update-center.mjs';
app.use(updateCenter);
```

Configure `SPUDZWARE_UPDATE_DATA_DIR` to persistent disk and `SPUDZWARE_UPDATE_ADMIN_TOKEN` to a long private publisher secret. Keep that token only on ServerPC and in the masked release-manager input. Public clients use HTTPS `https://api.spudzware.net` and never receive it. Public metadata must bypass CDN caching. Never cache admin responses. Serve the module behind the existing HTTPS API tunnel.

Run `publisher/Run-SPUDZWARE-Release-Manager.bat` on Windows. Select platform/channel and build. UPLOAD BUILD returns a hash/size receipt and does not publish. PUBLISH UPDATE is a separate confirmation. UNPUBLISH hides the live signal while preserving immutable files and version floors. VIEW CURRENT RELEASE shows version/date/hash/size/status. Retrying the same upload reuses identical bytes; changed bytes get a different content-addressed name. Do not manually overwrite files.

Windows uses its original Tauri public key and signed-version enforcement. Publish the actual NSIS EXE with its matching `.sig`; the server and launcher verify the publisher signature and exact version, and the launcher also verifies SHA-256/size. Private publisher keys were not recovered; do not replace the installed public key or generate a new signing identity. Unsigned builds cannot be published as Windows updates.

Android uses `net.spudzware.launcher.mobile`; Quest uses `net.spudzware.launcher.quest` and ARM64. Enter the actual APK version name/code and signing-certificate SHA-256 (from `apksigner verify --print-certs`). Keep the existing signing certificate. Clients verify published hashes, package/version/code, the installed app's signer, and Quest native architecture before opening the OS installer. APKs built without the original signing key are development artifacts, not valid in-place production updates. Android/Quest require the user to allow SPUDZWARE as an install source and approve the system installer; permissions are not bypassed.

Stable is the default; beta/dev are opt-in settings saved per installation. Each platform/channel has its own live release and monotonic version floor, including after unpublish. A `minimumVersion` can require updates for older installations. No updates are installed silently. Offline/no-release checks leave the launcher usable. Stop games and local hosting before applying an update.

Deployment to the actual ServerPC and physical in-place update acceptance remain separate from local source tests. An interrupted publisher may leave `.publisher-lock`; inspect the process first, then remove only that lock if no publisher is running. Never remove the registry or stored builds to clear it.

## Current deployment finding — 2026-10-14

A real GET to `https://api.spudzware.net/api/launcher/update/check?platform=android&channel=stable&currentVersion=4018` returned HTTP 404 and `Cannot GET /api/launcher/update/check`. The supplied router and local artifact delivery tests are present; the main deployed backend entry point and its deployment credentials are not part of this workspace. Mount this module before that backend’s final 404 handler, using the integration above, then recheck the public endpoint. The source workspace was not published to ServerPC during this validation.

Publish only an APK signed by the selected platform identity in native/android/signing-identity.json or native/quest/signing-identity.json. Quest keeps its accepted working key; the user also selected that supplied key for Android fresh installs. Historical unsigned artifacts must not be advertised as installable updates. In the deployment acceptance test, follow the returned Android APK URL, check MIME `application/vnd.android.package-archive`, content length, complete SHA-256, HEAD and byte-range behavior, then perform an in-place device installation. An AAB is for a store submission, not the Android download button.


## Current mobile path release — Quest 4024 / Android 4019

The complete current source fixes the shared canonical-path receipt writer and safely migrates existing alias-generated paths before full validation. Android and Quest release signing is configured through the existing SPUDZWARE_ANDROID_* / SPUDZWARE_QUEST_* environment inputs. Private keys/passwords remain external. Use the exact signed APKs and certificate/hash metadata in the current mobile validation report, not the older unsigned artifacts mentioned in historical validation records.

A fresh public check during this follow-up returned HTTP 403 (`error code: 1010`). The deployed backend entry point and its deployment/admin credentials are not supplied. No production publish was performed. Local delivery verification is separate from live availability: `tests/mobile_release_delivery.mjs` mounts this actual router with the final signed APKs and verifies metadata, full transfer, MIME, length, SHA-256, HEAD and byte-range behavior. The current checkpoint includes the exact publish metadata as a reviewable deployment input. Follow the existing publisher/deployment steps with the actual backend before claiming the website download is live. AABs are signed publishing inputs and are not served as direct-install Android downloads.

Run from the launcher source root:

```sh
node tests/mobile_release_delivery.mjs /absolute/path/SPUDZWARE-ANDROID-FINAL-SIGNED.apk /absolute/path/SPUDZWARE-QUEST-FINAL-SIGNED.apk /absolute/path/mobile-local-delivery.json
```

Quest retains target SDK 32 from the installable build. The existing `quest/unsigned-validation.init.gradle` exception for the store target-SDK lint rule is used for this sideload validation build; secure signing inputs still select and fingerprint-check the real accepted key. Android targets SDK 35 and builds without this exception. Neither host test init script is used for release packaging. Store publication is a separate acceptance step.
