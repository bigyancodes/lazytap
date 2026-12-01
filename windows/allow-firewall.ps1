# Optional: run this ONCE if your phone can't connect and you missed the Windows Firewall pop-up.
# How: Start menu -> type "PowerShell" -> right-click -> "Run as administrator", then:
#   cd <path to lazytap>\windows
#   powershell -ExecutionPolicy Bypass -File .\allow-firewall.ps1
#
# Opens LazyTap's ports on PRIVATE networks only (home Wi-Fi), never on public Wi-Fi.

Remove-NetFirewallRule -DisplayName "LazyTap Agent*" -ErrorAction SilentlyContinue

New-NetFirewallRule -DisplayName "LazyTap Agent (TCP 47800)" -Direction Inbound -Protocol TCP `
    -LocalPort 47800 -Profile Private -Action Allow | Out-Null
New-NetFirewallRule -DisplayName "LazyTap Agent (UDP 47801-47802)" -Direction Inbound -Protocol UDP `
    -LocalPort 47801,47802 -Profile Private -Action Allow | Out-Null

Write-Host "Done. LazyTap can now be reached on private networks." -ForegroundColor Green
Write-Host "Tip: make sure your Wi-Fi is set to 'Private network' in Windows Settings > Network & internet."
