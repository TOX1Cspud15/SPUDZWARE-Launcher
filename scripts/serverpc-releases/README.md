# SPUDZWARE Launcher releases

Run the existing publisher workflow from the active launcher source on Windows. Choose one installer per run. Platform and version come from the signed Windows installer or signed APK. The Windows `.sig` can sit beside the installer or be selected with `-Signature`.

```powershell
Set-Location 'D:\SPUDZWARE\New'
$publisher = '.\scripts\serverpc-releases\UPLOAD_LAUNCHER_APKS.ps1'
$artifact = 'D:\path\to\your\signed\installer.apk'
$notes = 'Describe what changed in this build.'

# Verify the file locally first.
powershell.exe -NoProfile -ExecutionPolicy Bypass -File $publisher -Artifact $artifact -Notes $notes -ValidateOnly

# Upload and stage privately over the existing SSH connection.
powershell.exe -NoProfile -ExecutionPolicy Bypass -File $publisher -Artifact $artifact -Notes $notes

# Approve the exact staged build without re-uploading it. Type PUBLISH when prompted.
powershell.exe -NoProfile -ExecutionPolicy Bypass -File $publisher -Artifact $artifact -Notes $notes -Publish -PublishOnly

# Recheck the published installer without uploading or publishing again.
powershell.exe -NoProfile -ExecutionPolicy Bypass -File $publisher -Artifact $artifact -VerifyPublicDownload
```

Use the same notes and channel when staging and approving. Stable is the default. For a Beta or pre-release, pass `-Channel beta` or `-Channel prerelease` to the stage, approve, and public check commands. After approval, the publisher checks that the catalog matches the signed build and that the public download returns the correct filename, size, and opening bytes without signing in. The website reads the same catalog and shows the newest approved download for each platform.

Every release must include a full installer that works for a fresh installation and a same-version reinstall. Keep the current public installer available while its replacement is staged. Before approval, test both installation paths on a test device. Keep update-only packages out of the website catalog so users can always reinstall from the download page without a launcher account or a prior version.

Windows additionally requires the existing Tauri signature. Schema 1 has no signature field, so the publisher stores it on the last line of the Windows release notes. The launcher verifies it and displays the human-readable notes. Android and Quest verify the APK against the signing certificate of the installed app and open the system installer for approval.

Older launchers need a one-time in-place update to a catalog-aware build. They can receive it through the update endpoint they already use, or through a manual in-place installation. Publishing to the catalog alone will not prompt those older clients.

The existing publishing workflow retains older builds. Safe physical cleanup requires a way to protect active downloads and resumable transfers on ServerPC before retiring an old artifact.
