# Publisher-only Windows build. Keys/passwords stay outside the source directory.
[CmdletBinding()]
param(
  [Parameter(Mandatory=$true)]
  [ValidatePattern('^[0-9a-fA-F]{8}-([0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}$')]
  [string]$ClientId,
  [ValidateSet('consumers','common')]
  [string]$Authority = 'consumers'
)
$ErrorActionPreference = 'Stop'
if ([Guid]$ClientId -eq [Guid]::Empty) { throw 'Use your genuine registered public Application ID.' }
$previousClientId = $env:SPUDZWARE_MICROSOFT_CLIENT_ID
$previousAuthority = $env:SPUDZWARE_MICROSOFT_AUTHORITY
$previousDevelopmentBuild = $env:SPUDZWARE_DEVELOPMENT_BUILD
$previousSigningKey = $env:TAURI_SIGNING_PRIVATE_KEY
Push-Location (Split-Path -Parent $PSScriptRoot)
try {
  $env:SPUDZWARE_MICROSOFT_CLIENT_ID = $ClientId.Trim()
  $env:SPUDZWARE_MICROSOFT_AUTHORITY = $Authority
  $env:SPUDZWARE_DEVELOPMENT_BUILD = 'false'
  # Tauri build uses PRIVATE_KEY (path or content). The signer subcommand also
  # exposes PRIVATE_KEY_PATH; translate that publisher convenience variable here.
  if (-not $env:TAURI_SIGNING_PRIVATE_KEY -and $env:TAURI_SIGNING_PRIVATE_KEY_PATH) {
    if (-not (Test-Path -LiteralPath $env:TAURI_SIGNING_PRIVATE_KEY_PATH -PathType Leaf)) {
      throw 'The private signing file is unavailable on this publisher computer.'
    }
    $env:TAURI_SIGNING_PRIVATE_KEY = (Resolve-Path -LiteralPath $env:TAURI_SIGNING_PRIVATE_KEY_PATH).Path
  }
  if (-not $env:TAURI_SIGNING_PRIVATE_KEY) {
    throw 'Set your publisher signing-key environment variable locally. See AUTO_UPDATE.md.'
  }
  npm ci
  if ($LASTEXITCODE -ne 0) { throw 'npm ci failed.' }
  cargo fmt --all -- --check
  if ($LASTEXITCODE -ne 0) { throw 'Rust formatting failed.' }
  cargo test --locked -p launcher-core
  if ($LASTEXITCODE -ne 0) { throw 'Native tests failed.' }
  npm run release -- --bundles nsis -- --locked
  if ($LASTEXITCODE -ne 0) { throw 'The signed Tauri release build failed.' }
  $config = Get-Content -LiteralPath 'src-tauri/tauri.conf.json' -Raw | ConvertFrom-Json
  $installer = Join-Path 'target/release/bundle/nsis' ("SPUDZWARE Launcher_" + $config.version + '_x64-setup.exe')
  if (-not (Test-Path -LiteralPath $installer) -or -not (Test-Path -LiteralPath ($installer + '.sig'))) {
    throw 'The current signed NSIS artifact and matching .sig were not both produced.'
  }
  Write-Host 'Signed artifact and detached signature produced. Verify and publish using AUTO_UPDATE.md.'
}
finally {
  $env:SPUDZWARE_MICROSOFT_CLIENT_ID = $previousClientId
  $env:SPUDZWARE_MICROSOFT_AUTHORITY = $previousAuthority
  $env:SPUDZWARE_DEVELOPMENT_BUILD = $previousDevelopmentBuild
  $env:TAURI_SIGNING_PRIVATE_KEY = $previousSigningKey
  Pop-Location
}
