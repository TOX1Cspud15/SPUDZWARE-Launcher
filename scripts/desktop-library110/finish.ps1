# Local preparation only. Never installs, uploads, publishes, or changes services.
$ErrorActionPreference='Stop'
$root=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..\..'))
$report=Join-Path $root 'Reports\desktop-library110'
$python=Join-Path $env:USERPROFILE '.cache\codex-runtimes\codex-primary-runtime\dependencies\python\python.exe'
$out=Join-Path $root 'Output\desktop-ready-1.1.0'
$installer=Join-Path $out 'SPUDZWARE-setup.exe'
$signature=$installer+'.sig'
Set-Location -LiteralPath $root
foreach($mode in @('core-tests','app-tests','hosting-memory-test','build')) {
    $check=Get-Content -Raw -LiteralPath (Join-Path $report ($mode+'.json'))|ConvertFrom-Json
    if($check.exitCode -ne 0){throw "Incomplete release check: $mode"}
}
& $python -X utf8 (Join-Path $PSScriptRoot 'package.py')
if($LASTEXITCODE -ne 0){throw 'Production artifact verification failed'}

if(-not(Test-Path -LiteralPath $signature)) {
    $preferences=Join-Path $env:LOCALAPPDATA 'SPUDZWARE\WindowsPublisher\preferences.json'
    $saved=[IO.File]::ReadAllText($preferences,[Text.Encoding]::UTF8)|ConvertFrom-Json
    if(-not $saved.remember -or -not $saved.signingPassword -or -not(Test-Path -LiteralPath ([string]$saved.keyPath))){throw 'The original signing key and saved encrypted password are required; no replacement key will be created'}
    & "$env:WINDIR\System32\WindowsPowerShell\v1.0\powershell.exe" -NoProfile -ExecutionPolicy Bypass -File (Join-Path $root 'scripts\Sign-Windows-Update.ps1') -Artifact $installer -Version '1.1.0' -PrivateKeyPath ([string]$saved.keyPath) -RememberPassword *> (Join-Path $report 'SIGNING.log')
    if($LASTEXITCODE -ne 0){throw 'Local signing failed; nothing uploaded or published. Check the local signing log'}
}
& node (Join-Path $root 'scripts\verify_windows_update.mjs') $installer $signature '1.1.0' *> (Join-Path $report 'SIGNATURE-VERIFICATION.log')
if($LASTEXITCODE -ne 0){throw 'Installer signature verification failed'}
$wire=Join-Path $out 'windows-stable-1.1.0.json'
if(-not(Test-Path -LiteralPath $wire)) {
    & node (Join-Path $root 'scripts\prepare_launcher_release.mjs') --artifact $installer --signature $signature --filename 'SPUDZWARE-setup-1.1.0.exe' --notes (Join-Path $out 'RELEASE-NOTES.txt') --output $wire *> (Join-Path $report 'PUBLIC-MANIFEST.log')
    if($LASTEXITCODE -ne 0){throw 'Signed public manifest preparation failed'}
}
& $python -X utf8 (Join-Path $root 'scripts\package_windows_publisher.py') *> (Join-Path $report 'PUBLISHER-PACKAGE.log')
if($LASTEXITCODE -ne 0){throw 'Publisher package verification failed'}
$publisher=Join-Path $root 'Output\SPUDZWARE-Windows-Update-Publisher'
$publisherArtifact=Join-Path $publisher 'builds\SPUDZWARE-setup-1.1.0.exe'
$publisherSignature=$publisherArtifact+'.sig'
if(-not(Test-Path -LiteralPath $publisherSignature)){throw 'Packaged installer signature missing'}
& "$env:WINDIR\System32\WindowsPowerShell\v1.0\powershell.exe" -NoProfile -ExecutionPolicy Bypass -File (Join-Path $publisher 'serverpc\updater\publisher\SPUDZWARE-Release-Manager.ps1') -WindowsOnly -StartupCheck *> (Join-Path $report 'PUBLISHER-STARTUP.log')
if($LASTEXITCODE -ne 0){throw 'Publisher startup check failed'}

# Update only public selection fields; never decrypt or replace saved credentials.
$preferences=Join-Path $env:LOCALAPPDATA 'SPUDZWARE\WindowsPublisher\preferences.json'
$saved=[IO.File]::ReadAllText($preferences,[Text.Encoding]::UTF8)|ConvertFrom-Json
$tokenBefore=[string]$saved.token;$passwordBefore=[string]$saved.signingPassword
$backup=$preferences+'.before-library-1.1.0'
if(-not(Test-Path -LiteralPath $backup)){Copy-Item -LiteralPath $preferences -Destination $backup}
$fields=@{version='1.1.0';channel='stable';artifact=$publisherArtifact;signature=$publisherSignature;notes=[IO.File]::ReadAllText((Join-Path $out 'RELEASE-NOTES.txt')).Trim();minimum='1.1.0'}
foreach($field in $fields.GetEnumerator()){$saved|Add-Member -NotePropertyName $field.Key -NotePropertyValue $field.Value -Force}
if([string]$saved.token -ne $tokenBefore -or [string]$saved.signingPassword -ne $passwordBefore){throw 'Encrypted credentials changed unexpectedly'}
$temporary=$preferences+'.public-release.tmp'
[IO.File]::WriteAllText($temporary,($saved|ConvertTo-Json -Depth 8),[Text.UTF8Encoding]::new($false))
[IO.File]::Replace($temporary,$preferences,[NullString]::Value)
$entry=Join-Path $publisher 'OPEN SPUDZWARE WINDOWS PUBLISHER.vbs'
$result=[pscustomobject]@{status='ready';version='1.1.0';channel='stable';minimumVersion='1.1.0';installer=$installer;signature=$signature;publisherInstaller=$publisherArtifact;publisherSignature=$publisherSignature;publisherEntry=$entry;signatureVerified=$true;publisherStartupPassed=$true;encryptedCredentialsPreserved=$true;installed=$false;uploaded=$false;published=$false}
$result|ConvertTo-Json|Set-Content -LiteralPath (Join-Path $report 'PUBLISHER-READY.json') -Encoding UTF8
# Standing user request: open the interactive publisher after each Windows update.
Start-Process -FilePath "$env:WINDIR\System32\wscript.exe" -ArgumentList ('"'+$entry+'"')
$result|ConvertTo-Json
