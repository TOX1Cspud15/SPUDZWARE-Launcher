param([switch]$HashDownloads)
$ErrorActionPreference='Stop'
$report='D:\SPUDZWARE\New\Reports\quest-fresh-install4138'
$proof=Get-Content -Raw -LiteralPath (Join-Path $report 'VERIFIED.json')|ConvertFrom-Json
$base='https://api.spudzware.net'
$headers=@{'Cache-Control'='no-cache'}
$catalog=Invoke-RestMethod -Uri "$base/api/launcher/releases" -Headers $headers -TimeoutSec 30
$latest=$catalog.latest.quest
if($latest.version -cne $proof.version -or $latest.sha256 -cne $proof.sha256 -or [long]$latest.sizeBytes -ne [long]$proof.size){throw 'Website catalog does not match the signed Quest APK'}
$before=Get-Content -Raw -LiteralPath (Join-Path $report 'PUBLIC-CATALOG-BEFORE.json')|ConvertFrom-Json
foreach($platform in @('windows','android')){
    if($before.latest.$platform.sha256 -cne $catalog.latest.$platform.sha256 -or $before.latest.$platform.version -cne $catalog.latest.$platform.version){throw "Unrelated $platform release changed"}
}
$offers=@()
foreach($version in @('0.7.19','0.7.21','0.7.22','0.7.23','0.7.24','0.7.25')){
    $offer=Invoke-RestMethod -Uri "$base/api/launcher/update/check?platform=quest-arm64&channel=stable&currentVersion=$version" -Headers $headers -TimeoutSec 30
    if($offer.version -cne $proof.version -or $offer.sha256 -cne $proof.sha256 -or [long]$offer.versionCode -ne [long]$proof.versionCode -or !$offer.updateAvailable){throw "Legacy Quest $version update offer differs"}
    $offers+=@{fromVersion=$version;offeredVersion=$offer.version;versionCode=$offer.versionCode;sha256=$offer.sha256;url=$offer.url}
}
$current=Invoke-RestMethod -Uri "$base/api/launcher/update/check?platform=quest-arm64&channel=stable&currentVersion=$($proof.version)" -Headers $headers -TimeoutSec 30
if($current.updateAvailable){throw 'Current release is incorrectly offered itself as an update'}
$catalog|ConvertTo-Json -Depth 25|Set-Content -LiteralPath (Join-Path $report 'PUBLIC-CATALOG-AFTER.json') -Encoding UTF8
$downloads=@()
if(!$HashDownloads -and (Test-Path -LiteralPath (Join-Path $report 'DOWNLOAD-VERIFIED.json'))){
    $savedDownloads=Get-Content -Raw -LiteralPath (Join-Path $report 'DOWNLOAD-VERIFIED.json')|ConvertFrom-Json
    if($savedDownloads.sha256 -cne $proof.sha256){throw 'Saved full download verification is for another artifact'}
    $downloads=@($savedDownloads.downloads)
}
if($HashDownloads){
    $catalogUrl=[Uri]::new([Uri]($base+'/'),[string]$latest.downloadUrl).AbsoluteUri
    $urls=@($catalogUrl,$offers[0].url)|Select-Object -Unique
    if($urls.Count -ne 2){throw 'Expected separate public catalog and legacy download routes'}
    foreach($url in $urls){
        if(!$url.StartsWith('https://api.spudzware.net/api/launcher/')){throw 'Unexpected artifact URL'}
        Write-Host "Checking complete public APK download: $url"
        $request=[Net.HttpWebRequest]::Create($url);$request.Timeout=120000;$request.ReadWriteTimeout=120000;$request.Headers['Cache-Control']='no-cache'
        $response=$request.GetResponse();$stream=$response.GetResponseStream();$sha=[Security.Cryptography.SHA256]::Create();$buffer=New-Object byte[] (1MB);$total=[long]0
        try{
            while(($count=$stream.Read($buffer,0,$buffer.Length)) -gt 0){$sha.TransformBlock($buffer,0,$count,$buffer,0)|Out-Null;$total+=$count}
            $sha.TransformFinalBlock([byte[]]@(),0,0)|Out-Null
            $digest=([BitConverter]::ToString($sha.Hash)).Replace('-','').ToLowerInvariant()
            if($digest -cne $proof.sha256 -or $total -ne [long]$proof.size){throw 'Public APK content differs from signed local build'}
            $downloads+=@{url=$url;bytes=$total;sha256=$digest}
            Write-Host "Verified $total bytes and SHA-256."
        }finally{$stream.Dispose();$response.Dispose();$sha.Dispose()}
    }
    @{sha256=$proof.sha256;downloads=$downloads;verifiedUtc=[DateTime]::UtcNow.ToString('o')}|ConvertTo-Json -Depth 6|Set-Content -LiteralPath (Join-Path $report 'DOWNLOAD-VERIFIED.json') -Encoding UTF8
}
$page=Invoke-WebRequest -Uri 'https://spudzware.net/launcher/' -UseBasicParsing -Headers $headers -TimeoutSec 30
$usesCatalog=$page.Content.Contains('/api/launcher/releases')
if(!$usesCatalog -and $page.Content.Contains('/assets/spudzware-launcher-live.js')){
    $loader=Invoke-WebRequest -Uri 'https://spudzware.net/assets/spudzware-launcher-live.js?v=20261108' -UseBasicParsing -Headers $headers -TimeoutSec 30
    $usesCatalog=$loader.Content.Contains('/api/launcher/releases') -and $loader.Content.Contains('result.latest[platform]') -and $loader.Content.Contains('String(record.version')
}
if(!$usesCatalog){throw 'Launcher page requires review of its download-catalog integration'}
$result=@{version=$proof.version;versionCode=$proof.versionCode;sha256=$proof.sha256;websiteCatalogMatches=$true;websitePageResponds=([int]$page.StatusCode -eq 200);websiteUsesCatalog=$usesCatalog;legacyOffers=$offers;currentClientNotOfferedSameVersion=$true;unrelatedPlatformReleasesUnchanged=$true;downloads=$downloads;headsetInstalled=$false;friendHeadsetVerified=$false;checkedUtc=[DateTime]::UtcNow.ToString('o')}
$result|ConvertTo-Json -Depth 10|Set-Content -LiteralPath (Join-Path $report 'LIVE-VERIFIED.json') -Encoding UTF8
$result|ConvertTo-Json -Depth 10
