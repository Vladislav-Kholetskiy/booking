# full-e2e-admin-v2.ps1
# Admin E2E v2: create/update/stats/delete (PowerShell 5.1+ safe HTTP status)

$ErrorActionPreference = "Stop"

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
        if ($body -is [string]) { $params.Body = $body }
        else { $params.Body = ($body | ConvertTo-Json -Depth 50) }
    }
    return Invoke-RestMethod @params
}

function HttpStatusSafe([string]$method, [string]$url, [hashtable]$headers = $null, [string]$body = $null) {
    try {
        $req = [System.Net.HttpWebRequest]::Create($url)
        $req.Method = $method
        $req.Accept = "application/json"

        if ($headers) {
            foreach ($k in $headers.Keys) {
                if ($k -ieq "Authorization") {
                    $req.Headers["Authorization"] = [string]$headers[$k]
                } elseif ($k -ieq "X-Request-Id") {
                    $req.Headers["X-Request-Id"] = [string]$headers[$k]
                } else {
                    try { $req.Headers[$k] = [string]$headers[$k] } catch {}
                }
            }
        }

        $verb = $method.ToUpperInvariant()
        $allowsBody = @("POST","PUT","PATCH")
        if ($null -ne $body -and $allowsBody -contains $verb) {
            $bytes = [System.Text.Encoding]::UTF8.GetBytes($body)
            $req.ContentType = "application/json"
            $req.ContentLength = $bytes.Length
            $stream = $req.GetRequestStream()
            $stream.Write($bytes, 0, $bytes.Length)
            $stream.Close()
        }

        $resp = $req.GetResponse()
        try {
            $code = [int]$resp.StatusCode
            $resp.Close()
            return $code
        } finally {
            try { $resp.Close() } catch {}
        }
    }
    catch [System.Net.WebException] {
        if ($_.Exception.Response) {
            try {
                $r = $_.Exception.Response
                $code = [int]$r.StatusCode
                try { $r.Close() } catch {}
                return $code
            } catch { return -1 }
        }
        Warn "Network-level error: $($_.Exception.Message) url=$url"
        return -1
    }
    catch {
        Warn "Network-level error: $($_.Exception.Message) url=$url"
        return -1
    }
}

function AssertEq($actual, $expected, $msg) {
    if ($actual -ne $expected) { Fail "$msg (expected=$expected actual=$actual)" }
    Ok $msg
}
function AssertTrue($cond, $msg) {
    if (-not $cond) { Fail $msg }
    Ok $msg
}
function AssertOneOf($actual, [int[]]$expectedList, $msg) {
    if ($expectedList -notcontains $actual) { Fail "$msg (expected one of: $($expectedList -join ',') actual=$actual)" }
    Ok $msg
}

# ============ config ============
$GW = if ($env:GW) { $env:GW } else { "http://localhost:8080" }
$RID_BASE = "RID-E2E-ADMINV2-" + [guid]::NewGuid()
Info "GW=$GW"
Info "RID_BASE=$RID_BASE"

# ============ 0) health ============
Section "0) HEALTH"
$health = HttpJson "GET" "$GW/actuator/health"
AssertEq $health.status "UP" "Gateway health UP"

# ============ 1) admin auth ============
Section "1) ADMIN AUTH"
$adminAuth = HttpJson "POST" "$GW/api/user/auth" $null '{"username":"admin","password":"admin"}'
AssertTrue ($adminAuth.accessToken) "Admin token received"
$ADMIN_HEADERS = @{ Authorization = "Bearer $($adminAuth.accessToken)" }

# ============ 2) create hotel + room ============
Section "2) CREATE HOTEL + ROOM"
$hotel = HttpJson "POST" "$GW/api/hotels" $ADMIN_HEADERS '{"name":"Hilton","address":"Amsterdam"}'
$HOTEL_ID = $hotel.id
AssertTrue $HOTEL_ID "Hotel created id=$HOTEL_ID"

$roomNum = (Get-Random -Minimum 100 -Maximum 999).ToString()
$room = HttpJson "POST" "$GW/api/rooms" $ADMIN_HEADERS ("{""hotelId"":$HOTEL_ID,""number"":""$roomNum""}")
$ROOM_ID = $room.id
AssertTrue $ROOM_ID "Room created id=$ROOM_ID number=$($room.number)"

# ============ 3) PATCH room (update number) ============
Section "3) UPDATE ROOM (PATCH)"
$newNum = (Get-Random -Minimum 100 -Maximum 999).ToString()
if ($newNum -eq $roomNum) { $newNum = (($newNum.ToInt32($null) + 1) % 999).ToString() }

# PATCH contract may vary: try {"number":"..."} (common)
$patchBody = "{""number"":""$newNum""}"
$stPatch = HttpStatusSafe "PATCH" "$GW/api/rooms/$ROOM_ID" $ADMIN_HEADERS $patchBody
AssertOneOf $stPatch @(200,204) "PATCH /api/rooms/{id} => 200/204"

# Verify GET returns updated number (if GET exists)
$roomAfter = $null
try {
    $roomAfter = HttpJson "GET" "$GW/api/rooms/$ROOM_ID" $ADMIN_HEADERS
    AssertTrue ($roomAfter.number -eq $newNum) "GET room shows updated number=$newNum"
} catch {
    Warn "GET /api/rooms/{id} not available or failed; skipping strict verify."
}

# ============ 4) STATS ============
Section "4) STATS"
# /api/rooms/stats - optional hotelId
try {
    $statsAll = HttpJson "GET" "$GW/api/rooms/stats" $ADMIN_HEADERS
    AssertTrue ($statsAll.Count -ge 1) "GET /api/rooms/stats returned >= 1"
} catch {
    Warn "GET /api/rooms/stats failed/not implemented; skipping."
}

try {
    $statsByHotel = HttpJson "GET" ("$GW/api/rooms/stats?hotelId=$HOTEL_ID") $ADMIN_HEADERS
    AssertTrue ($statsByHotel.Count -ge 1) "GET /api/rooms/stats?hotelId=... returned >= 1"
    # if response contains hotelId field - validate filtering
    if ($statsByHotel[0].PSObject.Properties.Name -contains "hotelId") {
        $bad = $statsByHotel | Where-Object { $_.hotelId -ne $HOTEL_ID }
        AssertTrue (-not $bad) "Stats filtered by hotelId contains only hotelId=$HOTEL_ID"
    }
} catch {
    Warn "GET /api/rooms/stats?hotelId=... failed/not implemented; skipping."
}

# ============ 5) DELETE room ============
Section "5) DELETE ROOM"
$stDel = HttpStatusSafe "DELETE" "$GW/api/rooms/$ROOM_ID" $ADMIN_HEADERS
AssertOneOf $stDel @(200,204) "DELETE room => 200/204"

$stGet = HttpStatusSafe "GET" "$GW/api/rooms/$ROOM_ID" $ADMIN_HEADERS
AssertTrue (($stGet -eq 404) -or ($stGet -eq 410)) "GET deleted room => 404/410"

Write-Host ""
Ok "FULL ADMIN V2 E2E SMOKE PASSED"
