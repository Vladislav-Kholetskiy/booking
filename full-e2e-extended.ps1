# full-e2e-extended.ps1
# Extended E2E smoke: race (201+409), autoSelect, validation negatives, RBAC (via /api/bookings).
# PowerShell 5.1+ / 7+

$ErrorActionPreference = "Stop"

# ============ helpers ============
function Info($msg) { Write-Host "[..]  $msg" -ForegroundColor DarkGray }
function Ok($msg)   { Write-Host "[OK]  $msg" -ForegroundColor Green }
function Warn($msg) { Write-Host "[WARN] $msg" -ForegroundColor Yellow }
function Fail($msg) { Write-Host "[FAIL] $msg" -ForegroundColor Red; throw $msg }
function Section($t){ Write-Host ""; Write-Host "=== $t ===" -ForegroundColor Cyan }

function HttpJson([string]$method, [string]$url, [hashtable]$headers = $null, [object]$body = $null) {
    $params = @{
        Method      = $method
        Uri         = $url
        ContentType = "application/json"
    }
    if ($headers) { $params.Headers = $headers }
    if ($null -ne $body) {
        if ($body -is [string]) { $params.Body = $body } else { $params.Body = ($body | ConvertTo-Json -Depth 50) }
    }
    return Invoke-RestMethod @params
}

function HttpStatus([string]$method, [string]$url, [hashtable]$headers = $null, [string]$body = $null) {
    try {
        $params = @{
            Method      = $method
            Uri         = $url
            ContentType = "application/json"
        }
        if ($headers) { $params.Headers = $headers }
        if ($null -ne $body) { $params.Body = $body }

        Invoke-WebRequest @params -UseBasicParsing | Out-Null
        return [int]200
    } catch {
        try {
            $resp = $_.Exception.Response
            if ($null -ne $resp -and $null -ne $resp.StatusCode) { return [int]$resp.StatusCode }
        } catch {}
        return [int]-1
    }
}

function AssertEq($actual, $expected, $msg) {
    $a = if ($null -eq $actual) { "<null>" } else { $actual }
    if ($actual -ne $expected) { Fail "$msg (expected=$expected actual=$a)" }
    Ok $msg
}

function AssertTrue($cond, $msg) {
    if (-not $cond) { Fail $msg }
    Ok $msg
}

function AssertOneOf($actual, [int[]]$expectedList, $msg) {
    $a = if ($null -eq $actual) { "<null>" } else { $actual }
    if ($null -eq $actual -or $expectedList -notcontains [int]$actual) {
        Fail "$msg (expected one of: $($expectedList -join ',') actual=$a)"
    }
    Ok $msg
}

function AsArray($x) {
    if ($null -eq $x) { return @() }
    if ($x -is [System.Array]) { return $x }
    return @($x)
}

function FindFreeSlot([string]$GW, [hashtable]$USER_HEADERS, [int]$baseDays, [int]$attempts) {
    for ($i=0; $i -lt $attempts; $i++) {
        $offset = $baseDays + ($i * 14)
        $s = (Get-Date).AddDays($offset).ToString("yyyy-MM-dd")
        $e = (Get-Date).AddDays($offset + 2).ToString("yyyy-MM-dd")

        $rec = HttpJson "GET" ("$GW/api/rooms/recommend?startDate=$s&endDate=$e") $USER_HEADERS
        $arr = AsArray $rec

        if ($arr.Count -gt 0) {
            $rid = $arr[0].id
            return [pscustomobject]@{ start=$s; end=$e; roomId=$rid }
        }
    }
    return $null
}

# ============ config ============
$GW = if ($env:GW) { $env:GW } else { "http://localhost:8080" }
$HS = if ($env:HS) { $env:HS } else { "http://localhost:8081" }

$RID_BASE = "RID-E2E-EXT-" + [guid]::NewGuid()
Info "GW=$GW"
Info "HS=$HS"
Info "RID_BASE=$RID_BASE"

# ============ 0) health ============
Section "0) HEALTH / PING"
$health = HttpJson "GET" "$GW/actuator/health"
if ($health.status -ne "UP") { Fail "Gateway health is not UP" }
Ok "Gateway /actuator/health => UP"

$bp = Invoke-RestMethod "$GW/api/bookings/ping"
if ($bp -notmatch "ok") { Fail "booking ping failed: $bp" }
Ok "booking ping ok"

$hp = Invoke-RestMethod "$GW/api/hotels/ping"
if ($hp -notmatch "ok") { Fail "hotel ping failed: $hp" }
Ok "hotel ping ok"

# ============ 1) admin auth ============
Section "1) ADMIN AUTH"
$adminAuth = HttpJson "POST" "$GW/api/user/auth" $null '{"username":"admin","password":"admin"}'
if (-not $adminAuth.accessToken) { Fail "Admin auth token missing" }
$ADMIN_HEADERS = @{ Authorization = "Bearer $($adminAuth.accessToken)" }
Ok "Admin auth ok"

# ============ 2) register user ============
Section "2) USER REGISTER (unique)"
$userName = "user_ext_" + ([guid]::NewGuid().ToString("N").Substring(0,8))
$userPass = "pass1"
$userReg = HttpJson "POST" "$GW/api/user/register" $null ("{""username"":""$userName"",""password"":""$userPass""}")
if (-not $userReg.accessToken) { Fail "User register token missing" }
$USER_HEADERS = @{ Authorization = "Bearer $($userReg.accessToken)" }
Ok "User registered username=$userName"

# ============ 3) create hotel + 2 rooms ============
Section "3) HOTEL + 2 ROOMS (ADMIN)"
$hotel = HttpJson "POST" "$GW/api/hotels" $ADMIN_HEADERS '{"name":"Hilton","address":"Amsterdam"}'
$HOTEL_ID = $hotel.id
if (-not $HOTEL_ID) { Fail "Hotel id missing" }
Ok "Hotel created id=$HOTEL_ID"

$roomNum1 = (Get-Random -Minimum 100 -Maximum 999).ToString()
$roomNum2 = (Get-Random -Minimum 100 -Maximum 999).ToString()
if ($roomNum2 -eq $roomNum1) { $roomNum2 = ([int]$roomNum1 + 1).ToString() }

$room1 = HttpJson "POST" "$GW/api/rooms" $ADMIN_HEADERS ("{""hotelId"":$HOTEL_ID,""number"":""$roomNum1""}")
$ROOM1_ID = $room1.id
if (-not $ROOM1_ID) { Fail "Room1 id missing" }
Ok "Room1 created id=$ROOM1_ID number=$($room1.number)"

$room2 = HttpJson "POST" "$GW/api/rooms" $ADMIN_HEADERS ("{""hotelId"":$HOTEL_ID,""number"":""$roomNum2""}")
$ROOM2_ID = $room2.id
if (-not $ROOM2_ID) { Fail "Room2 id missing" }
Ok "Room2 created id=$ROOM2_ID number=$($room2.number)"

# ============ dates for main flow ============
$start = (Get-Date).AddDays(30).ToString("yyyy-MM-dd")
$end   = (Get-Date).AddDays(32).ToString("yyyy-MM-dd")

# ============ 4) rooms query ============
Section "4) ROOMS QUERY (USER)"
$r1 = HttpJson "GET" ("$GW/api/rooms?startDate=$start&endDate=$end") $USER_HEADERS
$r1a = AsArray $r1
Ok "GET /api/rooms returned ($($r1a.Count) items)"

$r2 = HttpJson "GET" ("$GW/api/rooms/recommend?startDate=$start&endDate=$end") $USER_HEADERS
$r2a = AsArray $r2
Ok "GET /api/rooms/recommend returned ($($r2a.Count) items)"

# ============ 5) AUTOSELECT booking ============
Section "5) BOOKING AUTOSELECT=true"
$RID_AUTO = "RID-AUTO-" + [guid]::NewGuid()
$autoBody = @"
{
  "roomId": null,
  "startDate": "$start",
  "endDate": "$end",
  "autoSelect": true
}
"@
$autoBooking = HttpJson "POST" "$GW/api/bookings" ($USER_HEADERS + @{ "X-Request-Id" = $RID_AUTO }) $autoBody
if (-not $autoBooking.id) { Fail "autoSelect booking id missing" }
if (-not $autoBooking.roomId) { Fail "autoSelect booking roomId missing" }
if ($autoBooking.status -ne "CONFIRMED") { Fail "autoSelect booking status not CONFIRMED: $($autoBooking.status)" }
Ok "autoSelect booking created id=$($autoBooking.id) roomId=$($autoBooking.roomId) status=CONFIRMED"

# ============ 6) RACE: two parallel bookings ============
Section "6) PARALLEL RACE (expect 201 + 409)"

$raceBody = @"
{
  "roomId": $ROOM2_ID,
  "startDate": "$start",
  "endDate": "$end",
  "autoSelect": false
}
"@

$rid1 = "RID-RACE-1-" + [guid]::NewGuid()
$rid2 = "RID-RACE-2-" + [guid]::NewGuid()

$jobScript = {
    param($GW, $authHeader, $rid, $body)
    $ProgressPreference = "SilentlyContinue"
    $ErrorActionPreference = "Stop"
    try {
        $headers = @{
            "Authorization" = $authHeader
            "X-Request-Id"  = $rid
        }
        Invoke-WebRequest `
            -Method Post `
            -Uri "$GW/api/bookings" `
            -Headers $headers `
            -ContentType "application/json" `
            -Body $body `
            -UseBasicParsing | Out-Null
        return 201
    }
    catch {
        try {
            $resp = $_.Exception.Response
            if ($null -ne $resp -and $null -ne $resp.StatusCode) { return [int]$resp.StatusCode }
        } catch {}
        return -1
    }
}

$authHeader = $USER_HEADERS.Authorization
$job1 = Start-Job -ScriptBlock $jobScript -ArgumentList $GW, $authHeader, $rid1, $raceBody
$job2 = Start-Job -ScriptBlock $jobScript -ArgumentList $GW, $authHeader, $rid2, $raceBody

$st1 = Receive-Job -Job $job1 -Wait
$st2 = Receive-Job -Job $job2 -Wait
Remove-Job $job1, $job2

Info "race results: st1=$st1 st2=$st2"
$pair = @([int]$st1, [int]$st2) | Sort-Object
if (-not ($pair[0] -eq 201 -and $pair[1] -eq 409)) {
    Fail "Race expected [201,409] but got [$st1,$st2]. If you got [409,409], dates might already be occupied; rerun or create a fresh roomId."
}
Ok "Race ok (one 201, one 409)"

# ============ 7) VALIDATION / CONTRACT NEGATIVES ============
Section "7) VALIDATION / CONTRACT NEGATIVES"

$slot = FindFreeSlot $GW $USER_HEADERS 90 8
if ($null -eq $slot) { Fail "Cannot find free slot via /api/rooms/recommend for idempotency test" }
Info "Idempotency slot: roomId=$($slot.roomId) start=$($slot.start) end=$($slot.end)"

$RID_IDEM = "RID-IDEM-" + [guid]::NewGuid()
$idemBody = @"
{
  "roomId": $($slot.roomId),
  "startDate": "$($slot.start)",
  "endDate": "$($slot.end)",
  "autoSelect": false
}
"@

$idemOk = $false
for ($k=0; $k -lt 5; $k++) {
    try {
        $first  = HttpJson "POST" "$GW/api/bookings" ($USER_HEADERS + @{ "X-Request-Id" = $RID_IDEM }) $idemBody
        $second = HttpJson "POST" "$GW/api/bookings" ($USER_HEADERS + @{ "X-Request-Id" = $RID_IDEM }) $idemBody
        if ($first.id -ne $second.id) { Fail "Idempotency failed: same X-Request-Id returned different bookingIds ($($first.id) vs $($second.id))" }
        Ok "Idempotency: same X-Request-Id returns same booking id=$($first.id)"
        $idemOk = $true
        break
    } catch {
        $st = -1
        try { $st = [int]$_.Exception.Response.StatusCode } catch {}
        if ($st -ne 409) { throw }

        Info "Idempotency booking got 409 (attempt $($k+1)), searching another free slot..."
        $slot = FindFreeSlot $GW $USER_HEADERS (90 + ($k+1)*30) 6
        if ($null -eq $slot) { Fail "Cannot find another free slot for idempotency retry" }
        $idemBody = @"
{
  "roomId": $($slot.roomId),
  "startDate": "$($slot.start)",
  "endDate": "$($slot.end)",
  "autoSelect": false
}
"@
    }
}
if (-not $idemOk) { Fail "Idempotency test failed: could not create booking without conflict after retries" }

$RID_NULLROOM = "RID-NULLROOM-" + [guid]::NewGuid()
$nullRoomBody = @"
{
  "roomId": null,
  "startDate": "$start",
  "endDate": "$end",
  "autoSelect": false
}
"@
$st = HttpStatus "POST" "$GW/api/bookings" ($USER_HEADERS + @{ "X-Request-Id" = $RID_NULLROOM }) $nullRoomBody
AssertEq $st 400 "Create booking with autoSelect=false and roomId=null => 400"

$RID_BADDATES = "RID-BADDATE-" + [guid]::NewGuid()
$badDatesBody = @"
{
  "roomId": $ROOM1_ID,
  "startDate": "$end",
  "endDate": "$end",
  "autoSelect": false
}
"@
$st = HttpStatus "POST" "$GW/api/bookings" ($USER_HEADERS + @{ "X-Request-Id" = $RID_BADDATES }) $badDatesBody
AssertEq $st 400 "Create booking with startDate=endDate => 400"

# ============ 8) RBAC NEGATIVES (via /api/bookings?userId=) ============
Section "8) RBAC NEGATIVES (403 / scoping)"

# USER cannot create room
$st = HttpStatus "POST" "$GW/api/rooms" $USER_HEADERS ("{""hotelId"":$HOTEL_ID,""number"":""999""}")
AssertEq $st 403 "USER cannot POST /api/rooms => 403"

# ADMIN can filter bookings by userId (should return only that user's bookings)
try {
    $adminFiltered = HttpJson "GET" "$GW/api/bookings?userId=$($autoBooking.userId)" $ADMIN_HEADERS
    $arr = AsArray $adminFiltered
    AssertTrue ($arr.Count -ge 1) "ADMIN GET /api/bookings?userId=... returns at least 1 item"
    $allMatch = $true
    foreach ($b in $arr) { if ($b.userId -ne $autoBooking.userId) { $allMatch = $false } }
    AssertTrue $allMatch "ADMIN list filtered by userId returns only that userId"
} catch {
    # if your API doesn't support this, you'll see it here
    Fail "ADMIN booking filter check failed. If /api/bookings?userId is not part of your contract, remove this block."
}

# USER should not be able to see чужие брони через query param.
# We request userId=1 explicitly; controller should ignore it for USER and return only caller's bookings.
try {
    $userList = HttpJson "GET" "$GW/api/bookings?userId=1" $USER_HEADERS
    $arr = AsArray $userList
    AssertTrue ($arr.Count -ge 1) "USER GET /api/bookings returns at least 1 item (self bookings expected)"
    $allSelf = $true
    foreach ($b in $arr) {
        if ($b.userId -ne $autoBooking.userId) { $allSelf = $false }
    }
    AssertTrue $allSelf "USER cannot list other users' bookings (query userId ignored/scoped)"
} catch {
    # Alternative allowed: API may return 403 for any userId param for USER. Accept 403/401 too.
    $st = -1
    try { $st = [int]$_.Exception.Response.StatusCode } catch {}
    AssertOneOf $st @(401,403) "USER listing with foreign userId is forbidden (alternative policy) => 401/403"
}

Write-Host ""
Ok "FULL EXTENDED E2E SMOKE PASSED"
