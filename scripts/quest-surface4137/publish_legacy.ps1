param([ValidateSet('Stage','Publish')][string]$Phase)
$ErrorActionPreference='Stop'
$root='D:\SPUDZWARE\New'
$report=Join-Path $root 'Reports\quest-startup-passthrough-20261123'
$proof=Get-Content -Raw -LiteralPath (Join-Path $report 'VERIFIED.json')|ConvertFrom-Json
$notePath=Join-Path (Split-Path $proof.artifact) 'RELEASE-NOTES.txt'
$notes=[IO.File]::ReadAllText($notePath).Trim()
$scripts=Join-Path $root 'serverpc\updater\publisher'
. (Join-Path $scripts 'Publisher-Preferences.ps1')
. (Join-Path $scripts 'Publisher-Http.ps1')
. (Join-Path $scripts 'Publisher-ChunkedUpload.ps1')
$admin='https://api.spudzware.net/api/launcher/update/admin/'
$headers=$null
$service=$null
foreach($pref in @((Join-Path $env:LOCALAPPDATA 'SPUDZWARE\ApkPublisher\preferences.json'),(Get-PublisherPreferencesPath))){
    $settings=Read-PublisherPreferences -Path $pref
    if(!$settings.token){continue}
    try{
        $headers=@{Authorization='Bearer '+(Unprotect-PublisherSecret $settings.token)}
        $service=Invoke-PublisherHttpRequest -Method GET -Uri ($admin+'status') -Headers $headers -TimeoutSec 20
        break
    }catch{$headers=$null}
}
if(!$service -or $service.capabilities.chunkedUploads -ne $true -or $service.capabilities.platforms -notcontains 'quest-arm64'){
    throw 'The legacy Meta publisher connection is unavailable.'
}
if($service.capabilities.apkRetention.perApp -ne 1 -or [long]$service.capabilities.maxBytes -lt $proof.size){
    throw 'The legacy publisher returned unexpected upload settings.'
}
$receiptPath=Join-Path $report 'LEGACY-STAGING.json'
if($Phase -eq 'Stage'){
    $legacy=Send-PublisherChunkedArtifact -AdminUri $admin -Headers $headers -Artifact $proof.artifact -Sha256 $proof.sha256 -Platform quest-arm64 -Progress {
        param($done,$total)
        if($done % 32MB -eq 0 -or $done -eq $total){Write-Host "Legacy Meta upload $([Math]::Round(100*$done/$total))%"}
    }
    $legacy | Select-Object filename,sha256,size | ConvertTo-Json | Set-Content -LiteralPath $receiptPath -Encoding UTF8
    Write-Host 'Legacy Meta artifact staged privately.'
    return
}
$legacy=Get-Content -Raw -LiteralPath $receiptPath | ConvertFrom-Json
if($legacy.sha256 -cne $proof.sha256 -or [long]$legacy.size -ne [long]$proof.size){throw 'Legacy staging receipt differs from the signed APK.'}
$payload=@{
    platform='quest-arm64';channel='stable';version=$proof.version;versionCode=$proof.versionCode;
    packageId=$proof.packageId;signerSha256=$proof.signerSha256;sha256=$proof.sha256;
    filename=$legacy.filename;notes=$notes;required=$true;minimumVersion='0.0.0'
}
$result=Invoke-PublisherHttpRequest -Method POST -Uri ($admin+'publish') -Headers $headers -Body ([Text.Encoding]::UTF8.GetBytes(($payload|ConvertTo-Json -Compress))) -TimeoutSec 120
if($result.release.version -cne $proof.version -or $result.release.sha256 -cne $proof.sha256){throw 'Legacy publication receipt differs from the signed APK.'}
$result.release | Select-Object version,versionCode,sha256,url | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $report 'LEGACY-PUBLISHED.json') -Encoding UTF8
Write-Host "Legacy Stable Meta published at $($result.release.version)."
