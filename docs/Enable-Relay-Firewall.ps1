# Run as Administrator with Relay open and the pairing QR displayed.
$ErrorActionPreference = 'Stop'
$listener = Get-NetTCPConnection -LocalPort 8766 -State Listen | Select-Object -First 1
if (-not $listener) { throw 'No listener. Open Relay and generate a pairing QR first.' }
$proc = Get-CimInstance Win32_Process -Filter "ProcessId=$($listener.OwningProcess)"
if (-not $proc.ExecutablePath -or $proc.CommandLine -notmatch '(?i)RelayMusic.*server\.py') { throw 'Port 8766 is not identified as Relay Music. No rule changed.' }
Write-Host "Relay server: $($proc.ExecutablePath)"
if ((Read-Host 'Allow this Relay server on trusted private LAN and Tailscale only? Type YES') -cne 'YES') { return }
$names = @('RelayMusic-PrivateLAN','RelayMusic-Tailscale')
Get-NetFirewallRule -Name $names -ErrorAction SilentlyContinue | Remove-NetFirewallRule
New-NetFirewallRule -Name $names[0] -DisplayName 'Relay Music trusted LAN' -Direction Inbound -Action Allow -Protocol TCP -LocalPort 8766 -Program $proc.ExecutablePath -Profile Private -RemoteAddress LocalSubnet -EdgeTraversalPolicy Block | Out-Null
New-NetFirewallRule -Name $names[1] -DisplayName 'Relay Music Tailscale' -Direction Inbound -Action Allow -Protocol TCP -LocalPort 8766 -Program $proc.ExecutablePath -Profile Any -LocalAddress '100.64.0.0/10' -RemoteAddress '100.64.0.0/10' -EdgeTraversalPolicy Block | Out-Null
Write-Host 'Rules added. Scan a fresh QR. To remove: Get-NetFirewallRule -Name RelayMusic-PrivateLAN,RelayMusic-Tailscale | Remove-NetFirewallRule'
