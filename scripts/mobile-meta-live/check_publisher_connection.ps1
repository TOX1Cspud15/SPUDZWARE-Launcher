param([string]$Report)
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot '../../serverpc/updater/publisher/Publisher-Preferences.ps1')
. (Join-Path $PSScriptRoot '../../serverpc/updater/publisher/Publisher-Http.ps1')
$proof=@{scope='Read-only publisher authentication check; no upload or publication';savedTokenAvailable=$false;authenticated=$false}
try {
  $prefs=Read-PublisherPreferences
  if($prefs.remember -and $prefs.token){
    $publisherProbeToken=Unprotect-PublisherSecret $prefs.token
    if(-not [string]::IsNullOrWhiteSpace($publisherProbeToken)){
      $proof.savedTokenAvailable=$true
      $r=Invoke-PublisherHttpRequest -Method GET -Uri 'https://api.spudzware.net/api/launcher/update/admin/status' -Headers @{Authorization='Bearer '+$publisherProbeToken.Trim()} -TimeoutSec 30
      $proof.authenticated=($r.ok -eq $true)
      $proof.windowsStableVersion=$r.registry.channels.stable.'windows-x86_64'.version
      $proof.apkPublishingEnabled=($r.capabilities.platforms -contains 'android' -and $r.capabilities.platforms -contains 'quest-arm64')
    }
  }
}catch{$proof.attention='Publisher connection could not be confirmed; enter the current token if prompted.'}
finally{$publisherProbeToken=$null;$prefs=$null}
[IO.File]::WriteAllText($Report,($proof|ConvertTo-Json),(New-Object Text.UTF8Encoding($false)))
Write-Output 'Read-only publisher check saved. No credential values were printed.'
