$ErrorActionPreference='Stop'
$root=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
. (Join-Path $root 'serverpc/updater/publisher/Publisher-FileHash.ps1')
$parent=Join-Path $root 'Build'
$folder=Join-Path $parent ('publisher-hash-'+[guid]::NewGuid().ToString('N'))
[void][IO.Directory]::CreateDirectory($folder)
$oldAutoLoading=$PSModuleAutoLoadingPreference
try {
  # Reproduce the absent optional command without modifying the PC's PowerShell installation.
  $PSModuleAutoLoadingPreference='None'
  function Get-FileHash { throw 'The publisher must not call this unavailable command.' }
  $path=Join-Path $folder 'setup with spaces.exe'
  [IO.File]::WriteAllBytes($path,[byte[]]@())
  if ((Get-PublisherFileHash $path) -ne 'e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855') {throw 'Empty-file SHA-256 failed'}
  [IO.File]::WriteAllBytes($path,[Text.Encoding]::UTF8.GetBytes('abc'))
  $before=Get-PublisherFileHash $path
  if ($before -ne 'ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad') {throw 'Known SHA-256 fixture failed'}
  [IO.File]::WriteAllBytes($path,[Text.Encoding]::UTF8.GetBytes('changed'))
  if ((Get-PublisherFileHash $path) -eq $before) {throw 'Changed artifact was not detected'}
  [IO.File]::Delete($path)
  $failed=$false;try{Get-PublisherFileHash $path}catch{$failed=$true}
  if (-not $failed) {throw 'Missing file was accepted'}
  $setup=Join-Path $root 'Output/desktop-ready-0.4.12/SPUDZWARE-setup.exe'
  if ((Get-PublisherFileHash $setup) -ne 'fe7081f508a83853da35334a8bbe544a9b16e79579aec3b406856cdf49155ba4') {throw 'Actual 0.4.12 installer SHA-256 changed'}
  $manager=[IO.File]::ReadAllText((Join-Path $root 'serverpc/updater/publisher/SPUDZWARE-Release-Manager.ps1'))
  if ($manager.Contains('Get-FileHash') -or -not $manager.Contains('$hash=Get-PublisherFileHash $file.FullName') -or -not $manager.Contains('(Get-PublisherFileHash $artifact.Text) -ne $script:uploaded.sha256')) {throw 'Both upload and publish must use the compatible hash helper'}
  $PSModuleAutoLoadingPreference=$oldAutoLoading
  $result=@{status='passed';scope='Windows PowerShell with automatic module loading disabled and Get-FileHash forced unavailable; no upload, publication or credentials';checks=@('Known empty/abc SHA-256 vectors','Paths containing spaces','Changed build recheck','File handles released','Missing files rejected','Original 0.4.12 installer hash preserved','Upload and publish both use .NET hashing')}
  $result|ConvertTo-Json -Depth 4|Set-Content -Encoding UTF8 (Join-Path $root 'Reports/desktop-ready0412/PUBLISHER-HASH-FIX.json')
  Write-Output 'PASS: publisher hashing works without Get-FileHash; original installer and publish-time recheck preserved.'
} finally {
  $PSModuleAutoLoadingPreference=$oldAutoLoading
  $verified=[IO.Path]::GetFullPath($folder)
  if ([IO.Path]::GetDirectoryName($verified) -ne [IO.Path]::GetFullPath($parent) -or [IO.Path]::GetFileName($verified) -notlike 'publisher-hash-*') {throw 'Unsafe fixture cleanup path'}
  Remove-Item -LiteralPath $verified -Recurse -Force
}
