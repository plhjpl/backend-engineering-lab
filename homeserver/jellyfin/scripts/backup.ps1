# Jellyfin 설정/DB 백업: 컨테이너 정지 -> robocopy -> 재기동 (실패해도 finally 에서 재기동 보장)
param(
  [string]$Base = "D:\Docker\jellyfin",
  [string]$Dest = "D:\Docker\jellyfin\backup",   # 별도 백업 디스크가 생기면 그 경로로 변경
  [int]$Keep = 14                                 # 보관 개수
)
$Date = Get-Date -Format "yyyyMMdd_HHmm"
$Backup = Join-Path $Dest $Date
New-Item -ItemType Directory -Force $Backup | Out-Null
Set-Location $Base
$rc = -1
try {
  docker compose stop jellyfin
  robocopy "$Base\config" "$Backup\config" /E /COPY:DAT /R:2 /W:2 /NP /NFL /NDL | Out-Null
  $rc = $LASTEXITCODE
  Copy-Item "$Base\docker-compose.yml", "$Base\.env" $Backup
} finally {
  docker compose start jellyfin
}
# robocopy 종료 코드 0~7 은 성공, 8 이상은 실패
if ($rc -ge 8 -or $rc -lt 0) { Write-Error "Backup FAILED (robocopy=$rc): $Backup"; exit 1 }
Get-ChildItem $Dest -Directory | Sort-Object Name -Descending | Select-Object -Skip $Keep | Remove-Item -Recurse -Force
Write-Host "Backup OK (robocopy=$rc): $Backup"
