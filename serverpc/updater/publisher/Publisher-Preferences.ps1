# Secrets stay outside source/output packages and are encrypted for this Windows account.
Add-Type -AssemblyName System.Security
function Get-PublisherPreferencesPath {
  Join-Path $env:LOCALAPPDATA 'SPUDZWARE\WindowsPublisher\preferences.json'
}
function Protect-PublisherSecret([string]$Value) {
  if ([string]::IsNullOrEmpty($Value)) { return '' }
  $bytes=[Text.Encoding]::UTF8.GetBytes($Value)
  try { [Convert]::ToBase64String([Security.Cryptography.ProtectedData]::Protect($bytes,[Text.Encoding]::UTF8.GetBytes('SPUDZWARE Windows Publisher v1'),[Security.Cryptography.DataProtectionScope]::CurrentUser)) }
  finally { [Array]::Clear($bytes,0,$bytes.Length) }
}
function Unprotect-PublisherSecret([string]$Value) {
  if ([string]::IsNullOrEmpty($Value)) { return '' }
  $bytes=[Security.Cryptography.ProtectedData]::Unprotect([Convert]::FromBase64String($Value),[Text.Encoding]::UTF8.GetBytes('SPUDZWARE Windows Publisher v1'),[Security.Cryptography.DataProtectionScope]::CurrentUser)
  try { [Text.Encoding]::UTF8.GetString($bytes) } finally { [Array]::Clear($bytes,0,$bytes.Length) }
}
function ConvertTo-PublisherSecureString([AllowEmptyString()][string]$Value) {
  # Construct directly: restoring a saved password must not require loading the
  # optional Microsoft.PowerShell.Security cmdlet module in the signing process.
  $secure=[Security.SecureString]::new()
  try {
    for ($index=0; $index -lt $Value.Length; $index++) { $secure.AppendChar($Value[$index]) }
    $secure.MakeReadOnly()
    return $secure
  } catch { $secure.Dispose(); throw }
}
function Read-PublisherPreferences([string]$Path=(Get-PublisherPreferencesPath)) {
  $value=@{schema=1;remember=$true}
  if (Test-Path -LiteralPath $Path -PathType Leaf) {
    if ((Get-Item -LiteralPath $Path).Length -gt 65536) { throw 'Saved publisher settings exceed the supported size.' }
    # Save-PublisherPreferences writes UTF-8 without a BOM. Windows PowerShell
    # 5.1 otherwise guesses the legacy Windows code page and corrupts notes/paths.
    $saved=[IO.File]::ReadAllText($Path,[Text.Encoding]::UTF8) | ConvertFrom-Json
    if ($saved.schema -ne 1) { throw 'Saved publisher settings use an unsupported format.' }
    foreach($p in $saved.PSObject.Properties) { $value[$p.Name]=$p.Value }
  }
  return $value
}
function Save-PublisherPreferences([hashtable]$Value,[string]$Path=(Get-PublisherPreferencesPath)) {
  $folder=[IO.Path]::GetDirectoryName($Path)
  [void][IO.Directory]::CreateDirectory($folder)
  $tmp=Join-Path $folder ('preferences-'+[guid]::NewGuid().ToString('N')+'.tmp')
  try {
    [IO.File]::WriteAllText($tmp,($Value|ConvertTo-Json -Depth 4),(New-Object Text.UTF8Encoding($false)))
    if (Test-Path -LiteralPath $Path) { [IO.File]::Replace($tmp,$Path,[NullString]::Value) } else { [IO.File]::Move($tmp,$Path) }
  } finally { if (Test-Path -LiteralPath $tmp) { Remove-Item -LiteralPath $tmp } }
}
