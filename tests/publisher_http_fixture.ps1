param([string]$Origin,[string]$Fixture,[string]$Helper)
$ErrorActionPreference='Stop'
. $Helper
$headers=@{Authorization='Bearer fixture-token-only';'X-SPUDZWARE-SHA256'='fixture-hash'}
$checks=@()
$reply=Invoke-PublisherHttpRequest -Method GET -Uri ($Origin+'/status') -Headers $headers
if ($reply.ok -ne $true) { throw 'Status check did not complete.' }
$checks+='Authenticated status check'
$reply=Invoke-PublisherHttpRequest -Method PUT -Uri ($Origin+'/upload') -Headers $headers -InFile $Fixture -ContentType 'application/octet-stream'
if ($reply.size -ne (Get-Item -LiteralPath $Fixture).Length -or $reply.valid -ne $true) { throw 'Upload bytes, credentials, framing or Expect header changed.' }
$checks+='Complete release-size stream, exact length/hash, no Expect or chunked upload'
$body=[Text.Encoding]::UTF8.GetBytes('{"notes":"Unicode '+[char]0x03a9+'"}')
$reply=Invoke-PublisherHttpRequest -Method POST -Uri ($Origin+'/echo') -Headers $headers -Body $body
if ($reply.notes -ne ('Unicode '+[char]0x03a9)) { throw 'JSON body changed.' }
$checks+='UTF-8 publication body retained'
foreach ($case in @(
  @('/unauthorized','token was not accepted \(HTTP 401\)'),
  @('/redirect','redirect.*refused'),
  @('/rejected','HTTP 409: fixture-rejection'),
  @('/invalid','unreadable reply'),
  @('/disconnect','secure connection was interrupted'),
  @('/timeout','secure connection was interrupted')
)) {
  $failed=$false
  try { $null=Invoke-PublisherHttpRequest -Method GET -Uri ($Origin+$case[0]) -Headers $headers -TimeoutSec 1 }
  catch { if ($_.Exception.Message -notmatch $case[1]) { throw };$failed=$true }
  if (-not $failed) { throw ('Expected request failure: '+$case[0]) }
  $checks+=('Clear failure: '+$case[0])
}
$failed=$false
try { $null=Invoke-PublisherHttpRequest -Method GET -Uri 'http://example.invalid/' -Headers $headers }
catch { if ($_.Exception.Message -notmatch 'require HTTPS') { throw };$failed=$true }
if (-not $failed) { throw 'Plaintext public connection accepted.' }
$checks+='Plain HTTP public requests rejected before sending credentials'
# Successful/failed requests must release the installer immediately.
$handle=[IO.File]::Open($Fixture,[IO.FileMode]::Open,[IO.FileAccess]::ReadWrite,[IO.FileShare]::None)
$handle.Dispose()
$checks+='Installer handles released'
@{status='passed';checks=$checks} | ConvertTo-Json -Depth 4
