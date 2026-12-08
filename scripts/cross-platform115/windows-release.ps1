param([ValidateSet('Prepare','StageClient','PublishClient')][string]$Phase='Prepare')
$ErrorActionPreference='Stop'
$root='D:\SPUDZWARE\New'
$report=Join-Path $root 'Reports\cross-platform115\pc'
$out=Join-Path $root 'Output\desktop-ready-1.1.15'
$artifact=Join-Path $out 'SPUDZWARE-setup-1.1.15.exe'
$publisher=Join-Path $root 'serverpc\updater\publisher'
. (Join-Path $publisher 'Publisher-Preferences.ps1')
. (Join-Path $publisher 'Publisher-Http.ps1')
$preferences=Read-PublisherPreferences
if($Phase -eq 'Prepare'){
    $compiled='C:\Users\dmcgu\AppData\Local\Temp\spudzware-windows-1.1.13-cargo\release\bundle\nsis\SPUDZWARE launcher_1.1.15_x64-setup.exe'
    if((Get-Item -LiteralPath $compiled).VersionInfo.ProductVersion -ne '1.1.15'){throw 'The compiled installer version is not 1.1.15.'}
    New-Item -ItemType Directory -Path $out -Force|Out-Null
    Copy-Item -LiteralPath $compiled -Destination $artifact
    if(!$preferences.keyPath -or !$preferences.signingPassword){throw 'The saved original signing identity is unavailable.'}
    & (Join-Path $root 'scripts\Sign-Windows-Update.ps1') -Artifact $artifact -Version '1.1.15' -PrivateKeyPath $preferences.keyPath -RememberPassword
    if($LASTEXITCODE -ne 0){throw 'Signature verification failed.'}
    $hash=(Get-FileHash -LiteralPath $artifact -Algorithm SHA256).Hash.ToLowerInvariant()
    $notes=(Get-Content -Raw -LiteralPath (Join-Path $root 'src\lib\release-notes.json')|ConvertFrom-Json).notes
    [IO.File]::WriteAllText((Join-Path $out 'RELEASE-NOTES.txt'),$notes+[Environment]::NewLine)
    [IO.File]::WriteAllText((Join-Path $out 'SHA256SUMS.txt'),$hash+'  '+[IO.Path]::GetFileName($artifact)+[Environment]::NewLine)
    $delivery=Join-Path $root 'Output\SPUDZWARE-Windows-Update-Publisher\builds'
    New-Item -ItemType Directory -Path $delivery -Force|Out-Null
    Copy-Item -LiteralPath $artifact,($artifact+'.sig') -Destination $delivery
    $preferences.artifact=Join-Path $delivery ([IO.Path]::GetFileName($artifact))
    $preferences.signature=$preferences.artifact+'.sig';$preferences.version='1.1.15';$preferences.notes=$notes
    $preferences.minimum='1.1.15'
    Save-PublisherPreferences $preferences
    foreach($defaultsPath in @((Join-Path $publisher 'windows-defaults.json'),(Join-Path $root 'Output\SPUDZWARE-Windows-Update-Publisher\serverpc\updater\publisher\windows-defaults.json'))){
        if(Test-Path -LiteralPath $defaultsPath){
            $defaults=Get-Content -Raw -LiteralPath $defaultsPath|ConvertFrom-Json
            $defaults.version='1.1.15';$defaults.notes=$notes
            $defaults.artifact=[regex]::Replace([string]$defaults.artifact,'SPUDZWARE-setup-[^/\\]+\.exe','SPUDZWARE-setup-1.1.15.exe')
            [IO.File]::WriteAllText($defaultsPath,($defaults|ConvertTo-Json -Depth 4))
        }
    }
    $proof=@{version='1.1.15';artifact=$artifact;sha256=$hash;size=(Get-Item -LiteralPath $artifact).Length;signature=[IO.File]::ReadAllText($artifact+'.sig').Trim();installed=$false;published=$false}
    [IO.File]::WriteAllText((Join-Path $report 'VERIFIED.json'),($proof|ConvertTo-Json -Depth 4))
    $entry=Join-Path $root 'Output\SPUDZWARE-Windows-Update-Publisher\OPEN SPUDZWARE WINDOWS PUBLISHER.vbs'
    Start-Process -FilePath wscript.exe -ArgumentList ('"'+$entry+'"') -WindowStyle Hidden
    Write-Host "Signed and verified Windows 1.1.15; SHA-256 $hash"
    return
}
$proof=Get-Content -Raw -LiteralPath (Join-Path $report 'VERIFIED.json')|ConvertFrom-Json
if((Get-FileHash -LiteralPath $artifact -Algorithm SHA256).Hash.ToLowerInvariant() -cne $proof.sha256){throw 'The signed artifact changed.'}
$admin='https://api.spudzware.net/api/launcher/update/admin/'
$headers=@{Authorization='Bearer '+(Unprotect-PublisherSecret $preferences.token)}
$status=Invoke-PublisherHttpRequest -Method GET -Uri ($admin+'status') -Headers $headers -TimeoutSec 30
if($status.ok -ne $true){throw 'Publisher sign-in check failed.'}
if($Phase -eq 'StageClient'){
    $headers['X-SPUDZWARE-SHA256']=$proof.sha256
    $receipt=Invoke-PublisherHttpRequest -Method PUT -Uri ($admin+'artifacts/'+[IO.Path]::GetFileName($artifact)) -Headers $headers -InFile $artifact -ContentType 'application/octet-stream' -TimeoutSec 600
    if($receipt.sha256 -cne $proof.sha256 -or [long]$receipt.size -ne [long]$proof.size){throw 'Updater staging receipt differs from the signed installer.'}
    [IO.File]::WriteAllText((Join-Path $report 'CLIENT-STAGING.json'),($receipt|ConvertTo-Json -Depth 5))
    Write-Host 'Windows client artifact staged privately.'
    return
}
$receipt=Get-Content -Raw -LiteralPath (Join-Path $report 'CLIENT-STAGING.json')|ConvertFrom-Json
$notes=[IO.File]::ReadAllText((Join-Path $out 'RELEASE-NOTES.txt')).Trim()
$payload=@{platform='windows-x86_64';channel='stable';version='1.1.15';filename=$receipt.filename;sha256=$proof.sha256;notes=$notes;required=$true;minimumVersion='1.1.15';signature=$proof.signature}
$result=Invoke-PublisherHttpRequest -Method POST -Uri ($admin+'publish') -Headers $headers -Body ([Text.Encoding]::UTF8.GetBytes(($payload|ConvertTo-Json -Depth 4))) -TimeoutSec 120
if($result.release.version -cne '1.1.15' -or $result.release.sha256 -cne $proof.sha256){throw 'Updater publication differs from the signed installer.'}
[IO.File]::WriteAllText((Join-Path $report 'CLIENT-PUBLISHED.json'),($result.release|ConvertTo-Json -Depth 5))
Write-Host 'Windows Stable client update 1.1.15 published.'
