# Use the installed ServerPC's existing SSH staging and schema-1 release catalog.
[CmdletBinding(SupportsShouldProcess, DefaultParameterSetName='Release')]
param(
    [Parameter(Mandatory)][string]$Artifact,
    [string]$Version,
    [ValidateSet('windows','android','quest')][string]$Platform,
    [ValidateSet('stable','beta','prerelease')][string]$Channel = 'stable',
    [string]$Notes = '',
    [string]$Signature,
    [string]$Server = '10.0.0.170',
    [string]$RemoteUser = 'spud',
    [string]$SshKey = '',
    [string]$AndroidBuildTools = (Join-Path $env:LOCALAPPDATA 'Android/Sdk/build-tools/35.0.0'),
    [Parameter(ParameterSetName='Release')][switch]$Publish,
    [Parameter(ParameterSetName='Release')][switch]$PublishOnly,
    [Parameter(ParameterSetName='Release')][switch]$ValidateOnly,
    [Parameter(Mandatory,ParameterSetName='PublicCheck')][switch]$VerifyPublicDownload
)
$ErrorActionPreference = 'Stop'
if ($PublishOnly -and -not $Publish) { throw 'Use -Publish together with -PublishOnly.' }
if ($RemoteUser -notmatch '^[a-z_][a-z0-9_-]{0,31}$' -or $Server -notmatch '^[a-zA-Z0-9][a-zA-Z0-9.-]*$') { throw 'Invalid SSH user or host.' }
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
. (Join-Path $root 'serverpc/updater/publisher/Publisher-FileHash.ps1')
$artifactFile = Get-Item -LiteralPath $Artifact
$extension = $artifactFile.Extension.ToLowerInvariant()
$code = $null
if ($extension -eq '.apk') {
    . (Join-Path $root 'serverpc/updater/publisher/Publisher-ApkVerify.ps1')
    $java = Join-Path (Split-Path $root -Parent) 'TOOLS/jdk17/bin/java.exe'
    $proof = Test-PublisherApk -Artifact $artifactFile.FullName -ToolsDirectory $AndroidBuildTools -AndroidSdk -JavaPath $java
    $detected = if ($proof.platform -eq 'quest-arm64') { 'quest' } else { 'android' }
    if ($Version -and $Version -cne $proof.version) { throw 'The selected version does not match the APK.' }
    $Version = $proof.version
    $digest = $proof.sha256
    $code = $proof.versionCode
    if ($code -lt 1) { throw 'APK versionCode must be positive.' }
} elseif ($extension -in @('.exe','.msi')) {
    $detected = 'windows'
    if (-not $Signature) { $Signature = $artifactFile.FullName + '.sig' }
    $verifyArgs = @((Join-Path $root 'scripts/verify_windows_update.mjs'), $artifactFile.FullName, $Signature)
    if ($Version) { $verifyArgs += $Version }
    $verified = & node @verifyArgs
    if ($LASTEXITCODE -ne 0) { throw 'Windows installer signature or version verification failed.' }
    $proof = $verified | ConvertFrom-Json
    $Version = $proof.version
    $digest = $proof.sha256
    $signatureLine = [IO.File]::ReadAllText((Get-Item -LiteralPath $Signature).FullName).Trim()
    $Notes = ($Notes.Trim() + "`nSPUDZWARE-TAURI-SIGNATURE-V1 " + $signatureLine).Trim()
} else { throw 'Choose a signed SPUDZWARE APK, setup EXE or MSI.' }
if ($Platform -and $Platform -ne $detected) { throw 'The installer belongs to another platform.' }
$Platform = $detected
if ($Version -cnotmatch '^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(?:-[0-9A-Za-z]+(?:[.-][0-9A-Za-z]+)*)?$' -or $Version.Length -gt 80) { throw 'Use the exact application version.' }
if ($Channel -eq 'stable' -and $Version.Contains('-')) { throw 'A prerelease version cannot be published to Stable.' }
$Notes = $Notes.Replace("`r`n", "`n")
if ($Notes.Length -gt 1500 -or $Notes.Contains([char]0) -or $Notes.Contains("`r")) { throw 'Release notes and signature must fit the catalog limit of 1,500 characters.' }
Write-Host "$Platform $Version ($Channel) | $($artifactFile.Length) bytes | SHA-256 $digest"

function Confirm-PublicInstaller {
    $origin = 'https://api.spudzware.net'
    $public = Invoke-RestMethod -Uri "$origin/api/launcher/releases" -Headers @{'Cache-Control'='no-cache'} -MaximumRedirection 0 -TimeoutSec 30
    $live = $public.latest.PSObject.Properties[$Platform].Value
    if (-not $public.ok -or $public.schema_version -ne 1 -or $live.platform -cne $Platform -or
        $live.version -cne $Version -or $live.channel -cne $Channel -or $live.sha256 -cne $digest -or
        $live.sizeBytes -ne $artifactFile.Length) {
        throw 'The public catalog does not match this signed installer.'
    }
    $buildId = [string]$live.buildId
    $path = "/api/launcher/releases/$Platform/$buildId/download"
    $filename = [string]$live.filename
    if ($buildId -cnotmatch '^[a-zA-Z0-9][a-zA-Z0-9._-]{0,79}$' -or $buildId.Contains('..') -or
        $live.downloadUrl -cne $path -or $filename -cnotmatch '^[a-zA-Z0-9][a-zA-Z0-9._-]{0,179}$' -or
        [IO.Path]::GetExtension($filename) -ine $extension) {
        throw 'The public catalog returned an invalid installer link or filename.'
    }

    # The site uses a normal GET. Read only a short prefix even if the CDN ignores Range.
    $prefixLength = [int][Math]::Min(4096L, $artifactFile.Length)
    $request = [Net.HttpWebRequest]::Create("$origin$path")
    $request.Method = 'GET'
    $request.AllowAutoRedirect = $false
    $request.UseDefaultCredentials = $false
    $request.Timeout = 30000
    $request.ReadWriteTimeout = 15000
    $request.AddRange(0, $prefixLength - 1)
    $response = $request.GetResponse()
    try {
        $status = [int]$response.StatusCode
        $full = $status -eq 200 -and $response.ContentLength -eq $artifactFile.Length
        $partial = $status -eq 206 -and $response.ContentLength -eq $prefixLength -and
            $response.Headers['Content-Range'] -ceq "bytes 0-$($prefixLength - 1)/$($artifactFile.Length)"
        if (-not ($full -or $partial)) { throw 'The public download did not return the expected installer size.' }

        $attachment = [Net.Mime.ContentDisposition]::new($response.Headers['Content-Disposition'])
        if ($attachment.DispositionType -ine 'attachment' -or $attachment.FileName -cne $filename) {
            throw 'The public download did not provide the expected installer filename.'
        }

        $local = [IO.BinaryReader]::new([IO.File]::OpenRead($artifactFile.FullName))
        try { $expectedPrefix = [Convert]::ToBase64String($local.ReadBytes($prefixLength)) }
        finally { $local.Dispose() }
        $remote = [IO.BinaryReader]::new($response.GetResponseStream())
        try { $downloadPrefix = [Convert]::ToBase64String($remote.ReadBytes($prefixLength)) }
        finally { $remote.Dispose() }
        if ($downloadPrefix -cne $expectedPrefix) { throw 'The public download did not start with the signed installer bytes.' }
    } finally { $response.Dispose() }

    Write-Host "Confirmed public installer download for $Platform $Version."
}

if ($VerifyPublicDownload) { Confirm-PublicInstaller; return }
$action = if ($PublishOnly) { 'Approve staged' } else { 'Stage' }
if ($ValidateOnly -or -not $PSCmdlet.ShouldProcess("$RemoteUser@$Server", "$action $Platform $Version")) { return }

if (-not $SshKey) {
    $candidate = Join-Path $HOME '.ssh/spudzware_updater_ed25519'
    if (Test-Path -LiteralPath $candidate -PathType Leaf) { $SshKey = $candidate }
}
$connection = @('-o','ServerAliveInterval=30','-o','ServerAliveCountMax=10')
if ($SshKey) { $connection += @('-i',(Get-Item -LiteralPath $SshKey).FullName) }
$remote = "$RemoteUser@$Server"
$data = "/home/$RemoteUser/Desktop/SPUDZWAREdata"
$directory = "$data/launcher-releases/incoming"
$remoteArtifact = "$directory/$digest$extension"
$publisher = Join-Path $PSScriptRoot 'publish_launcher_release.py'
$publisherHash = Get-PublisherFileHash $publisher
$remotePublisher = "$directory/publish-$publisherHash.py"
$encoded = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($Notes))
$codeArg = if ($code) { " --version-code $code" } else { '' }
$command = "python3 '$remotePublisher' --platform '$Platform' --file '$remoteArtifact' --expected-sha256 '$digest' --version '$Version' --channel '$Channel' --notes-base64 '$encoded' --data-dir '$data'$codeArg"

function RunSsh([string]$Command) {
    & ssh @connection $remote $Command
    if ($LASTEXITCODE -ne 0) { throw 'ServerPC release operation failed.' }
}
if (-not $PublishOnly) {
    RunSsh "umask 077; mkdir -p '$directory'"
    foreach ($upload in @(@{local=$artifactFile.FullName;path=$remoteArtifact;hash=$digest},@{local=$publisher;path=$remotePublisher;hash=$publisherHash})) {
        $temporary = "$directory/upload-$([Guid]::NewGuid().ToString('N')).part"
        $destination = $upload.path
        $hash = $upload.hash
        & scp @connection $upload.local "${remote}:$temporary"
        if ($LASTEXITCODE -ne 0) { throw 'Upload interrupted. No release was approved.' }
        RunSsh "set -e; printf '%s  %s
' '$hash' '$temporary' | sha256sum -c; if ! ln '$temporary' '$destination' 2>/dev/null; then printf '%s  %s
' '$hash' '$destination' | sha256sum -c; fi; rm -- '$temporary'"
    }
    RunSsh $command
}
if ($Publish) {
    $approval = Read-Host "Type PUBLISH to approve $Platform $Version ($Channel)"
    if ($approval -cne 'PUBLISH') { Write-Host 'Publication cancelled.'; return }
    RunSsh "$command --publish --publish-only"
    try { Confirm-PublicInstaller }
    catch { throw "Publication ran, but the public installer check failed. Recheck with -VerifyPublicDownload before publishing again. $($_.Exception.Message)" }
} else {
    Write-Host 'Staged. Re-run the same arguments with -Publish -PublishOnly to approve without re-uploading.'
}
