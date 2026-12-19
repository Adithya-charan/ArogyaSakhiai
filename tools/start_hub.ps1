# Starts the AarogyaMitra ANM hub on the laptop's Wi-Fi address. Secrets are read by the app from backend\.env; nothing is printed.
#   powershell -ExecutionPolicy Bypass -File tools\start_hub.ps1
#   optional: -Address 10.10.74.32 -Port 8443
param([string]$Address = "10.10.74.32", [int]$Port = 8443)
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$envFile = Join-Path $root "backend\.env"
if (-not (Test-Path $envFile)) { throw "backend\.env is missing. Configuration is not set up." }
# Variables already in this shell would override backend\.env: remove them so the file is the single source of truth.
foreach ($n in "DATABASE_URL","MIGRATION_DATABASE_URL","NEON_DATABASE_URL","JWT_SECRET","ADMIN_API_KEY") { Remove-Item "Env:$n" -ErrorAction SilentlyContinue }
if (-not (Get-NetIPAddress -IPAddress $Address -ErrorAction SilentlyContinue)) { throw "This computer does not have address $Address right now (is it on the clinic Wi-Fi?). Pass -Address with the current Wi-Fi IPv4." }
$pg = Test-NetConnection -ComputerName 127.0.0.1 -Port 5433 -WarningAction SilentlyContinue
if (-not $pg.TcpTestSucceeded) { throw "PostgreSQL is not running on 127.0.0.1:5433. Start it: tools\pgsql\bin\pg_ctl.exe -D tools\pgdata -o `"-p 5433 -c listen_addresses=127.0.0.1`" -l tools\pgdata\server.log start" }
Set-Location (Join-Path $root "backend")
python run_hub.py --host $Address --port $Port


