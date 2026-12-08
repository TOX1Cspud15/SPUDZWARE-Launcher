# One bounded chunk is held in memory. A retry reuses the same offset and digest.
function Send-PublisherChunkedArtifact {
  param([uri]$AdminUri,[hashtable]$Headers,[string]$Artifact,[string]$Sha256,[ValidateSet("android","quest-arm64")][string]$Platform,[scriptblock]$Progress,[scriptblock]$Cancelled)
  $file=Get-Item -LiteralPath $Artifact -ErrorAction Stop
  if ($Sha256 -notmatch '^[a-f0-9]{64}$') { throw 'The build must have a SHA-256 before upload.' }
  $name=$file.Name -replace '[^A-Za-z0-9._-]','_'
  $base=$AdminUri.AbsoluteUri.TrimEnd('/')+'/uploads'
  $metadata=@{filename=$name;sha256=$Sha256;size=[long]$file.Length}
  if($Platform){$metadata.platform=$Platform}
  $json=$metadata|ConvertTo-Json -Compress
  $upload=Invoke-PublisherHttpRequest -Method POST -Uri $base -Headers $Headers -Body ([Text.Encoding]::UTF8.GetBytes($json)) -TimeoutSec 30
  if ($upload.id -notmatch '^[a-f0-9]{64}$' -or $upload.sha256 -ne $Sha256 -or [long]$upload.size -ne $file.Length) { throw 'Upload session does not match the selected build.' }
  $chunkBytes=[int]$upload.chunkBytes
  if ($chunkBytes -lt 1 -or $chunkBytes -gt 8388608) { throw 'Server returned an invalid upload chunk size.' }
  $stream=[IO.File]::Open($file.FullName,[IO.FileMode]::Open,[IO.FileAccess]::Read,[IO.FileShare]::Read)
  try {
    $offset=[long]$upload.offset
    if ($offset -lt 0 -or $offset -gt $stream.Length) { throw 'Server returned an invalid resume offset.' }
    while (-not $upload.complete -and $offset -lt $stream.Length) {
      if ($Cancelled -and (& $Cancelled)) { throw 'Upload paused. Choose Upload again to resume; nothing has been published.' }
      [void]$stream.Seek($offset,[IO.SeekOrigin]::Begin)
      $count=[int][Math]::Min($chunkBytes,$stream.Length-$offset)
      $bytes=New-Object byte[] $count;$read=0
      while ($read -lt $count) { $n=$stream.Read($bytes,$read,$count-$read);if ($n -eq 0) { throw 'Build changed or ended during upload.' };$read+=$n }
      $hasher=[Security.Cryptography.SHA256]::Create()
      try { $chunkHash=[BitConverter]::ToString($hasher.ComputeHash($bytes)).Replace('-','').ToLowerInvariant() } finally { $hasher.Dispose() }
      $chunkHeaders=@{};foreach($key in $Headers.Keys){$chunkHeaders[$key]=$Headers[$key]};$chunkHeaders['X-SPUDZWARE-Chunk-SHA256']=$chunkHash
      $lastError=$null
      for($attempt=0;$attempt -lt 3;$attempt++) {
        try {$upload=Invoke-PublisherHttpRequest -Method PUT -Uri ($base+'/'+$upload.id+'/chunks/'+$offset) -Headers $chunkHeaders -Body $bytes -ContentType 'application/octet-stream' -TimeoutSec 120;$lastError=$null;break}
        catch {$lastError=$_;if ($Cancelled -and (& $Cancelled)) { throw 'Upload paused. Choose Upload again to resume.' };if ($attempt -lt 2) { Start-Sleep -Milliseconds 300 }}
      }
      if ($lastError) { throw $lastError }
      if ([long]$upload.offset -ne $offset+$count) { throw 'Server upload offset does not match the acknowledged chunk.' }
      $offset=[long]$upload.offset
      if ($Progress) { & $Progress $offset $stream.Length }
    }
    $result=Invoke-PublisherHttpRequest -Method POST -Uri ($base+'/'+$upload.id+'/complete') -Headers $Headers -Body ([byte[]]@()) -TimeoutSec 120
    if ($result.complete -ne $true -or $result.published -ne $false -or $result.sha256 -ne $Sha256 -or [long]$result.size -ne $stream.Length) { throw 'Complete upload receipt does not match the selected build.' }
    return $result
  } finally { $stream.Dispose() }
}
