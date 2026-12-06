# Jellyfin 설치 스크립트 (NucBox_K12, Windows 11 + Docker Desktop)
# 사용: powershell -ExecutionPolicy Bypass -File D:\Docker\jellyfin\scripts\install.ps1 [-MediaRoot M:\Media]
param(
  [string]$Base = "D:\Docker\jellyfin",
  [string]$MediaRoot = ""
)
$ErrorActionPreference = "Stop"

# 1) 미디어 루트 결정: 인자 > M:\Media(외장 HDD 있으면) > D:\Media(임시)
if (-not $MediaRoot) {
  if (Test-Path "M:\") { $MediaRoot = "M:\Media" } else { $MediaRoot = "D:\Media" }
}
Write-Host "Media root: $MediaRoot"

# 2) 디렉터리
foreach ($d in "config","cache","backup") { New-Item -ItemType Directory -Force "$Base\$d" | Out-Null }
foreach ($d in "Movies","TV","Music","HomeVideos") { New-Item -ItemType Directory -Force "$MediaRoot\$d" | Out-Null }

# 3) .env 의 MEDIA_ROOT 갱신 (Compose 는 슬래시 경로 사용)
$envFile = "$Base\.env"
$mr = $MediaRoot -replace '\\','/'
if (Test-Path $envFile) {
  $c = Get-Content $envFile | Where-Object { $_ -notmatch '^MEDIA_ROOT=' }
  Set-Content $envFile (@($c) + "MEDIA_ROOT=$mr") -Encoding utf8
} else {
  Set-Content $envFile @("MEDIA_ROOT=$mr","JELLYFIN_TAG=latest") -Encoding utf8
}

# 4) 실행
Set-Location $Base
docker compose config --quiet
docker compose pull
docker compose up -d
docker compose ps

# 5) 헬스체크 (최대 2분)
$ok = $false
for ($i = 0; $i -lt 24; $i++) {
  try { if ((Invoke-WebRequest http://localhost:8096/health -UseBasicParsing -TimeoutSec 5).Content -eq "Healthy") { $ok = $true; break } } catch {}
  Start-Sleep 5
}
if ($ok) { Write-Host "Jellyfin Healthy: http://localhost:8096" } else { Write-Warning "헬스체크 실패: docker compose logs --tail=100 jellyfin 확인" }
