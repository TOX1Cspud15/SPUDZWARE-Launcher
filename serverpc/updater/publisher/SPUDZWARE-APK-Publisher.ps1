param([switch]$StartupCheck,[string]$PreviewPath)
$ErrorActionPreference='Stop'
Add-Type -AssemblyName System.Windows.Forms
Add-Type -AssemblyName System.Drawing
. (Join-Path $PSScriptRoot 'Publisher-Preferences.ps1')
. (Join-Path $PSScriptRoot 'Publisher-FileHash.ps1')
. (Join-Path $PSScriptRoot 'Publisher-Http.ps1')
. (Join-Path $PSScriptRoot 'Publisher-ChunkedUpload.ps1')
. (Join-Path $PSScriptRoot 'Publisher-ApkVerify.ps1')
[Windows.Forms.Application]::EnableVisualStyles()
$catalogPath=Join-Path $PSScriptRoot 'apk-builds.json'
$catalog=[IO.File]::ReadAllText($catalogPath,[Text.Encoding]::UTF8)|ConvertFrom-Json
$prefsPath=Join-Path $env:LOCALAPPDATA 'SPUDZWARE\ApkPublisher\preferences.json'
$form=New-Object Windows.Forms.Form
$phoneBuild=$catalog.builds|Where-Object {$_.platform -eq 'android'}|Select-Object -First 1
$form.Text='SPUDZWARE Mobile & Meta Publisher / Mobile '+$phoneBuild.version;if($catalog.questChannel){$form.Text='SPUDZWARE Mobile & Meta Publisher / Meta '+($catalog.builds|Where-Object platform -eq 'quest-arm64'|Select-Object -First 1).version+' ('+$catalog.questChannel.ToUpperInvariant()+')'};$form.Size=New-Object Drawing.Size(870,900);$form.MinimumSize=New-Object Drawing.Size(790,700);$form.AutoScroll=$true;$form.StartPosition='CenterScreen';$form.AutoScaleMode='Dpi';$form.Font=New-Object Drawing.Font('Segoe UI',10);$form.BackColor=[Drawing.Color]::FromArgb(16,16,24);$form.ForeColor=[Drawing.Color]::FromArgb(239,233,252)
function TextLabel($text,$x,$y,$width=180,$height=28){$l=New-Object Windows.Forms.Label;$l.Text=$text;$l.Location=New-Object Drawing.Point($x,$y);$l.Size=New-Object Drawing.Size($width,$height);$form.Controls.Add($l);return $l}
function Field($y,$readOnly=$false){$t=New-Object Windows.Forms.TextBox;$t.Location=New-Object Drawing.Point(205,$y);$t.Size=New-Object Drawing.Size(605,28);$t.ReadOnly=$readOnly;$t.BackColor=[Drawing.Color]::FromArgb(30,27,43);$t.ForeColor=$form.ForeColor;$form.Controls.Add($t);return $t}
function ActionButton($text,$x,$y,$width){$b=New-Object Windows.Forms.Button;$b.Text=$text;$b.Location=New-Object Drawing.Point($x,$y);$b.Size=New-Object Drawing.Size($width,42);$b.FlatStyle='Flat';$b.BackColor=[Drawing.Color]::FromArgb(61,39,93);$form.Controls.Add($b);return $b}
$title=TextLabel 'SPUDZWARE / Mobile + Meta' 24 20 790 43;$title.Font=New-Object Drawing.Font('Segoe UI Semibold',22)
[void](TextLabel 'Upload privately  >  Publish replacement  >  Previous APK removed' 26 72 780)
[void](TextLabel 'Publisher token' 26 122);$token=Field 119;$token.UseSystemPasswordChar=$true
$remember=New-Object Windows.Forms.CheckBox;$remember.Text='Remember token on this Windows account (encrypted)';$remember.Checked=$true;$remember.Location=New-Object Drawing.Point(205,155);$remember.Size=New-Object Drawing.Size(570,26);$form.Controls.Add($remember)
$save=ActionButton 'Save token' 205 188 180;$forget=ActionButton 'Forget saved token' 397 188 220
[void](TextLabel 'Application' 26 252);$platform=New-Object Windows.Forms.ComboBox;$platform.DropDownStyle='DropDownList';$platform.Location=New-Object Drawing.Point(205,248);$platform.Size=New-Object Drawing.Size(605,28);[void]$platform.Items.AddRange(@('SPUDZWARE Launcher Mobile','SPUDZWARE Launcher Meta'));$form.Controls.Add($platform)
[void](TextLabel 'Channel' 26 294);$channel=New-Object Windows.Forms.ComboBox;$channel.DropDownStyle='DropDownList';$channel.Location=New-Object Drawing.Point(205,290);$channel.Size=New-Object Drawing.Size(200,28);[void]$channel.Items.AddRange(@('stable','beta'));$channel.SelectedIndex=0;$form.Controls.Add($channel)
$required=New-Object Windows.Forms.CheckBox;$required.Text='Required before next Play';$required.Checked=$true;$required.Enabled=$false;$required.Location=New-Object Drawing.Point(425,290);$required.Size=New-Object Drawing.Size(360,28);$form.Controls.Add($required)
[void](TextLabel 'Signed APK' 26 337);$artifact=Field 333;$artifact.Width=480;$browse=ActionButton 'Browse' 697 330 113
[void](TextLabel 'Version / code' 26 383);$version=Field 379 $true
[void](TextLabel 'Package identity' 26 426);$identity=Field 422 $true
[void](TextLabel 'Verification' 26 469);$verification=Field 465 $true
[void](TextLabel 'Minimum version' 26 511);$minimum=Field 507;$minimum.Width=200
[void](TextLabel 'What is new' 26 551);$notes=Field 548;$notes.Multiline=$true;$notes.ScrollBars='Vertical';$notes.Height=100
$upload=ActionButton '1  UPLOAD APK' 26 674 240;$upload.BackColor=[Drawing.Color]::FromArgb(91,48,149)
$publish=ActionButton '2  PUBLISH UPDATE' 280 674 253;$publish.BackColor=[Drawing.Color]::FromArgb(113,57,186)
$viewRelease=ActionButton 'VIEW RELEASE' 547 674 263
$cancel=ActionButton 'Pause upload' 26 730 180;$cancel.Enabled=$false
$status=Field 730 $true;$status.Multiline=$true;$status.ScrollBars='Vertical';$status.Height=95
$form.AutoScrollMinSize=New-Object Drawing.Size(830,850)
$script:uploaded=$null;$script:proof=$null;$script:working=$false;$script:pause=$false
function ShowStatus($text){$status.Text=$text;$status.Refresh();[Windows.Forms.Application]::DoEvents()}
function PlatformId {if($platform.SelectedIndex -eq 0){'android'}else{'quest-arm64'}}
function SelectedBuild {$catalog.builds|Where-Object {$_.platform -eq (PlatformId)}|Select-Object -First 1}
# Older installed APKs cannot parse an explicit JSON null. 0.0.0 imposes no minimum.
function MinimumReleaseVersion([string]$value){if([string]::IsNullOrWhiteSpace($value)){'0.0.0'}else{$value.Trim()}}
function SaveSettings {
  $v=Read-PublisherPreferences -Path $prefsPath;$v.remember=[bool]$remember.Checked;$v.platform=(PlatformId);$v.channel=$channel.Text;$v.betaRequired=($channel.Text -eq 'beta' -and $required.Checked)
  if($remember.Checked){$v.token=Protect-PublisherSecret $token.Text.Trim()}else{$v.Remove('token')}
  Save-PublisherPreferences -Value $v -Path $prefsPath
}
function AuthHeaders {if([string]::IsNullOrWhiteSpace($token.Text)){throw 'Enter your publisher token, then Save token. It is separate from signing keys.'};SaveSettings;@{Authorization='Bearer '+$token.Text.Trim()}}
function Endpoint($path){'https://api.spudzware.net/api/launcher/update/admin/'+$path}
function Busy($value){$script:working=$value;foreach($control in @($upload,$publish,$viewRelease,$browse,$platform,$channel,$token,$save,$forget,$minimum,$notes,$remember)){$control.Enabled=-not $value};$cancel.Enabled=$value;$required.Enabled=(-not $value -and $channel.Text -eq 'beta')}
function VerifyBuild {
  $p=Test-PublisherApk -Artifact $artifact.Text -ToolsDirectory (Join-Path $PSScriptRoot 'tools')
  if($p.platform -ne (PlatformId)){throw 'The APK belongs to the other app. Select its matching application first.'}
  $script:proof=$p;$version.Text=$p.version+' / '+$p.versionCode;$identity.Text=$p.packageId;$verification.Text='Original SPUDZWARE signature verified / SHA-256 checked'
  return $p
}
function LoadBuild {
  $script:uploaded=$null;$script:proof=$null;$b=SelectedBuild
  if($null -eq $b){throw 'This publisher package has no build for the selected app.'}
  $artifact.Text=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot $b.artifact));$version.Text=[string]$b.version+' / '+$b.versionCode;$identity.Text=$b.packageId;$verification.Text='Signature and file hash will be rechecked before upload';$notes.Text=$b.notes;$minimum.Text=''
  $status.Text='One published APK per app across Stable/Beta. Upload keeps the current live download; publishing retires older APKs for that app.'
}
$platform.Add_SelectedIndexChanged({if(-not $script:working){try{LoadBuild}catch{ShowStatus $_.Exception.Message}}})
$channel.Add_SelectedIndexChanged({$script:uploaded=$null;$required.Checked=($channel.Text -eq 'stable');$required.Enabled=($channel.Text -eq 'beta');$required.Text=if($channel.Text -eq 'stable'){'Required before next Play'}else{'Require for opted-in Beta users'}})
$browse.Add_Click({$d=New-Object Windows.Forms.OpenFileDialog;$d.Filter='Signed launcher APK (*.apk)|*.apk';try{if($d.ShowDialog() -eq 'OK'){$artifact.Text=$d.FileName;$script:uploaded=$null;[void](VerifyBuild);ShowStatus 'APK verified. Review its notes before Upload.'}}catch{ShowStatus $_.Exception.Message}finally{$d.Dispose()}})
$save.Add_Click({try{SaveSettings;ShowStatus 'Token saved encrypted for this Windows account. Windows publisher settings are unchanged.'}catch{ShowStatus 'Token could not be saved.'}})
$forget.Add_Click({try{$p=Read-PublisherPreferences -Path $prefsPath;$p.Remove('token');$p.remember=$false;Save-PublisherPreferences -Value $p -Path $prefsPath;$token.Clear();$remember.Checked=$false;ShowStatus 'Saved APK publisher token forgotten.'}catch{ShowStatus 'Saved token could not be removed.'}})
$cancel.Add_Click({$script:pause=$true;ShowStatus 'Pausing after the current small request. Upload again later to resume.'})
$upload.Add_Click({if($script:working){return};Busy $true;$script:pause=$false;$script:uploaded=$null
  try {
    ShowStatus 'Verifying the APK signature and exact build identity...';$p=VerifyBuild;$headers=AuthHeaders
    $service=Invoke-PublisherHttpRequest -Method GET -Uri (Endpoint 'status') -Headers $headers -TimeoutSec 30
    if($service.capabilities.chunkedUploads -ne $true -or $service.capabilities.platforms -notcontains (PlatformId)){throw 'Mobile/Meta publishing is not enabled on the live updater yet. Apply the prepared server update first. Nothing was uploaded.'}
    if($service.capabilities.apkRetention.perApp -ne 1){throw 'Two-build storage cleanup is not enabled on the server yet. Apply the prepared retention update first. Nothing was uploaded.'}
    if([long]$service.capabilities.maxBytes -lt $p.size){throw 'The update server does not allow an APK of this size.'}
    $r=Send-PublisherChunkedArtifact -AdminUri (Endpoint '') -Headers $headers -Artifact $artifact.Text -Sha256 $p.sha256 -Platform (PlatformId) -Progress {param($done,$total)ShowStatus ('Uploading '+[Math]::Floor(100*$done/$total)+'% / '+[Math]::Round($done/1MB)+' of '+[Math]::Round($total/1MB)+' MB')} -Cancelled {$script:pause}
    $script:uploaded=@{filename=$r.filename;sha256=$r.sha256;size=$r.size;path=$artifact.Text;platform=(PlatformId)}
    ShowStatus 'UPLOADED - NOT LIVE. Review notes, then choose Publish Update when ready.'
  }catch{ShowStatus ('Upload failed: '+$_.Exception.Message)}finally{Busy $false}
})
$publish.Add_Click({if($script:working){return};Busy $true
  try {
    if($null -eq $script:uploaded -or $script:uploaded.path -ne $artifact.Text -or $script:uploaded.platform -ne (PlatformId)){throw 'Upload the selected APK first. Uploading does not publish.'}
    $p=VerifyBuild;if($p.sha256 -ne $script:uploaded.sha256){throw 'APK bytes changed; upload the finished APK again.'}
    $payload=@{platform=(PlatformId);channel=$channel.Text;version=$p.version;versionCode=$p.versionCode;packageId=$p.packageId;signerSha256=$p.signerSha256;sha256=$p.sha256;filename=$script:uploaded.filename;notes=$notes.Text;required=($channel.Text -eq 'stable' -or $required.Checked)}
    $payload.minimumVersion=MinimumReleaseVersion $minimum.Text
    if([Windows.Forms.MessageBox]::Show('Publish '+$platform.Text+' '+$p.version+' to '+$channel.Text+' now? Older APKs for this app, including other channels, will be retired after publishing.','Make this update live',[Windows.Forms.MessageBoxButtons]::YesNo) -ne 'Yes'){return}
    $r=Invoke-PublisherHttpRequest -Method POST -Uri (Endpoint 'publish') -Headers (AuthHeaders) -Body ([Text.Encoding]::UTF8.GetBytes(($payload|ConvertTo-Json -Depth 4))) -TimeoutSec 120
    if($r.cleanup.failed.Count -gt 0){ShowStatus ('LIVE: '+$platform.Text+' '+$r.release.version+'. Old APK cleanup needs attention; the new release is already published.')}else{ShowStatus ('LIVE: '+$platform.Text+' '+$r.release.version+' / '+$r.release.channel+' / Old APKs removed: '+$r.cleanup.deleted.Count)}
  }catch{ShowStatus ('Publish failed: '+$_.Exception.Message)}finally{Busy $false}
})
$viewRelease.Add_Click({if($script:working){return};Busy $true;try{$r=Invoke-PublisherHttpRequest -Method GET -Uri (Endpoint 'status') -Headers (AuthHeaders) -TimeoutSec 30;$release=$r.registry.channels.($channel.Text).((PlatformId));if($null -eq $release){ShowStatus 'No live release for this app and channel.'}else{ShowStatus ('LIVE: '+$release.version+"`r`n"+$release.notes)}}catch{ShowStatus $_.Exception.Message}finally{Busy $false}})
$form.Add_FormClosing({param($sender,$e)if($script:working){$e.Cancel=$true;$script:pause=$true;ShowStatus 'Pausing upload first. Close this window after it pauses.'}elseif(-not $StartupCheck){try{SaveSettings}catch{}}})
$platform.SelectedIndex=0
if(-not $StartupCheck){
  try {
    $p=Read-PublisherPreferences -Path $prefsPath
    if($p.token -and $p.remember){$token.Text=Unprotect-PublisherSecret $p.token}
    elseif(-not $p.token){$windows=Read-PublisherPreferences;if($windows.token -and $windows.remember){$token.Text=Unprotect-PublisherSecret $windows.token}}
    if($p.platform -eq 'quest-arm64'){$platform.SelectedIndex=1};if($p.channel -eq 'beta'){$channel.SelectedItem='beta';$required.Checked=[bool]$p.betaRequired}
  }catch{ShowStatus 'Enter your publisher token; the saved token could not be unlocked.'}
}
$initialPlatform=0
$initialChannel=if($catalog.mobileChannel -in @('stable','beta')){$catalog.mobileChannel}elseif($catalog.mobilePrerelease -eq $true){'beta'}
if($catalog.questChannel -in @('stable','beta')){
  $initialPlatform=1
  $initialChannel=$catalog.questChannel
}
if($initialChannel){
  $platform.SelectedIndex=$initialPlatform
  $channel.SelectedItem=$initialChannel
  $required.Checked=($initialChannel -eq 'stable')
}
if($StartupCheck){
  if($initialChannel -and ($platform.SelectedIndex -ne $initialPlatform -or $channel.Text -ne $initialChannel -or $required.Checked -ne ($initialChannel -eq 'stable') -or $required.Enabled -ne ($initialChannel -eq 'beta'))){throw 'APK publisher startup selection failed.'}
  $channel.SelectedItem='stable'
  if($platform.Items.Count -ne 2 -or $channel.Items.Contains('dev') -or -not $required.Checked -or $required.Enabled){throw 'APK publisher startup policy failed.'}
  if((MinimumReleaseVersion '') -cne '0.0.0' -or (MinimumReleaseVersion '  ') -cne '0.0.0' -or (MinimumReleaseVersion ' 0.6.1 ') -cne '0.6.1'){throw 'APK publisher minimum-version policy failed.'}
  foreach($index in 0,1){$platform.SelectedIndex=$index;[void](VerifyBuild)}
  $channel.SelectedItem='beta';if($required.Checked -or -not $required.Enabled){throw 'Beta opt-in policy failed.'};$channel.SelectedItem='stable'
  if($PreviewPath){$form.StartPosition='Manual';$form.Location=New-Object Drawing.Point(-20000,-20000);$form.ShowInTaskbar=$false;$form.Show();[Windows.Forms.Application]::DoEvents();$bitmap=New-Object Drawing.Bitmap($form.Width,$form.Height);try{$form.DrawToBitmap($bitmap,(New-Object Drawing.Rectangle(0,0,$form.Width,$form.Height)));$bitmap.Save($PreviewPath,[Drawing.Imaging.ImageFormat]::Png)}finally{$bitmap.Dispose()}}
  $form.Dispose();Write-Output 'APK Publisher startup, identity verification and channel checks passed.'
}else{[void]$form.ShowDialog()}
