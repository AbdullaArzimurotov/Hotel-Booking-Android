param([string]$PhoneSerial, [string]$WebRoot)
$ErrorActionPreference = 'Stop'
if (!$WebRoot) {
    $WebRoot = Join-Path (Split-Path (Split-Path $PSScriptRoot)) 'Разработка корпоративных приложений/Курсовая работа/Hotel-Booking-Web-Spring'
}
$start = Join-Path $WebRoot 'scripts/start-aura.ps1'
if (!(Test-Path $start)) { throw 'Set -WebRoot to the Hotel-Booking-Web-Spring directory.' }
$env:PATH = "$env:ProgramFiles\Docker\Docker\resources\bin;$env:PATH"
$docker = (Get-Command docker.exe -ErrorAction Stop).Source
$adb = Join-Path $env:LOCALAPPDATA 'Android/Sdk/platform-tools/adb.exe'
if (!(Test-Path $adb)) { throw 'Android platform-tools missing.' }
& $docker desktop start --timeout 120
if ($LASTEXITCODE) { throw 'Docker Desktop failed to start.' }
$container = 'hotel-coursework-postgres-1'
& $docker start $container
if ($LASTEXITCODE) { throw 'Existing coursework database not found.' }
for ($i=0; $i -lt 45; $i++) {
    & $docker exec $container pg_isready -U hotel_web -d hotel_coursework -q
    if (!$LASTEXITCODE) { break }
    Start-Sleep 1
}
if ($LASTEXITCODE) { throw 'PostgreSQL is not ready.' }
$phones = @(& $adb devices | ForEach-Object { if ($_ -match '^(?!emulator-)(\S+)\s+device$') { $Matches[1] } })
if (!$PhoneSerial -and $phones.Count -eq 1) { $PhoneSerial = $phones[0] }
if (!$PhoneSerial) { Write-Warning 'Specify -PhoneSerial when multiple phones are connected, or reconnect and run again.' }
Push-Location $WebRoot
try { & $start -PhoneSerial $PhoneSerial } finally { Pop-Location }
$api='http://127.0.0.1:8081/api/mobile/v1'
if ((Invoke-RestMethod "$api/health" -TimeoutSec 6).status -ne 'ok') { throw 'Spring is not ready.' }
$services = Invoke-RestMethod "$api/services" -TimeoutSec 6
Write-Host "Aura Hotel ready. PostgreSQL web_hotel, services: $($services.Count), USB: $PhoneSerial"
