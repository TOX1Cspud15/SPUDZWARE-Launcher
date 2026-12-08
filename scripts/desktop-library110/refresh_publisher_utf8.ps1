# Refresh the idle publisher and correct only this release's known garbled notes.
# No install, upload, publication, private-key modification or credential reset.
$ErrorActionPreference='Stop'
$root=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..\..'))
$report=Join-Path $root 'Reports\desktop-library110'
$publisher=Join-Path $root 'Output\SPUDZWARE-Windows-Update-Publisher'
$entry=Join-Path $publisher 'OPEN SPUDZWARE WINDOWS PUBLISHER.vbs'
$formScript=Join-Path $publisher 'serverpc\updater\publisher\SPUDZWARE-Release-Manager.ps1'
. (Join-Path $root 'serverpc\updater\publisher\Publisher-Preferences.ps1')
foreach($window in @(Get-Process | Where-Object {$_.MainWindowTitle -eq 'SPUDZWARE Windows Update Publisher'})) {
  $process=Get-CimInstance Win32_Process -Filter ('ProcessId='+$window.Id)
  if($process.CommandLine.IndexOf($formScript,[StringComparison]::OrdinalIgnoreCase) -lt 0){continue}
  if(-not $window.CloseMainWindow() -or -not $window.WaitForExit(5000)){throw 'Publisher is still busy. It was not force-stopped; let its current action finish before refreshing.'}
}
$path=Get-PublisherPreferencesPath
$saved=Read-PublisherPreferences $path
$tokenBefore=[string]$saved.token;$passwordBefore=[string]$saved.signingPassword;$keyBefore=[string]$saved.keyPath
$canonical=[IO.File]::ReadAllText((Join-Path $root 'Output\desktop-ready-1.1.0\RELEASE-NOTES.txt'),[Text.Encoding]::UTF8).Trim()
$expected=$canonical.Replace("`r`n","`n");$current=([string]$saved.notes).Trim().Replace("`r`n","`n")
$variants=New-Object 'Collections.Generic.List[string]'
$variant=$expected
for($n=0;$n -lt 4;$n++) {
  $variants.Add($variant)
  $variant=[Text.Encoding]::GetEncoding(1252).GetString([Text.Encoding]::UTF8.GetBytes($variant))
}
$corrected=$false
if($saved.version -eq '1.1.0' -and $variants.Contains($current)) {
  $backup=$path+'.before-utf8-1.1.0'
  if(-not (Test-Path -LiteralPath $backup)){Copy-Item -LiteralPath $path -Destination $backup}
  $saved.notes=$canonical
  Save-PublisherPreferences $saved $path
  $corrected=$true
}
$after=Read-PublisherPreferences $path
if([string]$after.token -cne $tokenBefore -or [string]$after.signingPassword -cne $passwordBefore -or [string]$after.keyPath -cne $keyBefore){throw 'Publisher credential fields changed unexpectedly'}
$python=Join-Path $env:USERPROFILE '.cache\codex-runtimes\codex-primary-runtime\dependencies\python\python.exe'
& $python -X utf8 (Join-Path $root 'scripts\package_windows_publisher.py') *> (Join-Path $report 'PUBLISHER-UTF8-PACKAGE.log')
if($LASTEXITCODE -ne 0){throw 'Publisher packaging failed'}
& "$env:WINDIR\System32\WindowsPowerShell\v1.0\powershell.exe" -NoProfile -ExecutionPolicy Bypass -File (Join-Path $root 'tests\publisher_utf8.ps1') -PreferencesScript (Join-Path $publisher 'serverpc\updater\publisher\Publisher-Preferences.ps1') -ResultName 'PUBLISHER-UTF8-PACKAGED.json'
if($LASTEXITCODE -ne 0){throw 'Packaged UTF-8 check failed'}
& "$env:WINDIR\System32\WindowsPowerShell\v1.0\powershell.exe" -NoProfile -ExecutionPolicy Bypass -File $formScript -WindowsOnly -StartupCheck *> (Join-Path $report 'PUBLISHER-UTF8-STARTUP.log')
if($LASTEXITCODE -ne 0){throw 'Publisher startup check failed'}
$result=[pscustomobject]@{status='ready';version='1.1.0';notesRestoredFromThisRelease=$corrected;customNotesPreserved=(-not $corrected);encryptedCredentialsPreserved=$true;keyFileChanged=$false;installerChanged=$false;uploaded=$false;published=$false}
$result|ConvertTo-Json|Set-Content -LiteralPath (Join-Path $report 'PUBLISHER-UTF8-REFRESH.json') -Encoding UTF8
Start-Process -FilePath "$env:WINDIR\System32\wscript.exe" -ArgumentList ('"'+$entry+'"')
$result|ConvertTo-Json
