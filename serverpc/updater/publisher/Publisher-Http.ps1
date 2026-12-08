# Stream uploads without PowerShell's legacy Invoke-RestMethod -InFile path.
# The UI supplies its fixed HTTPS API endpoint. Public requests require HTTPS;
# loopback HTTP supports local transport fixtures. Redirects are never followed.
Add-Type -AssemblyName System.Net.Http
function Invoke-PublisherHttpRequest {
  param(
    [Parameter(Mandatory=$true)][ValidateSet('GET','PUT','POST')][string]$Method,
    [Parameter(Mandatory=$true)][uri]$Uri,
    [hashtable]$Headers=@{},
    [string]$InFile,
    [byte[]]$Body,
    [string]$ContentType='application/json; charset=utf-8',
    [ValidateRange(1,600)][int]$TimeoutSec=60
  )
  if ($Uri.Scheme -ne 'https' -and -not ($Uri.Scheme -eq 'http' -and $Uri.IsLoopback)) { throw 'Publisher requests require HTTPS.' }
  if ($Uri.UserInfo -or $Uri.Fragment) { throw 'Invalid publisher endpoint.' }
  if ($InFile -and $null -ne $Body) { throw 'Choose one request body.' }
  $handler=$null;$client=$null;$request=$null;$response=$null;$stream=$null
  try {
    $handler=[Net.Http.HttpClientHandler]::new()
    $handler.AllowAutoRedirect=$false
    $handler.UseCookies=$false
    # Leave TLS and certificate validation at the Windows secure defaults.
    $client=[Net.Http.HttpClient]::new($handler)
    $client.Timeout=[TimeSpan]::FromSeconds($TimeoutSec)
    $client.MaxResponseContentBufferSize=1048576
    $request=[Net.Http.HttpRequestMessage]::new([Net.Http.HttpMethod]::new($Method),$Uri)
    $request.Headers.ExpectContinue=$false
    $request.Headers.ConnectionClose=$true
    $request.Headers.UserAgent.ParseAdd('SPUDZWARE-Update-Publisher/1.0')
    $request.Headers.Accept.ParseAdd('application/json')
    foreach ($name in $Headers.Keys) { [void]$request.Headers.Add([string]$name,[string]$Headers[$name]) }
    if ($InFile) {
      $stream=[IO.File]::Open($InFile,[IO.FileMode]::Open,[IO.FileAccess]::Read,[IO.FileShare]::Read)
      $request.Content=[Net.Http.StreamContent]::new($stream,65536)
      $request.Content.Headers.ContentLength=$stream.Length
    } elseif ($null -ne $Body) {
      $request.Content=[Net.Http.ByteArrayContent]::new($Body)
    }
    if ($null -ne $request.Content) { $request.Content.Headers.ContentType=[Net.Http.Headers.MediaTypeHeaderValue]::Parse($ContentType) }
    try {
      $response=$client.SendAsync($request).GetAwaiter().GetResult()
      $text=$response.Content.ReadAsStringAsync().GetAwaiter().GetResult()
    } catch {
      throw 'The secure connection was interrupted before a reply was received. Check your connection and retry Upload. If this happened during Publish or Unpublish, use View release first to check whether it completed.'
    }
    $code=[int]$response.StatusCode
    if ($code -eq 401) { throw 'Publisher token was not accepted (HTTP 401). Enter the current publisher token and Save settings; your signing key is separate.' }
    if ($code -eq 403) { throw 'Publisher access was denied (HTTP 403). Check the publisher token and server access rules.' }
    if ($code -ge 300 -and $code -lt 400) { throw 'The update service returned a redirect. It was refused to protect the publisher token; check the updater route.' }
    if (-not $response.IsSuccessStatusCode) {
      $detail=''
      try { $detail=[string](($text | ConvertFrom-Json).error) } catch {}
      if ($detail.Length -gt 500) { $detail=$detail.Substring(0,500) }
      if (-not $detail) { $detail='The update service did not accept the request. Please try again.' }
      throw ('Update service HTTP '+$code+': '+$detail)
    }
    try { return ($text | ConvertFrom-Json -ErrorAction Stop) }
    catch { throw 'The update service returned an unreadable reply. Use View release to check its status before publishing.' }
  } finally {
    if ($response) { $response.Dispose() }
    if ($request) { $request.Dispose() }
    if ($stream) { $stream.Dispose() }
    if ($client) { $client.Dispose() } elseif ($handler) { $handler.Dispose() }
  }
}
