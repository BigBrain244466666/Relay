# Connection troubleshooting

1. Open Relay Desktop, select Guest mode in YouTube sign-in, then Send to phone > Connect Wi-Fi / show QR. Use Automatic route selection (Android 5.6.1 or newer); the individual QR codes work with older editions.
2. On the same trusted home Wi-Fi, try the LAN QR. For remote use, connect both devices to the same Tailscale tailnet and use its 100.64.0.0/10 address. A VPN alone is not sufficient. Do not port-forward 8766 on a router.
3. In Windows PowerShell, with the QR displayed, run `Get-NetTCPConnection -LocalPort 8766 -State Listen`. If nothing is listening, the desktop listener did not start. If listening, confirm the firewall permits Relay's Python process on the trusted network.
4. If needed, in Administrator PowerShell on your own PC, run the bundled Enable-Relay-Firewall.ps1 script after reviewing it. It scopes the rules to the current Relay Python listener and to local private or Tailscale traffic. It does not disable the firewall. Re-run if the media engine executable moves. Remove using `Get-NetFirewallRule -Name RelayMusic-PrivateLAN,RelayMusic-Tailscale | Remove-NetFirewallRule`.
5. On Android choose Test connection / update addresses. If it fails, Copy details and share the error (not the QR, pairing token, cookie, or certificate private key).

Tailscale ACLs, Android VPN conflicts, Wi-Fi client isolation, Windows policy and a sleeping PC may still prevent connections. No universal connectivity guarantee.
