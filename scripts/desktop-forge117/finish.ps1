# Verify and stage locally. The user performs any live upload and publication.
param([switch]$EditablePacks,[switch]$JavaFallback)
$ErrorActionPreference='Stop'
$root=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..\..'))
$report=Join-Path $root $(if($JavaFallback){'Reports\desktop-java119'}elseif($EditablePacks){'Reports\desktop-editable-packs118'}else{'Reports\desktop-forge117'})
$python=Join-Path $env:USERPROFILE '.cache\codex-runtimes\codex-primary-runtime\dependencies\python\python.exe'
$version=if($JavaFallback){'1.1.9'}elseif($EditablePacks){'1.1.8'}else{'1.1.7'}
$out=Join-Path $root ('Output\desktop-ready-'+$version)
$installer=Join-Path $out 'SPUDZWARE-setup.exe'
$signature=$installer+'.sig'
$powershell=Join-Path $env:WINDIR 'System32\WindowsPowerShell\v1.0\powershell.exe'
Set-Location -LiteralPath $root
$packager=Join-Path $PSScriptRoot 'package.py'
if($JavaFallback){& $python -X utf8 $packager --java-fallback}elseif($EditablePacks){& $python -X utf8 $packager --editable-packs}else{& $python -X utf8 $packager}
if($LASTEXITCODE -ne 0){throw 'Windows build verification failed'}
. (Join-Path $root 'serverpc\updater\publisher\Publisher-Preferences.ps1')
if(-not(Test-Path -LiteralPath $signature)){
    $saved=Read-PublisherPreferences
    if(-not $saved.remember -or -not $saved.signingPassword -or -not(Test-Path -LiteralPath ([string]$saved.keyPath))){throw 'Original local signing key and its saved password are required'}
    & $powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $root 'scripts\Sign-Windows-Update.ps1') -Artifact $installer -Version $version -PrivateKeyPath ([string]$saved.keyPath) -RememberPassword *> (Join-Path $report 'SIGNING.log')
    if($LASTEXITCODE -ne 0){throw 'Local signing failed'}
}
& node (Join-Path $root 'scripts\verify_windows_update.mjs') $installer $signature $version *> (Join-Path $report 'SIGNATURE-VERIFICATION.log')
if($LASTEXITCODE -ne 0){throw 'Installer signature verification failed'}
& $python -X utf8 (Join-Path $root 'scripts\package_windows_publisher.py') *> (Join-Path $report 'PUBLISHER-PACKAGE.log')
if($LASTEXITCODE -ne 0){throw 'Publisher package verification failed'}
$publisher=Join-Path $root 'Output\SPUDZWARE-Windows-Update-Publisher'
$publisherInstaller=Join-Path $publisher ('builds\SPUDZWARE-setup-'+$version+'.exe')
$publisherSignature=$publisherInstaller+'.sig'
& $powershell -NoProfile -ExecutionPolicy Bypass -STA -File (Join-Path $publisher 'serverpc\updater\publisher\SPUDZWARE-Release-Manager.ps1') -WindowsOnly -StartupCheck *> (Join-Path $report 'PUBLISHER-STARTUP.log')
if($LASTEXITCODE -ne 0){throw 'Publisher startup check failed'}

$preferences=Get-PublisherPreferencesPath
$saved=Read-PublisherPreferences
$tokenBefore=[string]$saved.token
$passwordBefore=[string]$saved.signingPassword
$backup=$preferences+'.before-'+$version
if(-not(Test-Path -LiteralPath $backup)){Copy-Item -LiteralPath $preferences -Destination $backup}
$fields=@{version=$version;channel='stable';artifact=$publisherInstaller;signature=$publisherSignature;notes=[IO.File]::ReadAllText((Join-Path $out 'RELEASE-NOTES.txt'),[Text.Encoding]::UTF8).Trim();minimum=$version}
foreach($field in $fields.GetEnumerator()){$saved[$field.Key]=$field.Value}
if([string]$saved.token -cne $tokenBefore -or [string]$saved.signingPassword -cne $passwordBefore){throw 'Saved credentials changed unexpectedly'}
Save-PublisherPreferences $saved
$entry=Join-Path $publisher 'OPEN SPUDZWARE WINDOWS PUBLISHER.vbs'
$result=[pscustomobject]@{version=$version;channel='stable';installer=$installer;signature=$signature;publisherEntry=$entry;publisherInstaller=$publisherInstaller;publisherSignature=$publisherSignature;signatureVerified=$true;publisherStartupPassed=$true;installed=$false;uploaded=$false;published=$false}
$result|ConvertTo-Json|Set-Content -LiteralPath (Join-Path $report 'PUBLISHER-READY.json') -Encoding UTF8
Start-Process -FilePath (Join-Path $env:WINDIR 'System32\wscript.exe') -ArgumentList ('"'+$entry+'"')
$result|ConvertTo-Json
