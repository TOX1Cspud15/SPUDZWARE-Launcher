# User-authorized Windows 1.1.1 publication, gated on local and actual UI tests.
[CmdletBinding()]
param([switch]$Publish)
$ErrorActionPreference='Stop'
$root=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..\..'))
$report=Join-Path $root 'Reports\desktop-library111'
$version='1.1.1'
$base='https://api.spudzware.net/api/launcher/update/admin/'
. (Join-Path $root 'serverpc\updater\publisher\Publisher-Http.ps1')
. (Join-Path $root 'serverpc\updater\publisher\Publisher-Preferences.ps1')
. (Join-Path $root 'serverpc\updater\publisher\Publisher-FileHash.ps1')
$saved=Read-PublisherPreferences
if(-not $saved.remember -or -not $saved.token){throw 'A remembered publisher token is required. No credentials were printed or changed.'}
$token=Unprotect-PublisherSecret ([string]$saved.token)
$headers=@{Authorization='Bearer '+$token.Trim()}
try {
    $before=Invoke-PublisherHttpRequest -Method GET -Uri ($base+'status') -Headers $headers -TimeoutSec 30
    if($before.ok -ne $true){throw 'Publisher sign-in check did not complete'}
    $previous=$before.registry.channels.stable.'windows-x86_64'
    $summary=[pscustomobject]@{checkedAt=[DateTime]::UtcNow.ToString('o');authenticated=$true;platform='windows-x86_64';channel='stable';currentVersion=$previous.version;sha256=$previous.sha256;filename=$previous.filename}
    $summary|ConvertTo-Json|Set-Content -LiteralPath (Join-Path $report 'LIVE-BEFORE.json') -Encoding UTF8
    if(-not $Publish){$summary|ConvertTo-Json;return}
    $ui=[IO.File]::ReadAllText((Join-Path $report 'WINDOWS-UI-TEST.json'),[Text.Encoding]::UTF8)|ConvertFrom-Json
    if($ui.status -ne 'passed' -or $ui.version -ne $version -or -not $ui.installedLauncherTested -or -not $ui.reopenPassed){throw 'Successful installed Windows startup/reopen testing is required before publication'}
    foreach($mode in @('core-tests','app-tests','hosting-memory-test','build')) {
        $check=[IO.File]::ReadAllText((Join-Path $report ($mode+'.json')),[Text.Encoding]::UTF8)|ConvertFrom-Json
        if($check.exitCode -ne 0){throw ('Incomplete release check: '+$mode)}
    }
    foreach($name in @('UI-TESTS','PUBLIC-UI-CHECKS','HOSTING-CHECKS','RELEASE-NOTES-VISUAL','PROCESS-OWNERSHIP')) {
        $check=[IO.File]::ReadAllText((Join-Path $report ($name+'.json')),[Text.Encoding]::UTF8)|ConvertFrom-Json
        if($check.status -ne 'passed'){throw ('Incomplete release check: '+$name)}
    }
    $artifact=Join-Path $root ('Output\SPUDZWARE-Windows-Update-Publisher\builds\SPUDZWARE-setup-'+$version+'.exe')
    $signature=$artifact+'.sig'
    $proof=& node (Join-Path $root 'scripts\verify_windows_update.mjs') $artifact $signature $version
    if($LASTEXITCODE -ne 0){throw 'Exact installer/signature/version verification failed'}
    $verified=($proof -join "`n")|ConvertFrom-Json
    if($verified.signatureVerified -ne $true){throw 'Signature check did not complete'}
    $local=Get-Item -LiteralPath $artifact
    $hash=Get-PublisherFileHash $artifact
    $expected=[IO.File]::ReadAllText((Join-Path $report 'ARTIFACT.json'),[Text.Encoding]::UTF8)|ConvertFrom-Json
    if($hash -ne ($expected.files|Where-Object {$_.path -like '*SPUDZWARE-setup.exe'}).sha256){throw 'The tested installer changed'}
    if($previous -and [version]$previous.version -gt [version]$version){throw 'A newer Stable release is already live; refusing to downgrade it'}
    if($previous -and $previous.version -eq $version) {
        if($previous.sha256 -ne $hash){throw 'The live version has different bytes; existing releases cannot be replaced'}
        Write-Output 'This exact release is already live. No upload or publication was repeated.'
        return
    }
    $headers['X-SPUDZWARE-SHA256']=$hash
    $uploaded=Invoke-PublisherHttpRequest -Method PUT -Uri ($base+'artifacts/'+[uri]::EscapeDataString($local.Name)) -Headers $headers -InFile $local.FullName -ContentType 'application/octet-stream' -TimeoutSec 600
    if($uploaded.ok -ne $true -or $uploaded.sha256 -ne $hash -or [long]$uploaded.size -ne $local.Length){throw 'Upload receipt does not match the tested installer'}
    $uploaded|ConvertTo-Json -Depth 4|Set-Content -LiteralPath (Join-Path $report 'UPLOAD-RECEIPT.json') -Encoding UTF8
    $notes=[IO.File]::ReadAllText((Join-Path $root ('Output\desktop-ready-'+$version+'\RELEASE-NOTES.txt')),[Text.Encoding]::UTF8).Trim()
    $payload=@{platform='windows-x86_64';channel='stable';version=$version;filename=$uploaded.filename;sha256=$hash;notes=$notes;required=$true;minimumVersion=$version;signature=[IO.File]::ReadAllText($signature,[Text.Encoding]::UTF8).Trim()}
    $published=Invoke-PublisherHttpRequest -Method POST -Uri ($base+'publish') -Headers $headers -Body ([Text.Encoding]::UTF8.GetBytes(($payload|ConvertTo-Json -Depth 5))) -TimeoutSec 60
    if($published.ok -ne $true -or $published.status -ne 'LIVE' -or $published.release.version -ne $version -or $published.release.sha256 -ne $hash){throw 'Unexpected publication reply; inspect live status before retrying'}
    $published|ConvertTo-Json -Depth 6|Set-Content -LiteralPath (Join-Path $report 'PUBLISH-RECEIPT.json') -Encoding UTF8
    $after=Invoke-PublisherHttpRequest -Method GET -Uri ($base+'status') -Headers $headers -TimeoutSec 30
    $live=$after.registry.channels.stable.'windows-x86_64'
    if($live.version -ne $version -or $live.sha256 -ne $hash -or $live.required -ne $true){throw 'Live registry did not confirm the release'}
    [pscustomobject]@{status='published';version=$live.version;channel=$live.channel;sha256=$live.sha256;required=$live.required;url=$published.release.url;existingServicesChanged=$false}|ConvertTo-Json|Set-Content -LiteralPath (Join-Path $report 'LIVE-AFTER.json') -Encoding UTF8
    Write-Output ('Published tested Windows '+$version+' to Stable; exact upload hash and live registry match.')
} finally {
    $headers.Clear();$token=$null;$saved=$null
}
