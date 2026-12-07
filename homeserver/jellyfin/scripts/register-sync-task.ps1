# JellyfinNasTreeSync 작업 등록: 매일 05:30 NAS 하드링크 트리 갱신 + 변경 시 Jellyfin 스캔
# 사용: powershell -ExecutionPolicy Bypass -File D:\Docker\jellyfin\scripts\register-sync-task.ps1
# 관리자 권한 불필요(현재 사용자, 로그온 상태에서 실행). 기존 작업이 있으면 덮어쓴다.
$ErrorActionPreference = "Stop"
$name = "JellyfinNasTreeSync"
$a = New-ScheduledTaskAction -Execute "wsl.exe" -Argument "-d Ubuntu -u mysec -- bash -lc 'bash /mnt/d/Docker/jellyfin/scripts/nas-video.sh sync'"
$t = New-ScheduledTaskTrigger -Daily -At "05:30"
$s = New-ScheduledTaskSettingsSet -StartWhenAvailable -ExecutionTimeLimit (New-TimeSpan -Hours 1) -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries
Register-ScheduledTask -TaskName $name -Action $a -Trigger $t -Settings $s -Force `
  -Description "Synology video -> .jellyfin hardlink tree (movies/tv/musicvideos) + Jellyfin scan (nas-video.sh sync)" | Out-Null
Start-ScheduledTask -TaskName $name
Start-Sleep 30
Get-ScheduledTaskInfo -TaskName $name | Format-List LastRunTime, LastTaskResult, NextRunTime
