$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot '../serverpc/updater/publisher/Publisher-Preferences.ps1')
$folder=Join-Path ([IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../Build'))) ('publisher-privacy-'+[guid]::NewGuid().ToString('N'))
[void][IO.Directory]::CreateDirectory($folder)
$path=Join-Path $folder 'preferences.json'
try {
  $dummy='fixture-publisher-token-'+[guid]::NewGuid().ToString('N')
  $pass='fixture-password-'+[guid]::NewGuid().ToString('N')
  $value=@{schema=1;remember=$true;token=(Protect-PublisherSecret $dummy);signingPassword=(Protect-PublisherSecret $pass);channel='beta';keyPath='C:\fixture\original.key'}
  Save-PublisherPreferences $value $path
  $disk=[IO.File]::ReadAllText($path)
  if ($disk.Contains($dummy) -or $disk.Contains($pass)) { throw 'Plaintext credential was persisted' }
  $saved=Read-PublisherPreferences $path
  if ((Unprotect-PublisherSecret $saved.token) -ne $dummy -or (Unprotect-PublisherSecret $saved.signingPassword) -ne $pass) { throw 'Encrypted credentials did not round-trip' }
  $saved.version='0.4.12';Save-PublisherPreferences $saved $path
  if ((Read-PublisherPreferences $path).version -ne '0.4.12') { throw 'Atomic preference replacement failed' }
  $saved.Remove('token');$saved.Remove('signingPassword');$saved.remember=$false;Save-PublisherPreferences $saved $path
  $forgotten=Read-PublisherPreferences $path
  if ($forgotten.ContainsKey('token') -or $forgotten.ContainsKey('signingPassword')) { throw 'Forget retained encrypted credentials' }
  if ($forgotten.keyPath -ne 'C:\fixture\original.key') { throw 'Forget changed the original key location' }
  $bad=$false;try{Unprotect-PublisherSecret ([Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes('invalid fixture ciphertext')))}catch{$bad=$true}
  if (-not $bad) { throw 'Invalid ciphertext was accepted' }
  $result=@{status='passed';scope='Disposable dummy credentials only; real token, private key and saved publisher profile were not read';checks=@('DPAPI CurrentUser token/password encryption','No plaintext secrets on disk','Atomic save and reload','Forget removes encrypted credentials, preserves key path','Invalid ciphertext rejected')}
  $result|ConvertTo-Json -Depth 4|Set-Content -Encoding UTF8 (Join-Path $PSScriptRoot '../Reports/desktop-ready0412/PUBLISHER-PRIVACY.json')
  Write-Output 'PASS: encrypted publisher preferences, atomic saves, forgetting and invalid ciphertext checks.'
} finally {
  $verified=[IO.Path]::GetFullPath($folder)
  $parent=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../Build'))
  if ([IO.Path]::GetDirectoryName($verified) -ne $parent -or [IO.Path]::GetFileName($verified) -notlike 'publisher-privacy-*') { throw 'Unsafe fixture cleanup path' }
  Remove-Item -LiteralPath $verified -Recurse -Force
}
