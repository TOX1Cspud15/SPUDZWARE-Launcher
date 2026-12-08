[CmdletBinding()]
param(
  [Parameter(Mandatory=$true)][string]$Artifact,
  [Parameter(Mandatory=$true)][ValidatePattern('^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)(-[0-9A-Za-z.-]+)?$')][string]$Version,
  [string]$PrivateKeyPath = (Join-Path $env:USERPROFILE '.tauri\spudzware-launcher.key'),
  [string]$SourceRoot = 'D:\SPUDZWARE\New',
  [switch]$RememberPassword
)
$ErrorActionPreference='Stop'
$file=(Get-Item -LiteralPath $Artifact).FullName
if ([IO.Path]::GetExtension($file) -ne '.exe') { throw 'Choose the finished Windows setup EXE.' }
if ((Get-Item -LiteralPath $file).VersionInfo.ProductVersion -ne $Version) { throw 'This installer has a different compiled version. Choose its exact version; renaming an older setup does not make a new release.' }
$verifier=Join-Path $PSScriptRoot 'verify_windows_update.mjs'
if (-not (Test-Path -LiteralPath $verifier -PathType Leaf)) { throw 'The public release verifier is missing. Extract the complete publisher package.' }
$node=(Get-Command node.exe -ErrorAction Stop).Source
function Confirm-UpdateSignature {
  try {
    $proof=& $node $verifier $file ($file+'.sig') $Version 2>&1
    if ($LASTEXITCODE -ne 0) { throw 'Verification failed.' }
    $verified=($proof -join "`n") | ConvertFrom-Json
    if ($verified.signatureVerified -ne $true -or $verified.version -ne $Version) { throw 'Verification did not complete.' }
  } catch {
    throw 'The .sig does not match this installer, version or trusted publisher key. Both files were preserved. Choose the original matching setup/.sig pair before uploading. Nothing was uploaded or published.'
  }
}
if (Test-Path -LiteralPath ($file+'.sig')) {
  Confirm-UpdateSignature
  Write-Host 'Already signed: existing signature verified for this exact installer and version. No signing password is needed.'
  Write-Host 'Matching signature:' ($file+'.sig')
  Write-Host 'Next: Upload Build in SPUDZWARE Windows Update Publisher, then explicitly Publish Update. Nothing was uploaded or published.'
  return
}
if (-not (Test-Path -LiteralPath $PrivateKeyPath -PathType Leaf)) { throw 'The original signing key file is missing. Do not generate a replacement key.' }
$cli=Join-Path $SourceRoot 'node_modules\@tauri-apps\cli\tauri.js'
if (-not (Test-Path -LiteralPath $cli -PathType Leaf)) { throw 'The current source must have its existing Tauri CLI installed.' }
$oldPassword=$env:TAURI_SIGNING_PRIVATE_KEY_PASSWORD
$oldKey=$env:TAURI_SIGNING_PRIVATE_KEY
$secure=$null
$pointer=[IntPtr]::Zero
try {
  Write-Host 'Signing does NOT upload or publish this build. Keep your password in this local window only.'
  $preferencesScript=Join-Path $PSScriptRoot '../serverpc/updater/publisher/Publisher-Preferences.ps1'
  $preferences=$null
  if ($RememberPassword) { . $preferencesScript; $preferences=Read-PublisherPreferences }
  if ($RememberPassword -and $preferences.signingPassword -and $preferences.keyPath -eq $PrivateKeyPath) {
    $savedPassword=Unprotect-PublisherSecret $preferences.signingPassword
    try { $secure=ConvertTo-PublisherSecureString $savedPassword }
    finally { $savedPassword=$null }
  } else { $secure=Read-Host 'Original signing-key password (leave blank only if the key has no password)' -AsSecureString }
  $pointer=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
  $env:TAURI_SIGNING_PRIVATE_KEY_PASSWORD=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer)
  $env:TAURI_SIGNING_PRIVATE_KEY=$null
  $result=& $node $cli signer sign --private-key-path $PrivateKeyPath --app-version $Version $file 2>&1
  if ($LASTEXITCODE -ne 0) { throw 'Signing failed. Check the original key/password locally. Nothing was uploaded or published.' }
  Confirm-UpdateSignature
  if ($RememberPassword) {
    # Save only after the original trusted key successfully signs and verifies this build.
    $preferences=Read-PublisherPreferences
    if ($preferences.remember -and (-not $preferences.keyPath -or $preferences.keyPath -eq $PrivateKeyPath)) {
      $preferences.keyPath=$PrivateKeyPath
      $preferences.signingPassword=Protect-PublisherSecret $env:TAURI_SIGNING_PRIVATE_KEY_PASSWORD
      Save-PublisherPreferences $preferences
    }
  }
  Write-Host 'Signature verified with the existing launcher public key. Matching signature:' ($file+'.sig')
  Write-Host 'Next: open SPUDZWARE Windows Update Publisher. Upload first, then explicitly publish.'
} finally {
  $env:TAURI_SIGNING_PRIVATE_KEY_PASSWORD=$oldPassword
  $env:TAURI_SIGNING_PRIVATE_KEY=$oldKey
  if ($pointer -ne [IntPtr]::Zero) { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer) }
  if ($secure) { $secure.Dispose() }
}
