# Opens the hub port to the PRIVATE network profile only (home/clinic Wi-Fi marked "Private"). Run in an elevated PowerShell.
# It does not touch the Public or Domain profiles, does not forward ports on the router and does not expose PostgreSQL (5433).
param([int]$Port = 8443, [switch]$Remove)
$name = "AarogyaMitra ANM hub (HTTPS $Port, private network only)"
if ($Remove) { Remove-NetFirewallRule -DisplayName $name -ErrorAction SilentlyContinue; "removed"; exit }
if (-not (Get-NetFirewallRule -DisplayName $name -ErrorAction SilentlyContinue)) {
  New-NetFirewallRule -DisplayName $name -Direction Inbound -Action Allow -Protocol TCP -LocalPort $Port -Profile Private -RemoteAddress LocalSubnet | Out-Null
}
Get-NetFirewallRule -DisplayName $name | Select-Object DisplayName, Enabled, Profile, Direction, Action
Get-NetFirewallRule -DisplayName $name | Get-NetFirewallAddressFilter | Select-Object RemoteAddress
