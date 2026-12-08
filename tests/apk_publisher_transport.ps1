param([string]$Origin,[string]$Artifact,[string]$Report)
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot '../serverpc/updater/publisher/Publisher-FileHash.ps1')
. (Join-Path $PSScriptRoot '../serverpc/updater/publisher/Publisher-Http.ps1')
. (Join-Path $PSScriptRoot '../serverpc/updater/publisher/Publisher-ChunkedUpload.ps1')
$headers=@{Authorization='Bearer fixture-apk-delivery-token-000000000000000'}
$digest=Get-PublisherFileHash $Artifact
$receipt=Send-PublisherChunkedArtifact -AdminUri ($Origin+'/api/launcher/update/admin/') -Headers $headers -Artifact $Artifact -Sha256 $digest -Progress {} -Cancelled {$false}
if ($receipt.sha256 -ne $digest -or $receipt.complete -ne $true -or $receipt.published -ne $false) { throw 'APK transport receipt failed.' }
[IO.File]::WriteAllText($Report,($receipt|ConvertTo-Json -Depth 4),(New-Object Text.UTF8Encoding($false)))
Write-Output ('PASS: exact '+$receipt.size+' APK bytes uploaded resumably; not published.')
