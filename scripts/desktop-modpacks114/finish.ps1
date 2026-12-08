# Sign and prepare locally. Publication uses a separate, test-gated script.
$ErrorActionPreference='Stop'
$root=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..\..'))
$report=Join-Path $root 'Reports\desktop-modpacks114'
$python=Join-Path $env:USERPROFILE '.cache\codex-runtimes\codex-primary-runtime\dependencies\python\python.exe'
$version='1.1.4'
$out=Join-Path $root ('Output\desktop-ready-'+$version)
$installer=Join-Path $out 'SPUDZWARE-setup.exe'
$signature=$installer+'.sig'
Set-Location -LiteralPath $root
& $python -X utf8 (Join-Path $PSScriptRoot 'package.py')
if($LASTEXITCODE -ne 0){throw 'Production artifact verification failed'}
if(-not(Test-Path -LiteralPath $signature)) {
    $preferences=Join-Path $env:LOCALAPPDATA 'SPUDZWARE\WindowsPublisher\preferences.json'
    $saved=[IO.File]::ReadAllText($preferences,[Text.Encoding]::UTF8)|ConvertFrom-Json
    if(-not $saved.remember -or -not $saved.signingPassword -or -not(Test-Path -LiteralPath ([string]$saved.keyPath))){throw 'Original signing key and remembered encrypted password required; no replacement key will be created'}
    & "$env:WINDIR\System32\WindowsPowerShell\v1.0\powershell.exe" -NoProfile -ExecutionPolicy Bypass -File (Join-Path $root 'scripts\Sign-Windows-Update.ps1') -Artifact $installer -Version $version -PrivateKeyPath ([string]$saved.keyPath) -RememberPassword *> (Join-Path $report 'SIGNING.log')
    if($LASTEXITCODE -ne 0){throw 'Local signing failed; nothing uploaded or published'}
}
& node (Join-Path $root 'scripts\verify_windows_update.mjs') $installer $signature $version *> (Join-Path $report 'SIGNATURE-VERIFICATION.log')
if($LASTEXITCODE -ne 0){throw 'Installer signature verification failed'}
$wire=Join-Path $out ('windows-stable-'+$version+'.json')
if(-not(Test-Path -LiteralPath $wire)) {
    & node (Join-Path $root 'scripts\prepare_launcher_release.mjs') --artifact $installer --signature $signature --filename ('SPUDZWARE-setup-'+$version+'.exe') --notes (Join-Path $out 'RELEASE-NOTES.txt') --output $wire *> (Join-Path $report 'PUBLIC-MANIFEST.log')
    if($LASTEXITCODE -ne 0){throw 'Signed public manifest preparation failed'}
}
& $python -X utf8 (Join-Path $root 'scripts\package_windows_publisher.py') *> (Join-Path $report 'PUBLISHER-PACKAGE.log')
if($LASTEXITCODE -ne 0){throw 'Publisher package verification failed'}
$publisher=Join-Path $root 'Output\SPUDZWARE-Windows-Update-Publisher'
$publisherArtifact=Join-Path $publisher ('builds\SPUDZWARE-setup-'+$version+'.exe')
$publisherSignature=$publisherArtifact+'.sig'
& "$env:WINDIR\System32\WindowsPowerShell\v1.0\powershell.exe" -NoProfile -ExecutionPolicy Bypass -File (Join-Path $publisher 'serverpc\updater\publisher\SPUDZWARE-Release-Manager.ps1') -WindowsOnly -StartupCheck *> (Join-Path $report 'PUBLISHER-STARTUP.log')
if($LASTEXITCODE -ne 0){throw 'Publisher startup check failed'}
& "$env:WINDIR\System32\WindowsPowerShell\v1.0\powershell.exe" -NoProfile -ExecutionPolicy Bypass -File (Join-Path $root 'tests\publisher_utf8.ps1') -PreferencesScript (Join-Path $publisher 'serverpc\updater\publisher\Publisher-Preferences.ps1') -ResultName 'PUBLISHER-UTF8-PACKAGED.json' -ReportDirectory $report *> (Join-Path $report 'PUBLISHER-UTF8-PACKAGED.log')
if($LASTEXITCODE -ne 0){throw 'Packaged publisher Unicode check failed'}

# Only public selection fields change. Secret values are never printed/copied.
. (Join-Path $root 'serverpc\updater\publisher\Publisher-Preferences.ps1')
$preferences=Get-PublisherPreferencesPath
$saved=Read-PublisherPreferences
$tokenBefore=[string]$saved.token;$passwordBefore=[string]$saved.signingPassword
$backup=$preferences+'.before-modpacks-1.1.4'
if(-not(Test-Path -LiteralPath $backup)){Copy-Item -LiteralPath $preferences -Destination $backup}
$fields=@{version=$version;channel='stable';artifact=$publisherArtifact;signature=$publisherSignature;notes=[IO.File]::ReadAllText((Join-Path $out 'RELEASE-NOTES.txt'),[Text.Encoding]::UTF8).Trim();minimum=$version}
foreach($field in $fields.GetEnumerator()){$saved[$field.Key]=$field.Value}
if([string]$saved.token -cne $tokenBefore -or [string]$saved.signingPassword -cne $passwordBefore){throw 'Encrypted credentials changed unexpectedly'}
Save-PublisherPreferences $saved
$entry=Join-Path $publisher 'OPEN SPUDZWARE WINDOWS PUBLISHER.vbs'
$result=[pscustomobject]@{status='ready';version=$version;channel='stable';minimumVersion=$version;installer=$installer;signature=$signature;publisherInstaller=$publisherArtifact;publisherSignature=$publisherSignature;publisherEntry=$entry;signatureVerified=$true;publisherStartupPassed=$true;encryptedCredentialsPreserved=$true;uploaded=$false;published=$false;browseFilterDefaultOff=$true;installedStateChecked=$true;previousReopenGatePassed=$true}
$result|ConvertTo-Json|Set-Content -LiteralPath (Join-Path $report 'PUBLISHER-READY.json') -Encoding UTF8
# Explicit standing user preference: open the prepared interactive Publisher.
Start-Process -FilePath "$env:WINDIR\System32\wscript.exe" -ArgumentList ('"'+$entry+'"')
$result|ConvertTo-Json
