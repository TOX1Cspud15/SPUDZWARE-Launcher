[CmdletBinding()]
param([string]$PreferencesScript='', [string]$ResultName='PUBLISHER-UTF8-SOURCE.json', [string]$ReportDirectory='')
$ErrorActionPreference='Stop'
if([string]::IsNullOrEmpty($PreferencesScript)){$PreferencesScript=Join-Path $PSScriptRoot '../serverpc/updater/publisher/Publisher-Preferences.ps1'}
if([string]::IsNullOrEmpty($ReportDirectory)){$ReportDirectory=Join-Path $PSScriptRoot '../Reports/desktop-library110'}
. $PreferencesScript
$build=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../Build'))
$folder=Join-Path $build ('publisher-utf8-'+[guid]::NewGuid().ToString('N'))
[void][IO.Directory]::CreateDirectory($folder)
try {
  $bullet=[string][char]0x2022;$accent=[string][char]0x00e9;$world=[string][char]0x4e16+[char]0x754c;$dash=[string][char]0x2014
  $notes=$bullet+' Resume caf'+$accent+' '+$world+' '+$dash+' 1.1.0'+"`n"+$bullet+' Another line'
  $key='D:\fixture\caf'+$accent+'\'+$world+'\original.key'
  $token=Protect-PublisherSecret ('dummy-token-'+[guid]::NewGuid().ToString('N'))
  $password=Protect-PublisherSecret ('dummy-password-'+[guid]::NewGuid().ToString('N'))
  $path=Join-Path $folder 'preferences.json'
  Save-PublisherPreferences @{schema=1;remember=$true;notes=$notes;keyPath=$key;token=$token;signingPassword=$password} $path
  $raw=[IO.File]::ReadAllBytes($path)
  if($raw.Length -ge 3 -and $raw[0] -eq 239 -and $raw[1] -eq 187 -and $raw[2] -eq 191){throw 'Fixture must reproduce UTF-8 without BOM'}
  $saved=Read-PublisherPreferences $path
  if($saved.notes -cne $notes -or $saved.keyPath -cne $key){throw 'UTF-8 notes or key path changed during loading'}
  if($saved.token -cne $token -or $saved.signingPassword -cne $password){throw 'Encrypted credentials changed'}
  Save-PublisherPreferences $saved $path
  $again=Read-PublisherPreferences $path
  if($again.notes -cne $notes -or $again.keyPath -cne $key){throw 'Unicode changed on a second save/load'}
  $null=Unprotect-PublisherSecret $again.token;$null=Unprotect-PublisherSecret $again.signingPassword
  $result=@{status='passed';powershell=$PSVersionTable.PSVersion.ToString();checks=@('UTF-8 without BOM decoded explicitly','Bullets, accents, CJK and dash preserved','Unicode key path preserved','Encrypted token and password unchanged','Second save/load remains stable');realCredentialsAccessed=$false}
  $result|ConvertTo-Json -Depth 4|Set-Content -Encoding UTF8 -LiteralPath (Join-Path $ReportDirectory $ResultName)
  Write-Output 'PASS: UTF-8 release notes, Unicode paths and unchanged dummy encrypted credentials.'
} finally {
  $resolved=[IO.Path]::GetFullPath($folder)
  if([IO.Path]::GetDirectoryName($resolved) -ne $build -or [IO.Path]::GetFileName($resolved) -notlike 'publisher-utf8-*'){throw 'Unsafe fixture cleanup path'}
  Remove-Item -LiteralPath $resolved -Recurse -Force
}
