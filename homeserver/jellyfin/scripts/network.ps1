# Jellyfin 네트워크 설정: Windows 방화벽(LAN 한정) + Tailscale Serve(Tailnet 전용 HTTPS)
# 관리자 PowerShell 에서 실행 (방화벽 규칙 추가에 관리자 권한 필요)
$ErrorActionPreference = "Continue"
$isAdmin = ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)

# 1) 방화벽: Private 프로필 + 같은 서브넷에서만 TCP 8096 / UDP 7359 허용
if ($isAdmin) {
  if (-not (Get-NetFirewallRule -DisplayName "Jellyfin LAN" -EA SilentlyContinue)) {
    New-NetFirewallRule -DisplayName "Jellyfin LAN" -Direction Inbound -Protocol TCP -LocalPort 8096 -Action Allow -Profile Private -RemoteAddress LocalSubnet | Out-Null
  }
  if (-not (Get-NetFirewallRule -DisplayName "Jellyfin Discovery" -EA SilentlyContinue)) {
    New-NetFirewallRule -DisplayName "Jellyfin Discovery" -Direction Inbound -Protocol UDP -LocalPort 7359 -Action Allow -Profile Private -RemoteAddress LocalSubnet | Out-Null
  }
  Get-NetFirewallRule -DisplayName "Jellyfin*" | Select-Object DisplayName, Enabled, Profile
} else {
  Write-Warning "관리자 권한 아님: 방화벽 규칙은 관리자 PowerShell 에서 이 스크립트를 다시 실행"
}

# 2) Tailscale Serve: Tailnet 내부에만 HTTPS 로 노출 (Funnel 아님, 공유기 포트포워딩 없음)
$ts = "C:\Program Files\Tailscale\tailscale.exe"
& $ts serve --bg 8096
& $ts serve status
