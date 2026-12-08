$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot '../serverpc/updater/publisher/Publisher-Preferences.ps1')
# Reproduce an unavailable cmdlet without changing this computer's modules.
function ConvertTo-SecureString { throw 'Fixture: security cmdlet unavailable' }
$checks=@()
foreach ($plain in @('', 'fixture-password', ('fixture-'+[char]0x00e9+[char]0x03a9+[char]0xd83d+[char]0xdd12))) {
  $secure=$null;$pointer=[IntPtr]::Zero
  try {
    $secure=ConvertTo-PublisherSecureString $plain
    if (-not $secure.IsReadOnly() -or $secure.Length -ne $plain.Length) { throw 'SecureString shape changed' }
    $pointer=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    if ([Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer) -cne $plain) { throw 'Password characters changed' }
  } finally {
    if ($pointer -ne [IntPtr]::Zero) { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer) }
    if ($secure) { $secure.Dispose() }
  }
}
$checks+='Empty, ASCII and Unicode passwords round-trip as read-only SecureStrings with the cmdlet blocked'
$folder=Join-Path ([IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../Build'))) ('publisher-secure-'+[guid]::NewGuid().ToString('N'))
[void][IO.Directory]::CreateDirectory($folder)
$path=Join-Path $folder 'preferences.json'
try {
  $dummy='fixture-only-'+[guid]::NewGuid().ToString('N')
  Save-PublisherPreferences @{schema=1;remember=$true;keyPath='C:\fixture\original.key';signingPassword=(Protect-PublisherSecret $dummy)} $path
  $before=[IO.File]::ReadAllBytes($path)
  $saved=Read-PublisherPreferences $path
  $secure=$null;$pointer=[IntPtr]::Zero;$restored=$null
  try {
    $restored=Unprotect-PublisherSecret $saved.signingPassword
    $secure=ConvertTo-PublisherSecureString $restored
    $restored=$null
    $pointer=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    if ([Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer) -cne $dummy) { throw 'Saved password changed during restore' }
  } finally {
    $restored=$null
    if ($pointer -ne [IntPtr]::Zero) { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer) }
    if ($secure) { $secure.Dispose() }
  }
  if ([IO.File]::ReadAllText($path).Contains($dummy)) { throw 'Plaintext persisted' }
  if ([Convert]::ToBase64String($before) -cne [Convert]::ToBase64String([IO.File]::ReadAllBytes($path))) { throw 'Restoring changed saved preferences' }
  $checks+='Encrypted saved password restores without the unavailable cmdlet; saved bytes remain unchanged'
  $signer=[IO.File]::ReadAllText((Join-Path $PSScriptRoot '../scripts/Sign-Windows-Update.ps1'))
  if ($signer -notmatch 'try \{ \$secure=ConvertTo-PublisherSecureString \$savedPassword \}' -or $signer -notmatch 'finally \{ \$savedPassword=\$null \}' -or $signer -match '\$secure=ConvertTo-SecureString') { throw 'Production saved-password branch still uses the unavailable cmdlet or lacks cleanup' }
  $checks+='Production signer uses the tested helper and clears the temporary restored password'
  $report=Join-Path $PSScriptRoot '../Reports/windows-signing-0413'
  [void][IO.Directory]::CreateDirectory($report)
  [IO.File]::WriteAllText((Join-Path $report 'SECURE-PASSWORD-TEST.json'),(@{status='passed';checks=$checks;scope='Dummy credentials only; no real password, token, private key or publisher preferences accessed'}|ConvertTo-Json -Depth 4))
  Write-Output 'PASS: secure password restoration with the security cmdlet unavailable, Unicode/empty inputs, encrypted storage and cleanup.'
} finally {
  $target=[IO.Path]::GetFullPath($folder);$parent=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../Build'))
  if ([IO.Path]::GetDirectoryName($target) -ne $parent -or [IO.Path]::GetFileName($target) -notlike 'publisher-secure-*') { throw 'Unsafe fixture cleanup path' }
  Remove-Item -LiteralPath $target -Recurse -Force
}
