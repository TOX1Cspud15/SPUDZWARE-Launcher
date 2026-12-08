# Local Windows installer. Run with the configured Rust/MSVC toolchain available.
$ErrorActionPreference = 'Stop'
Push-Location (Split-Path -Parent $PSScriptRoot)
try {
    & npm.cmd run tauri -- build --ci --no-sign --no-binary-patching --config scripts/desktop-setup.local.json -- --locked
    if ($LASTEXITCODE -ne 0) { throw 'Desktop installer build failed.' }
    $cargoOutput = if ($env:CARGO_TARGET_DIR) { $env:CARGO_TARGET_DIR } else { Join-Path (Get-Location) 'target' }
    $config = Get-Content -LiteralPath 'src-tauri/tauri.conf.json' -Raw | ConvertFrom-Json
    $generated = Join-Path $cargoOutput ("release/bundle/nsis/" + $config.productName + '_' + $config.version + '_x64-setup.exe')
    if (-not (Test-Path -LiteralPath $generated -PathType Leaf)) { throw 'Expected NSIS installer was not produced.' }
    New-Item -ItemType Directory -Path 'Output' -Force | Out-Null
    $destination = Join-Path (Get-Location) 'Output/SPUDZWARE-setup.exe'
    if (Test-Path -LiteralPath $destination) { throw 'Preserve or move the existing installer before packaging a replacement.' }
    Copy-Item -LiteralPath $generated -Destination $destination
    Get-FileHash -LiteralPath $destination -Algorithm SHA256
} finally {
    Pop-Location
}
