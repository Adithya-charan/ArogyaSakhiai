# Stops ONLY AarogyaMitra hub processes (python running backend\run_hub.py). Run from an ELEVATED PowerShell if the hub was started elevated.
# It lists what it finds, matches on the command line, and never touches PostgreSQL, Ollama, Gradle or other Python programs.
$found = Get-CimInstance Win32_Process -Filter "Name='python.exe'" | Where-Object { $_.CommandLine -match 'run_hub\.py' }
if (-not $found) { "No AarogyaMitra hub process found."; exit 0 }
foreach ($p in $found) {
  "Stopping hub PID $($p.ProcessId): $($p.CommandLine -replace '\s+',' ')"
  Stop-Process -Id $p.ProcessId -ErrorAction Continue
}
Start-Sleep 2
$left = [System.Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners() | Where-Object Port -eq 8443
if ($left) { "Port 8443 still has a listener: " + ($left | ForEach-Object { "$($_.Address):$($_.Port)" } -join ', ') } else { "Port 8443 is free." }
