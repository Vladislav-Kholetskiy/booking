# full-e2e.ps1
# PowerShell 5.1+ / 7+
$ErrorActionPreference = "Stop"

# -------------------------
# helpers (ASCII only)
# -------------------------
function Ok([string]$msg)    { Write-Host "[OK]  $msg" -ForegroundColor Green }
function Info([string]$msg)  { Write-Host "[..]  $msg" -ForegroundColor Cyan }
function Fail([string]$msg)  { Write-Host "[ERR] $msg" -ForegroundColor Red; throw $msg }

function Section([string]$title) {
    Write-Host ""
    Write-Host "=== $title ===" -ForegroundColor Yellow
}

function Require([bool]$cond, [string]$msg) {
    if (-not $cond) { Fail $msg }
}

# safe GET with query
function Get-WithQuery([string]$baseUrl, [string]$path, [hashtable]$query, [hashtable]$headers) {
    $u = New-Object System.UriBuilder($baseUrl)
    $u.Path = $path

    if ($null -ne $query -and $query.Count -gt 0) {
        $pairs = @()
        foreach ($k in $query.Keys) {
            $v = [string]$query[$k]
            $pairs += ("{0}={1}" -f [System.Uri]::EscapeDataString($k), [System.Uri]::EscapeDataString($v))
        }
        $u.Query = ($pairs -join "&")
    }

    return Invoke-RestMethod -Method Get -Uri $u.Uri.AbsoluteUri -Headers $headers
}

# -------------------------
# config
# -------------------------
$GW = $env:GW
if ([string]::IsNullOrWhiteSpace($GW)) { $GW = "http://localhost:8080" }

$HS = $env:HS
if ([string]::IsNullOrWhiteSpace($HS)) { $HS = "http://localhost:8081" }

$RID = "RID-E2E-" + [guid]::NewGuid()

Info "GW=$GW"
Info "HS=$HS"
Info "RID=$RID"

# -------------------------
# 0) HEALTH / PING
# -------------------------
Section "0) HEALTH / PING"

try {
    $health = Invoke-RestMethod -Method Get -Uri "$GW/actuator/health"
    Require ($health.status -eq "UP") "Gateway health is not UP"
    Ok "Gateway /actuator/health => UP"
} catch {
    Fail "Gateway health failed: $($_.Exception.Message)"
}

$pingB = Invoke-RestMethod -Method Get -Uri "$GW/api/bookings/ping"
Require ($pingB -match "ok") "booking-service ping failed"
Ok "booking ping ok"

$pingH = Invoke-RestMethod -Method Get -Uri "$GW/api/hotels/ping"
Require ($pingH -match "ok") "hotel-service ping failed"
Ok "hotel ping ok"

# -------------------------
# 1) ADMIN AUTH
# -------------------------
Section "1) ADMIN AUTH"

$adminAuth = Invoke-RestMethod `
  -Method Post "$GW/api/user/auth" `
  -ContentType "application/json" `
  -Body '{"username":"admin","password":"admin"}'

$ADMIN_TOKEN = $adminAuth.accessToken
Require (-not [string]::IsNullOrWhiteSpace($ADMIN_TOKEN)) "Admin token is empty"

$ADMIN_HEADERS = @{ Authorization = "Bearer $ADMIN_TOKEN" }
Ok "Admin auth ok"

# -------------------------
# 2) USER REGISTER (idempotent-ish: if conflict, then auth)
# -------------------------
Section "2) USER REGISTER"

$userName = "user1"
$userPass = "pass1"

try {
    $userReg = Invoke-RestMethod `
    -Method Post "$GW/api/user/register" `
    -ContentType "application/json" `
    -Body ("{""username"":""$userName"",""password"":""$userPass""}")
    $USER_TOKEN = $userReg.accessToken
    Ok "User registered"
} catch {
    # if already exists -> auth
    Info "Register failed (maybe exists). Trying auth..."
    $userAuth = Invoke-RestMethod `
    -Method Post "$GW/api/user/auth" `
    -ContentType "application/json" `
    -Body ("{""username"":""$userName"",""password"":""$userPass""}")
    $USER_TOKEN = $userAuth.accessToken
    Ok "User auth ok"
}

Require (-not [string]::IsNullOrWhiteSpace($USER_TOKEN)) "User token is empty"
$USER_HEADERS = @{ Authorization = "Bearer $USER_TOKEN" }

# -------------------------
# 3) HOTEL / ROOM (ADMIN)
# -------------------------
Section "3) HOTEL / ROOM (ADMIN)"

$hotel = Invoke-RestMethod `
  -Method Post "$GW/api/hotels" `
  -Headers $ADMIN_HEADERS `
  -ContentType "application/json" `
  -Body '{"name":"Hilton","address":"Amsterdam"}'

$HOTEL_ID = $hotel.id
Require ($HOTEL_ID -gt 0) "HOTEL_ID invalid"
Ok "Hotel created id=$HOTEL_ID"

# create room (random number to avoid conflicts)
$roomNumber = (Get-Random -Minimum 100 -Maximum 999).ToString()
$room = Invoke-RestMethod `
  -Method Post "$GW/api/rooms" `
  -Headers $ADMIN_HEADERS `
  -ContentType "application/json" `
  -Body ("{""hotelId"":$HOTEL_ID,""number"":""$roomNumber""}")

$ROOM_ID = $room.id
Require ($ROOM_ID -gt 0) "ROOM_ID invalid"
Ok "Room created id=$ROOM_ID number=$roomNumber"

# -------------------------
# 4) ROOMS QUERY (USER)
# -------------------------
Section "4) ROOMS QUERY"

$start = (Get-Date).AddDays(1).ToString("yyyy-MM-dd")
$end   = (Get-Date).AddDays(3).ToString("yyyy-MM-dd")

$freeRooms = Get-WithQuery -baseUrl $GW -path "/api/rooms" -query @{ startDate=$start; endDate=$end } -headers $USER_HEADERS
Ok "GET /api/rooms returned"

$recoRooms = Get-WithQuery -baseUrl $GW -path "/api/rooms/recommend" -query @{ startDate=$start; endDate=$end } -headers $USER_HEADERS
Ok "GET /api/rooms/recommend returned"

# -------------------------
# 5) BOOKING CREATE (USER)
# -------------------------
Section "5) BOOKING CREATE"

$RID_BOOK = "RID-E2E-" + [guid]::NewGuid()
$bookingBody = @"
{
  "roomId": $ROOM_ID,
  "startDate": "$start",
  "endDate": "$end",
  "autoSelect": false
}
"@

$booking = Invoke-RestMethod `
  -Method Post "$GW/api/bookings" `
  -Headers ($USER_HEADERS + @{ "X-Request-Id" = $RID_BOOK }) `
  -ContentType "application/json" `
  -Body $bookingBody

$BOOKING_ID = $booking.id
Require ($BOOKING_ID -gt 0) "BOOKING_ID invalid"
Require ($booking.status -eq "CONFIRMED") "Booking status expected CONFIRMED, got: $($booking.status)"
Ok "Booking created id=$BOOKING_ID status=$($booking.status)"

# -------------------------
# 6) IDEMPOTENCY (same X-Request-Id => same booking)
# -------------------------
Section "6) IDEMPOTENCY"

$booking2 = Invoke-RestMethod `
  -Method Post "$GW/api/bookings" `
  -Headers ($USER_HEADERS + @{ "X-Request-Id" = $RID_BOOK }) `
  -ContentType "application/json" `
  -Body $bookingBody

Require ($booking2.id -eq $BOOKING_ID) "Idempotency failed: expected same booking id"
Ok "Idempotency ok (same booking returned)"

# -------------------------
# 7) LIST + GET BY ID
# -------------------------
Section "7) LIST + GET"

$list = Invoke-RestMethod -Method Get -Uri "$GW/api/bookings" -Headers $USER_HEADERS
Ok "GET /api/bookings returned"

$one = Invoke-RestMethod -Method Get -Uri "$GW/api/bookings/$BOOKING_ID" -Headers $USER_HEADERS
Require ($one.id -eq $BOOKING_ID) "GET by id returned wrong booking"
Ok "GET /api/bookings/$BOOKING_ID ok"

# -------------------------
# 8) CANCEL
# -------------------------
Section "8) CANCEL"

$RID_CANCEL = "RID-CANCEL-" + [guid]::NewGuid()
$cancelled = Invoke-RestMethod `
  -Method Delete "$GW/api/bookings/$BOOKING_ID" `
  -Headers ($USER_HEADERS + @{ "X-Request-Id" = $RID_CANCEL })

Require ($cancelled.status -eq "CANCELLED") "Cancel failed: expected CANCELLED"
Ok "Cancel ok"

# -------------------------
# 9) RBAC negative (USER cannot create room) -> 403 expected
# -------------------------
Section "9) RBAC negative"

try {
    Invoke-RestMethod `
    -Method Post "$GW/api/rooms" `
    -Headers $USER_HEADERS `
    -ContentType "application/json" `
    -Body ("{""hotelId"":$HOTEL_ID,""number"":""999""}") | Out-Null
    Fail "Expected 403 for USER creating room, but request succeeded"
} catch {
    $code = $_.Exception.Response.StatusCode.value__
    Require ($code -eq 403) "Expected 403, got $code"
    Ok "USER cannot create room => 403"
}

Write-Host ""
Ok "FULL E2E SMOKE PASSED"
