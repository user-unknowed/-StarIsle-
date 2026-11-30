param(
  [string]$BaseUrl = 'https://starisle.starisle.com',
  [string]$OriginAllowed = 'http://localhost:3000',
  [string]$OriginDisallowed = 'https://evil.example.com',
  [int]$TimeoutSec = 35
)

# Public endpoint gate regression for StarIsle backend.
# ASCII-only output to stay safe under PowerShell 5 console encoding.
# Usage:
#   powershell -NoProfile -ExecutionPolicy Bypass -File 'public-gate-check.ps1'
#   powershell -NoProfile -ExecutionPolicy Bypass -File 'public-gate-check.ps1' -BaseUrl 'https://xxx.trycloudflare.com'

$ErrorActionPreference = 'SilentlyContinue'
$script:lastBody = ''

# Strip a single trailing slash so path joins are predictable.
$base = $BaseUrl.TrimEnd('/')

Write-Output ("TARGET: {0}" -f $base)
Write-Output '--- preflight connectivity ---'
try {
  $r = Invoke-WebRequest -Uri ($base + '/health') -Method GET -TimeoutSec 20 -UseBasicParsing
  Write-Output ("  /health -> {0} (reachable)" -f $r.StatusCode)
} catch {
  $resp = $_.Exception.Response
  if ($resp) { Write-Output ("  /health -> {0} (reachable)" -f [int]$resp.StatusCode) }
  else { Write-Output ("  /health NOT reachable: {0}" -f $_.Exception.Message) }
}

function Send-Json($method, $path, $bodyObj, $token) {
  $script:lastBody = ''
  $url = $base + $path
  $headers = @{}
  if ($token) { $headers['Authorization'] = 'Bearer ' + $token }
  try {
    if ($bodyObj -ne $null) {
      $json = $bodyObj | ConvertTo-Json -Compress -Depth 10
      $r = Invoke-RestMethod -Uri $url -Method $method -Body $json -ContentType 'application/json; charset=utf-8' -Headers $headers -TimeoutSec $TimeoutSec
    } else {
      $r = Invoke-RestMethod -Uri $url -Method $method -Headers $headers -TimeoutSec $TimeoutSec
    }
    $script:lastBody = $r | ConvertTo-Json -Depth 10 -Compress
    return 200
  } catch {
    $resp = $_.Exception.Response
    if ($resp) {
      try {
        $stream = $resp.GetResponseStream()
        $sr = New-Object System.IO.StreamReader($stream)
        $script:lastBody = $sr.ReadToEnd()
        $sr.Close()
      } catch {}
      return [int]$resp.StatusCode
    }
    return -1
  }
}

function Get-Status($path, $token) { return (Send-Json 'GET' $path $null $token) }

Write-Output '=== 1. anonymous public endpoints (expect 200) ==='
foreach ($p in @('/health','/api/v1/consent/policy','/api/v1/assessment/questions/emotion','/api/v1/chat/topics','/api/v1/risk/crisis/hotlines','/api/v1/content/meditations')) {
  Write-Output ("  {0} -> {1}" -f $p, (Get-Status $p $null))
}

Write-Output '=== 2. unauthenticated private (expect 401) ==='
foreach ($p in @('/api/v1/chat/history/u1','/api/v1/mood/history/u1','/api/v1/consent','/api/v1/users/u1')) {
  $c = Get-Status $p $null
  Write-Output ("  {0} -> {1} | {2}" -f $p, $c, $script:lastBody)
}

Write-Output '=== 3. admin endpoints without token (expect 401) ==='
foreach ($p in @('/actuator/health','/api/migration/keys','/h2-console')) {
  $c = Get-Status $p $null
  Write-Output ("  {0} -> {1} | {2}" -f $p, $c, $script:lastBody)
}

Write-Output '=== 4. register + login student ==='
$ts = [string]([int](Get-Date -UFormat %s))
$un = 'pub' + $ts.Substring($ts.Length-7)
$c = Send-Json 'POST' '/api/v1/users/register' @{username=$un;password='Pass123456';nickname='pub';role='student'} $null
Write-Output ("  register -> $c | $script:lastBody")
$c = Send-Json 'POST' '/api/v1/users/login' @{username=$un;password='Pass123456'} $null
Write-Output ("  login -> $c | $script:lastBody")
$obj = $script:lastBody | ConvertFrom-Json
$token = $obj.data.token
$uid = $obj.data.user_id
Write-Output ("  uid=$uid tokenLen=$($token.Length)")

Write-Output '=== 5. BEFORE consent (expect 403 + code 40301) ==='
$c = Send-Json 'POST' '/api/v1/chat/message' @{userId=$uid;message='hello'} $token
Write-Output ("  chat/message -> $c | $script:lastBody")
$c = Send-Json 'POST' '/api/v1/mood/checkin' @{userId=$uid;moodLevel=3;tags=@('calm')} $token
Write-Output ("  mood/checkin -> $c | $script:lastBody")
$c = Send-Json 'POST' '/api/v1/assessment/submit' @{userId=$uid;type='emotion';answers=@(1,2,1)} $token
Write-Output ("  assessment/submit -> $c | $script:lastBody")
$c = Get-Status "/api/v1/chat/history/$uid" $token
Write-Output ("  chat/history -> $c | $script:lastBody")

Write-Output '=== 6. grant CHAT_MEMORY + MOOD + ASSESSMENT ==='
foreach ($s in @('CHAT_MEMORY','MOOD','ASSESSMENT')) {
  $c = Send-Json 'POST' '/api/v1/consent/grant' @{scope=$s;ttlDays=180} $token
  Write-Output ("  grant $s -> $c | $script:lastBody")
}

Write-Output '=== 7. AFTER consent (expect 200) ==='
$c = Send-Json 'POST' '/api/v1/mood/checkin' @{userId=$uid;moodLevel=4;tags=@('happy')} $token
Write-Output ("  mood/checkin -> $c | $script:lastBody")
$c = Send-Json 'POST' '/api/v1/assessment/submit' @{userId=$uid;type='emotion';answers=@(0,1,0)} $token
Write-Output ("  assessment/submit -> $c | $script:lastBody")
$assess = $script:lastBody | ConvertFrom-Json
$rid = $assess.data.result_id
Write-Output ("  result_id=$rid")
$c = Get-Status "/api/v1/assessment/result/$rid" $token
Write-Output ("  assessment/result -> $c | $script:lastBody")
$c = Get-Status "/api/v1/chat/history/$uid" $token
Write-Output ("  chat/history -> $c | $script:lastBody")
$c = Get-Status '/api/v1/consent' $token
Write-Output ("  consent status -> $c | $script:lastBody")

Write-Output '=== 8. revoke MOOD -> immediate 403 again (expect 40301) ==='
$c = Send-Json 'POST' '/api/v1/consent/revoke' @{scope='MOOD'} $token
Write-Output ("  revoke MOOD -> $c | $script:lastBody")
$c = Send-Json 'POST' '/api/v1/mood/checkin' @{userId=$uid;moodLevel=2;tags=@('sad')} $token
Write-Output ("  mood/checkin after revoke -> $c | $script:lastBody")

Write-Output '=== 9. audit log (expect 200, contains GRANT/REVOKE/DENIED) ==='
$c = Get-Status '/api/v1/consent/audit?limit=20' $token
Write-Output ("  audit -> $c | $script:lastBody")

Write-Output '=== 10. CORS preflight (allowed origin expect 200 + ACAO) ==='
try {
  $resp = Invoke-WebRequest -Uri ($base+'/api/v1/consent/policy') -Method Options -Headers @{Origin=$OriginAllowed;'Access-Control-Request-Method'='GET'} -TimeoutSec 20 -UseBasicParsing
  Write-Output ("  preflight allowed -> $($resp.StatusCode) ACAO=$($resp.Headers['Access-Control-Allow-Origin'])")
} catch {
  $resp = $_.Exception.Response
  if ($resp) { Write-Output ("  preflight -> $([int]$resp.StatusCode) ACAO=$($resp.Headers['Access-Control-Allow-Origin'])") }
  else { Write-Output ("  preflight ERR: $($_.Exception.Message)") }
}

Write-Output '=== 11. CORS preflight disallowed origin (expect no ACAO) ==='
try {
  $resp = Invoke-WebRequest -Uri ($base+'/api/v1/consent/policy') -Method Options -Headers @{Origin=$OriginDisallowed;'Access-Control-Request-Method'='GET'} -TimeoutSec 20 -UseBasicParsing
  Write-Output ("  preflight evil -> $($resp.StatusCode) ACAO=$($resp.Headers['Access-Control-Allow-Origin'])")
} catch {
  $resp = $_.Exception.Response
  if ($resp) { Write-Output ("  preflight evil -> $([int]$resp.StatusCode) ACAO=$($resp.Headers['Access-Control-Allow-Origin'])") }
  else { Write-Output ("  preflight evil ERR: $($_.Exception.Message)") }
}

Write-Output ("DONE  target={0}" -f $base)
