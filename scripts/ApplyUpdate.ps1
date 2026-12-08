# The Windows packager substitutes the verified release executable SHA-256.
# This manual update does not use or bypass the signed in-app updater.
[CmdletBinding()]
param(
    [string]$InstallDirectory = (Join-Path $env:LOCALAPPDATA 'SPUDZWARE Launcher')
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$expectedHash = '__RELEASE_SHA256__'
if ($expectedHash -notmatch '^[a-fA-F0-9]{64}$') {
    throw 'Use ApplyUpdate.ps1 from the packaged Windows release.'
}
$source = Join-Path $PSScriptRoot 'spudzware-launcher.exe'
if (-not (Test-Path -LiteralPath $source -PathType Leaf)) {
    throw 'Extract the whole Windows ZIP before applying the update.'
}
if ((Get-FileHash -LiteralPath $source -Algorithm SHA256).Hash -ne $expectedHash) {
    throw 'The update executable does not match its release checksum. Extract a fresh copy.'
}
if (Get-Process -Name 'spudzware-launcher' -ErrorAction SilentlyContinue) {
    throw 'Close SPUDZWARE first. Use Stop Hosting & Exit if a local server is running.'
}
if (-not (Test-Path -LiteralPath $InstallDirectory -PathType Container)) {
    throw 'The installed folder was not found. Run the preserved installer first, or pass -InstallDirectory with its actual folder.'
}
$folder = (Resolve-Path -LiteralPath $InstallDirectory).ProviderPath
$target = Join-Path $folder 'spudzware-launcher.exe'
if (-not (Test-Path -LiteralPath $target -PathType Leaf)) {
    throw 'The selected folder does not contain an installed SPUDZWARE launcher.'
}
$product = [System.Diagnostics.FileVersionInfo]::GetVersionInfo($target).ProductName
if ($product -ne 'SPUDZWARE Launcher') {
    throw 'The selected executable is not identified as SPUDZWARE Launcher. No file was changed.'
}
if ((Get-FileHash -LiteralPath $target -Algorithm SHA256).Hash -eq $expectedHash) {
    Write-Output 'SPUDZWARE Launcher 0.2.0 is already installed.'
    return
}
$suffix = [DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss') + '-' + [Guid]::NewGuid().ToString('N').Substring(0, 8)
$stage = Join-Path $folder ('spudzware-update-' + $suffix + '.tmp')
$backup = Join-Path $folder ('spudzware-launcher.previous-' + $suffix + '.exe.bak')
try {
    Copy-Item -LiteralPath $source -Destination $stage
    if ((Get-FileHash -LiteralPath $stage -Algorithm SHA256).Hash -ne $expectedHash) {
        throw 'The staged update failed checksum verification. The installed launcher was kept.'
    }
    [System.IO.File]::Replace($stage, $target, $backup, $true)
    Write-Output 'SPUDZWARE Launcher 0.2.0 installed. Your launcher data and worlds were kept.'
    Write-Output ('Previous executable: ' + $backup)
    Write-Output 'Start SPUDZWARE from your existing shortcut.'
}
finally {
    if (Test-Path -LiteralPath $stage) {
        Remove-Item -LiteralPath $stage
    }
}
