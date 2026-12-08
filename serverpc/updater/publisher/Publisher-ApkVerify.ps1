function Test-PublisherApk {
  param([string]$Artifact,[string]$ToolsDirectory,[string]$JavaPath,[switch]$AndroidSdk)
  if (-not (Test-Path -LiteralPath $Artifact -PathType Leaf) -or [IO.Path]::GetExtension($Artifact) -ne '.apk') { throw 'Choose a finished signed APK.' }
  $java=Join-Path $ToolsDirectory 'java-path.txt'
  if(-not $JavaPath){$JavaPath=if(Test-Path -LiteralPath $java){[IO.File]::ReadAllText($java).Trim()}else{''}}
  if (-not (Test-Path -LiteralPath $javaPath -PathType Leaf)) { $javaPath=(Get-Command java.exe -ErrorAction Stop).Source }
  $apksigner=Join-Path $ToolsDirectory $(if($AndroidSdk){'lib/apksigner.jar'}else{'apksigner.jar'});$aapt=Join-Path $ToolsDirectory 'aapt2.exe'
  if (-not (Test-Path -LiteralPath $apksigner) -or -not (Test-Path -LiteralPath $aapt)) { throw 'APK verification tools are missing. Select the installed Android SDK build tools or extract the complete APK Publisher package.' }
  $proof=(& $javaPath -Xmx128m -jar $apksigner verify --verbose --print-certs $Artifact 2>&1) -join "`n"
  if ($LASTEXITCODE -ne 0) { throw 'APK signature verification failed. Nothing was uploaded.' }
  $match=[regex]::Match($proof,'Signer #1 certificate SHA-256 digest: ([a-fA-F0-9]{64})')
  $expected='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'
  if (-not $match.Success -or $match.Groups[1].Value.ToLowerInvariant() -ne $expected -or $proof -match 'Signer #2 certificate') { throw 'APK signer does not match the existing SPUDZWARE apps.' }
  $badging=(& $aapt dump badging $Artifact 2>&1) -join "`n"
  if ($LASTEXITCODE -ne 0) { throw 'APK identity could not be read.' }
  $identity=[regex]::Match($badging,"package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']+)'")
  if (-not $identity.Success) { throw 'APK version metadata is missing.' }
  $id=$identity.Groups[1].Value
  $platform=if($id -eq 'net.spudzware.launcher.mobile'){'android'}elseif($id -eq 'net.spudzware.launcher.quest'){'quest-arm64'}else{throw 'This APK is not a Mobile or Meta launcher.'}
  if ($platform -eq 'quest-arm64' -and $badging -notmatch "native-code: 'arm64-v8a'\s*(\r?\n|$)") { throw 'Meta APK must contain only its ARM64 runtime.' }
  @{platform=$platform;packageId=$id;versionCode=[long]$identity.Groups[2].Value;version=$identity.Groups[3].Value;signerSha256=$expected;sha256=(Get-PublisherFileHash $Artifact);size=(Get-Item -LiteralPath $Artifact).Length}
}
