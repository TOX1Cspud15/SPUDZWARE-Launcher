param([switch]$WindowsOnly, [switch]$StartupCheck, [string]$PreviewPath)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Windows.Forms
Add-Type -AssemblyName System.Drawing
. (Join-Path $PSScriptRoot 'Publisher-Preferences.ps1')
. (Join-Path $PSScriptRoot 'Publisher-FileHash.ps1')
. (Join-Path $PSScriptRoot 'Publisher-Http.ps1')
[System.Windows.Forms.Application]::EnableVisualStyles()
$form = New-Object System.Windows.Forms.Form
$form.Text = 'SPUDZWARE Release Manager'
if ($WindowsOnly) { $form.Text = 'SPUDZWARE Windows Update Publisher' }
$form.Size = New-Object System.Drawing.Size(790,930)
$form.MinimumSize = New-Object System.Drawing.Size(790,650)
$form.AutoScaleMode = 'Dpi'
$form.StartPosition = 'CenterScreen'
$form.BackColor = [System.Drawing.Color]::FromArgb(16,16,22)
$form.ForeColor = [System.Drawing.Color]::White
$form.Font = New-Object System.Drawing.Font('Segoe UI',10)
$form.AutoScroll = $true
$heading=New-Object System.Windows.Forms.Label; $heading.Text='SPUDZWARE  /  Update Publisher'; $heading.Font=New-Object System.Drawing.Font('Segoe UI Semibold',19); $heading.Location=New-Object System.Drawing.Point(22,20);$heading.Size=New-Object System.Drawing.Size(720,38);$form.Controls.Add($heading)
$hint=New-Object System.Windows.Forms.Label; $hint.Text='1  Choose & sign     >     2  Upload privately     >     3  Confirm publish'; $hint.ForeColor=[Drawing.Color]::FromArgb(191,177,221);$hint.Location=New-Object Drawing.Point(24,66);$hint.Size=New-Object Drawing.Size(710,30);$form.Controls.Add($hint)
$y = 96
function Label($text) { $l=New-Object System.Windows.Forms.Label; $l.Text=$text; $l.Location=New-Object System.Drawing.Point(22,$script:y); $l.Size=New-Object System.Drawing.Size(180,28); $form.Controls.Add($l) }
function TextBox($width=490,$password=$false) { $t=New-Object System.Windows.Forms.TextBox; $t.Location=New-Object System.Drawing.Point(210,$script:y); $t.Size=New-Object System.Drawing.Size($width,28); $t.BackColor=[System.Drawing.Color]::FromArgb(31,29,40); $t.ForeColor=[System.Drawing.Color]::White; if($password){$t.UseSystemPasswordChar=$true}; $form.Controls.Add($t); return $t }
function NextRow($height=34) { $script:y += $height }
function Choice($values) { $c=New-Object System.Windows.Forms.ComboBox; $c.Location=New-Object System.Drawing.Point(210,$script:y); $c.Size=New-Object System.Drawing.Size(250,28); $c.DropDownStyle='DropDownList'; [void]$c.Items.AddRange($values); $c.SelectedIndex=0; $form.Controls.Add($c); return $c }
Label 'API'; $api=TextBox; $api.Text='https://api.spudzware.net'; $api.ReadOnly=$true; NextRow
Label 'Publisher token'; $token=TextBox 490 $true; NextRow
$remember=New-Object System.Windows.Forms.CheckBox;$remember.Text='Remember credentials on this Windows account (encrypted)';$remember.Checked=$true;$remember.Location=New-Object Drawing.Point(210,$y);$remember.Size=New-Object Drawing.Size(510,28);$form.Controls.Add($remember);NextRow 34
function Button($text,$x,$width=162) { $b=New-Object System.Windows.Forms.Button; $b.Text=$text; $b.Location=New-Object System.Drawing.Point($x,$script:y); $b.Size=New-Object System.Drawing.Size($width,36);$b.FlatStyle='Flat';$b.FlatAppearance.BorderColor=[Drawing.Color]::FromArgb(79,68,105);$b.BackColor=[Drawing.Color]::FromArgb(39,34,51); $form.Controls.Add($b); return $b }
$save=Button 'Save settings' 210 190;$forget=Button 'Forget saved credentials' 410 290;NextRow 48
if ($WindowsOnly) { $platform=New-Object Windows.Forms.ComboBox;[void]$platform.Items.Add('windows-x86_64');$platform.SelectedIndex=0;$platform.Enabled=$false }
else { Label 'Platform'; $platform=Choice @('windows-x86_64','android','quest-arm64'); NextRow }
Label 'Channel'; $channel=Choice @('stable','beta'); NextRow
Label 'Version'; $version=TextBox 250; NextRow
Label 'Build file'; $artifact=TextBox 390; $browse=New-Object System.Windows.Forms.Button; $browse.Text='Browse'; $browse.Location=New-Object System.Drawing.Point(612,($y-2)); $browse.Size=New-Object System.Drawing.Size(88,30); $form.Controls.Add($browse); NextRow
Label 'Windows .sig file'; $sig=TextBox 390; $browseSig=New-Object System.Windows.Forms.Button; $browseSig.Text='Browse'; $browseSig.Location=New-Object System.Drawing.Point(612,($y-2)); $browseSig.Size=New-Object System.Drawing.Size(88,30); $form.Controls.Add($browseSig); NextRow
Label 'Signing key file';$keyPath=TextBox;$keyPath.Text=Join-Path $env:USERPROFILE '.tauri\spudzware-launcher.key';NextRow
$signBuild=Button 'Sign / verify build' 210 230;NextRow 48
$package=New-Object Windows.Forms.TextBox;$signer=New-Object Windows.Forms.TextBox;$code=New-Object Windows.Forms.TextBox
if (-not $WindowsOnly) { Label 'APK package ID';$package=TextBox;NextRow;Label 'APK signer SHA-256';$signer=TextBox;NextRow;Label 'APK version code';$code=TextBox 250;NextRow }
Label 'Minimum version'; $minimum=TextBox 250; NextRow
$required=New-Object System.Windows.Forms.CheckBox; $required.Text='Stable: required before Play'; $required.Checked=$true;$required.Enabled=$false; $required.Location=New-Object System.Drawing.Point(210,$y); $required.Size=New-Object System.Drawing.Size(490,28); $form.Controls.Add($required); NextRow
Label 'Release notes'; NextRow 28
$notes=New-Object System.Windows.Forms.TextBox; $notes.Location=New-Object System.Drawing.Point(22,$y); $notes.Size=New-Object System.Drawing.Size(680,75); $notes.Multiline=$true; $notes.ScrollBars='Vertical'; $form.Controls.Add($notes); NextRow 90
$upload=Button '1  UPLOAD BUILD' 22
$publish=Button '2  PUBLISH UPDATE' 194
$upload.BackColor=[Drawing.Color]::FromArgb(85,54,142);$publish.BackColor=[Drawing.Color]::FromArgb(112,64,187)
$unpublish=Button 'UNPUBLISH' 366
$check=Button 'VIEW RELEASE' 538
NextRow 55
$status=New-Object System.Windows.Forms.TextBox; $status.Location=New-Object System.Drawing.Point(22,$y); $status.Size=New-Object System.Drawing.Size(680,135); $status.Multiline=$true; $status.ReadOnly=$true; $status.ScrollBars='Vertical'; $form.Controls.Add($status)
foreach($box in @($notes,$status)) { $box.BackColor=[Drawing.Color]::FromArgb(25,23,33);$box.ForeColor=[Drawing.Color]::FromArgb(231,224,244);$box.BorderStyle='FixedSingle' }
$form.AutoScrollMinSize=New-Object Drawing.Size(730,($y+160))
$script:uploaded=$null
if ($WindowsOnly) { $package.Enabled=$false; $signer.Enabled=$false; $code.Enabled=$false }
if ($WindowsOnly -and (Test-Path -LiteralPath (Join-Path $PSScriptRoot 'windows-defaults.json'))) {
  $defaults=[IO.File]::ReadAllText((Join-Path $PSScriptRoot 'windows-defaults.json'),[Text.Encoding]::UTF8) | ConvertFrom-Json
  $version.Text=[string]$defaults.version
  $artifact.Text=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot ([string]$defaults.artifact)))
  $sig.Text=$artifact.Text+'.sig'
  $notes.Text=[string]$defaults.notes
}
$script:preferences=@{schema=1;remember=$true}
if (-not $StartupCheck) {
  try {
    $script:preferences=Read-PublisherPreferences
    $remember.Checked=[bool]$script:preferences.remember
    if ($remember.Checked -and $script:preferences.token) { $token.Text=Unprotect-PublisherSecret $script:preferences.token }
    if ($script:preferences.keyPath) { $keyPath.Text=[string]$script:preferences.keyPath }
    if ($script:preferences.channel -eq 'beta') { $channel.SelectedItem='beta';$required.Checked=[bool]$script:preferences.betaRequired;$required.Enabled=$true;$required.Text='Require this Beta for opted-in Beta users' }
    if ($version.Text -eq $script:preferences.version -or [string]::IsNullOrEmpty($version.Text)) {
      foreach($pair in @(@('version',$version),@('artifact',$artifact),@('signature',$sig),@('notes',$notes),@('minimum',$minimum))) { if ($script:preferences.ContainsKey($pair[0])) { $pair[1].Text=[string]$script:preferences[$pair[0]] } }
    }
    $status.Text='Ready. Choose the exact build and matching signature. Uploading does not publish.'
  } catch { $status.Text='Saved credentials could not be unlocked on this Windows account. Enter them again and Save settings.' }
}
function SavePreferences {
  $value=Read-PublisherPreferences
  $value.remember=[bool]$remember.Checked;$value.channel=$channel.Text;$value.betaRequired=($channel.Text -eq 'beta' -and $required.Checked)
  if ($value.keyPath -and $value.keyPath -ne $keyPath.Text) { $value.Remove('signingPassword') }
  $value.version=$version.Text;$value.artifact=$artifact.Text;$value.signature=$sig.Text;$value.notes=$notes.Text;$value.minimum=$minimum.Text;$value.keyPath=$keyPath.Text
  if ($remember.Checked) { $value.token=Protect-PublisherSecret $token.Text } else { $value.Remove('token');$value.Remove('signingPassword') }
  Save-PublisherPreferences $value
}
$save.Add_Click({try{SavePreferences;$status.Text='Saved. Credentials are encrypted for this Windows account; private key stays in its original file.'}catch{$status.Text='Could not save publisher settings. Check access to your local application data folder.'}})
$forget.Add_Click({try{$value=Read-PublisherPreferences;$value.Remove('token');$value.Remove('signingPassword');$value.remember=$false;Save-PublisherPreferences $value;$token.Clear();$remember.Checked=$false;$status.Text='Saved credentials forgotten. The original signing key file was not changed.'}catch{$status.Text='Could not remove saved publisher credentials.'}})
if (-not $StartupCheck) { $form.Add_FormClosing({try{SavePreferences}catch{}}) }
$signBuild.Add_Click({try{
  if ($platform.Text -ne 'windows-x86_64') { throw 'This signing action is for Windows setup files.' }
  if ($version.Text -notmatch '^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)(-[0-9A-Za-z.-]+)?$') { throw 'Enter the exact compiled version first.' }
  if (-not (Test-Path -LiteralPath $artifact.Text -PathType Leaf)) { throw 'Choose the finished setup EXE first.' }
  SavePreferences
  $signerScript=Join-Path $PSScriptRoot '../../../scripts/Sign-Windows-Update.ps1'
  $arguments='-NoProfile -NoExit -ExecutionPolicy Bypass -File "'+$signerScript+'" -Artifact "'+$artifact.Text+'" -Version "'+$version.Text+'" -PrivateKeyPath "'+$keyPath.Text+'"'
  if ($remember.Checked) { $arguments+=' -RememberPassword' }
  Start-Process -FilePath 'powershell.exe' -ArgumentList $arguments
  $sig.Text=$artifact.Text+'.sig';$status.Text='Sign / verify opened in a local window. An existing signature is checked without asking for a password. Wait for verification to succeed there, then Upload. Nothing is uploaded or published by this action.'
}catch{ShowStatus ('Signing could not start: '+$_.Exception.Message)}})
$channel.Add_SelectedIndexChanged({$script:uploaded=$null;if($channel.Text -eq 'stable'){$required.Checked=$true;$required.Enabled=$false;$required.Text='Stable: required before Play'}else{$required.Checked=$false;$required.Enabled=$true;$required.Text='Require this Beta for opted-in Beta users'}})
function VerifyWindowsBuild {
  if ($platform.Text -ne 'windows-x86_64') { return }
  if ((Get-Item -LiteralPath $artifact.Text).VersionInfo.ProductVersion -ne $version.Text.Trim()) { throw 'The selected installer has a different compiled version. Choose the exact build/version before uploading.' }
  if (-not (Test-Path -LiteralPath $sig.Text -PathType Leaf)) { throw 'Choose the matching Tauri .sig file before uploading or publishing.' }
  $verifier=Join-Path $PSScriptRoot '../../../scripts/verify_windows_update.mjs'
  if (-not (Test-Path -LiteralPath $verifier -PathType Leaf)) { throw 'The public release verifier is missing. Extract the complete publisher package.' }
  $node=(Get-Command node.exe -ErrorAction Stop).Source
  $result=& $node $verifier $artifact.Text $sig.Text $version.Text.Trim() 2>&1
  if ($LASTEXITCODE -ne 0) { throw 'Installer signature/version verification failed. Choose the original setup and its matching .sig; nothing was uploaded or published.' }
  $proof=($result -join "`n") | ConvertFrom-Json
  if (-not $proof.signatureVerified) { throw 'Installer signature verification did not complete.' }
}
function Headers { if([string]::IsNullOrWhiteSpace($token.Text)){throw 'Enter the publisher token.'};SavePreferences; return @{Authorization='Bearer '+$token.Text.Trim()} }
function Endpoint($path) { return 'https://api.spudzware.net/api/launcher/update/admin/'+$path }
function ShowStatus($text) { $status.Text=$text; $status.Refresh() }
function Target { return @{platform=$platform.Text;channel=$channel.Text} }
$browse.Add_Click({$d=New-Object System.Windows.Forms.OpenFileDialog; $d.Filter='Builds (*.exe;*.apk)|*.exe;*.apk'; if($d.ShowDialog() -eq 'OK'){$artifact.Text=$d.FileName;$script:uploaded=$null}})
$browseSig.Add_Click({$d=New-Object System.Windows.Forms.OpenFileDialog; $d.Filter='Tauri signatures (*.sig)|*.sig'; if($d.ShowDialog() -eq 'OK'){$sig.Text=$d.FileName}})
$platform.Add_SelectedIndexChanged({$script:uploaded=$null;if($platform.Text -eq 'android'){$package.Text='net.spudzware.launcher.mobile'}elseif($platform.Text -eq 'quest-arm64'){$package.Text='net.spudzware.launcher.quest'}else{$package.Text=''}})
$upload.Add_Click({
  try {
    $script:uploaded=$null
    if(-not (Test-Path -LiteralPath $artifact.Text -PathType Leaf)){throw 'Choose a build file.'}
    $file=Get-Item -LiteralPath $artifact.Text
    VerifyWindowsBuild
    $hash=Get-PublisherFileHash $file.FullName
    $name=$file.Name -replace '[^A-Za-z0-9._-]','_'
    $headers=Headers; $headers['X-SPUDZWARE-SHA256']=$hash
    ShowStatus 'Checking publisher connection and sign-in...'
    $access=Invoke-PublisherHttpRequest -Method GET -Uri (Endpoint 'status') -Headers $headers -TimeoutSec 30
    if ($access.ok -ne $true) { throw 'Publisher sign-in check did not complete. No build was uploaded.' }
    ShowStatus ('Uploading '+$file.Name+'...')
    $r=Invoke-PublisherHttpRequest -Method PUT -Uri (Endpoint ('artifacts/'+[uri]::EscapeDataString($name))) -Headers $headers -InFile $file.FullName -ContentType 'application/octet-stream' -TimeoutSec 600
    if($r.sha256 -ne $hash -or [long]$r.size -ne $file.Length){throw 'Server upload receipt does not match the selected build.'}
    $script:uploaded=@{filename=$r.filename;sha256=$hash;path=$file.FullName;size=$r.size}
    ShowStatus ("UPLOADED - NOT LIVE`r`nSHA-256: $hash`r`nSize: $($r.size) bytes`r`nChoose PUBLISH UPDATE when ready.")
  } catch { ShowStatus ('Upload failed: '+$_.Exception.Message) }
})
$publish.Add_Click({
  try {
    if($null -eq $script:uploaded){throw 'Upload the build first. Upload does not publish.'}
    if($artifact.Text -ne $script:uploaded.path -or (Get-PublisherFileHash $artifact.Text) -ne $script:uploaded.sha256){throw 'The selected build changed. Upload it again.'}
    if([string]::IsNullOrWhiteSpace($version.Text)){throw 'Enter the full release version.'}
    VerifyWindowsBuild
    $payload=Target; $payload.version=$version.Text.Trim();$payload.filename=$script:uploaded.filename;$payload.sha256=$script:uploaded.sha256;$payload.notes=$notes.Text;$payload.required=($channel.Text -eq 'stable' -or [bool]$required.Checked)
    if(-not [string]::IsNullOrWhiteSpace($minimum.Text)){$payload.minimumVersion=$minimum.Text.Trim()}
    if($platform.Text -eq 'windows-x86_64'){if(-not (Test-Path -LiteralPath $sig.Text -PathType Leaf)){throw 'Choose the matching Tauri .sig file.'};$payload.signature=[IO.File]::ReadAllText($sig.Text,[Text.Encoding]::UTF8).Trim()}
    else {$payload.packageId=$package.Text.Trim();$payload.signerSha256=($signer.Text -replace ':','').Trim().ToLowerInvariant();$payload.versionCode=[long]::Parse($code.Text.Trim())}
    if([System.Windows.Forms.MessageBox]::Show('Make '+$platform.Text+' '+$payload.version+' LIVE on '+$channel.Text+'?','Publish update',[System.Windows.Forms.MessageBoxButtons]::YesNo) -ne 'Yes'){return}
    $r=Invoke-PublisherHttpRequest -Method POST -Uri (Endpoint 'publish') -Headers (Headers) -ContentType 'application/json; charset=utf-8' -Body ([System.Text.Encoding]::UTF8.GetBytes(($payload|ConvertTo-Json -Depth 5))) -TimeoutSec 60
    ShowStatus ("LIVE`r`n"+($r.release|ConvertTo-Json -Depth 6))
  } catch { ShowStatus ('Publish failed: '+$_.Exception.Message) }
})
$unpublish.Add_Click({
  try {if([System.Windows.Forms.MessageBox]::Show('Unpublish '+$platform.Text+' / '+$channel.Text+'? Installed apps and archived builds are kept.','Unpublish',[System.Windows.Forms.MessageBoxButtons]::YesNo) -ne 'Yes'){return};$r=Invoke-PublisherHttpRequest -Method POST -Uri (Endpoint 'unpublish') -Headers (Headers) -ContentType 'application/json' -Body ([Text.Encoding]::UTF8.GetBytes(((Target)|ConvertTo-Json))) -TimeoutSec 60;ShowStatus ($r|ConvertTo-Json)}catch{ShowStatus ('Unpublish failed: '+$_.Exception.Message)}
})
$check.Add_Click({
  try {$r=Invoke-PublisherHttpRequest -Method GET -Uri (Endpoint 'status') -Headers (Headers) -TimeoutSec 30;$release=$r.registry.channels.($channel.Text).($platform.Text);ShowStatus $(if($null -eq $release){'NO LIVE RELEASE for '+$platform.Text+' / '+$channel.Text}else{"LIVE`r`n"+($release|ConvertTo-Json -Depth 6)})}catch{ShowStatus ('Check failed: '+$_.Exception.Message)}
})
if ($StartupCheck) {
  $form.CreateControl()
  if ($channel.Items.Contains('dev') -or -not $required.Checked -or $required.Enabled) { throw 'Stable policy failed.' }
  $channel.SelectedItem='beta'
  if ($required.Checked -or -not $required.Enabled) { throw 'Optional Beta policy failed.' }
  $required.Checked=$true
  if (-not $required.Checked) { throw 'Required Beta policy failed.' }
  $channel.SelectedItem='stable'
  if (-not $required.Checked -or $required.Enabled) { throw 'Stable requirement could be disabled.' }
  if ($PreviewPath) {
    $form.ShowInTaskbar=$false;$form.StartPosition='Manual';$form.Location=New-Object Drawing.Point(-20000,-20000)
    $form.Show();[Windows.Forms.Application]::DoEvents()
    $bitmap=New-Object Drawing.Bitmap($form.Width,$form.Height)
    try { $form.DrawToBitmap($bitmap,(New-Object Drawing.Rectangle(0,0,$form.Width,$form.Height)));$bitmap.Save($PreviewPath,[Drawing.Imaging.ImageFormat]::Png) } finally {$bitmap.Dispose()}
  }
  Write-Output 'Publisher startup check passed.'
  $form.Dispose()
} else {
  [void]$form.ShowDialog()
}
