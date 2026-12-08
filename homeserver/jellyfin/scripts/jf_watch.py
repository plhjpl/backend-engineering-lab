#!/usr/bin/env python3
"""NAS CIFS 볼륨을 쓰는 컨테이너(jellyfin) 자동 기동.

재부팅 때 Tailscale 연결 전에 Docker 가 먼저 뜨면 CIFS 마운트가 실패해 컨테이너가
Exited(255) 로 남는다(unless-stopped 정책은 마운트 실패를 재시도하지 않음).
DC Remote Watchdog(10분마다)가 dc_watch.py 끝에서 이 모듈을 부른다.

규칙
  - 대상 컨테이너가 꺼져 있고, 꺼진 원인이 마운트 오류(State.Error 있음) 또는 비정상 종료(ExitCode≠0, 143 제외)일 때만 시작.
    사용자가 docker stop 한 경우(ExitCode 0/143, Error 없음)는 건드리지 않는다.
  - NAS SMB(445) 가 안 닿으면 시작하지 않고 기다린다. 30분 넘게 못 띄우면 카톡 1회.
  - 자동 기동 성공 시 카톡 1회.
사용: jf_watch.py [--dry-run]

배포 위치: WSL ~/nucbox-health/jf_watch.py (같은 폴더의 health.py 의 DIR·send_kakao 를 씀 — 저장소 밖).
저장소 사본: homeserver/jellyfin/scripts/jf_watch.py — 고친 뒤 ~/nucbox-health 로 복사한다.
dc_watch.py 연결: 맨 끝에서 main() 뒤에 run_jf_watch(argv) 가 이 모듈의 main() 을 예외를 막고 호출.
"""
from __future__ import annotations

import json
import socket
import subprocess
import sys
import time
from datetime import datetime
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import health as H  # noqa: E402

CONTAINERS = ["jellyfin"]
NAS = ("100.100.91.15", 445)
STATE = H.DIR / "jf-watch.json"
LOG = H.DIR / "jf-watch.log"
ALERT_AFTER_MIN = 30


def log(msg: str) -> None:
    with open(LOG, "a", encoding="utf-8") as f:
        f.write(f"{datetime.now():%Y-%m-%d %H:%M:%S} {msg}\n")


def docker(*args: str, timeout: int = 60) -> subprocess.CompletedProcess:
    return subprocess.run(["docker", *args], capture_output=True, text=True, timeout=timeout)


def nas_ok() -> bool:
    try:
        with socket.create_connection(NAS, timeout=5):
            return True
    except OSError:
        return False


def state_of(name: str) -> dict | None:
    r = docker("inspect", name, "--format", "{{json .State}}")
    return json.loads(r.stdout) if r.returncode == 0 else None


def needs_start(st: dict) -> bool:
    if st.get("Running") or st.get("Restarting"):
        return False
    return bool(st.get("Error")) or st.get("ExitCode") not in (0, 143)


def main(argv: list[str]) -> int:
    dry = "--dry-run" in argv
    prev = json.loads(STATE.read_text()) if STATE.exists() else {}
    new: dict = {}
    rc = 0
    for name in CONTAINERS:
        st = state_of(name)
        if st is None:
            print(f"{name}: 컨테이너 없음")
            continue
        if not needs_start(st):
            print(f"{name}: {st.get('Status')} (조치 불필요)")
            continue
        why = (st.get("Error") or f"exit {st.get('ExitCode')}")[:160]
        print(f"{name}: 꺼짐 — {why}")
        if dry:
            rc = 1
            continue
        p = prev.get(name, {})
        since = p.get("since") or datetime.now().isoformat(timespec="seconds")
        if nas_ok():
            r = docker("start", name, timeout=120)
            time.sleep(15)
            st2 = state_of(name) or {}
            if r.returncode == 0 and st2.get("Running"):
                log(f"{name} 자동 기동 성공 (원인: {why})")
                H.send_kakao(f"[NucBox] {name} 꺼짐 감지 → 자동 기동 성공\n원인: {why}")
                continue
            why = (r.stderr.strip() or st2.get("Error") or why)[:160]
            log(f"{name} 기동 실패: {why}")
        else:
            log(f"{name} 꺼짐, NAS {NAS[0]}:445 응답 없음 → 대기")
            why = f"NAS {NAS[0]} SMB 응답 없음"
        rc = 1
        alerted = p.get("alerted", False)
        age = (datetime.now() - datetime.fromisoformat(since)).total_seconds() / 60
        if not alerted and age >= ALERT_AFTER_MIN:
            alerted = H.send_kakao(f"[NucBox] {name} {since[11:16]}부터 꺼짐, 자동 기동 안 됨\n{why}\n로그: ~/nucbox-health/jf-watch.log")
        new[name] = {"since": since, "alerted": alerted}
    if not dry:
        if new:
            STATE.write_text(json.dumps(new, ensure_ascii=False))
        else:
            STATE.unlink(missing_ok=True)
    return rc


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
