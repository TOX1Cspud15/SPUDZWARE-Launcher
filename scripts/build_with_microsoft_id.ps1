# Preserved publisher entry point; official distribution now requires signing.
param(
  [Parameter(Mandatory=$true)]
  [ValidatePattern('^[0-9a-fA-F]{8}-([0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}$')]
  [string]$ClientId,
  [ValidateSet('consumers','common')]
  [string]$Authority = 'consumers'
)
$ErrorActionPreference = 'Stop'
& (Join-Path $PSScriptRoot 'build_signed_release.ps1') -ClientId $ClientId -Authority $Authority
