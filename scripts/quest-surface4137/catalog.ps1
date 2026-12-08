param([ValidateSet('Stage','Publish','Check')][string]$Phase='Stage')
$ErrorActionPreference='Stop'
$root='D:\SPUDZWARE\New'
$proof=Get-Content -Raw -LiteralPath (Join-Path $root 'Reports\quest-startup-passthrough-20261123\VERIFIED.json')|ConvertFrom-Json
$notes=[IO.File]::ReadAllText((Join-Path $root 'Output\Meta-4137\RELEASE-NOTES.txt')).Trim()
$arguments=@{Artifact=$proof.artifact;Platform='quest';Channel='stable';Notes=$notes;SshKey='C:\Users\dmcgu\.ssh\spudzware_updater_ed25519'}
if($Phase -eq 'Publish'){$arguments.Publish=$true;$arguments.PublishOnly=$true}
if($Phase -eq 'Check'){$arguments.VerifyPublicDownload=$true}
& (Join-Path $root 'scripts\serverpc-releases\UPLOAD_LAUNCHER_APKS.ps1') @arguments
if($LASTEXITCODE -ne 0){exit $LASTEXITCODE}
